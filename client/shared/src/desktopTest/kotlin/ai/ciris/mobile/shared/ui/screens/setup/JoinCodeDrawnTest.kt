package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.models.federation.AddDeviceProgress
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **Adding this device to a CIRIS ID (CSD-093), drawn**: the digits and words to compare are on this device wherever it
 * waits for the other one, and a button that is off for want of a code says so.
 */
class JoinCodeDrawnTest {

    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun disarm() { FirstRunKit.disarm(); Dispatchers.resetMain() }

    private val seen get() = FirstRunKit.registered
    private val joinLine = "${SetupTags.APPLY}.join"
    private val words = listOf("harbor", "lantern", "quartz")
    private val waiting = AddDeviceProgress(state = "waiting_for_owner", digits = "482913", words = words, person = "eric-v1", sessionPickup = "pickup")

    private fun click(s: FirstRunKit.Scene, tag: String) {
        assertTrue(TestAutomation.triggerClick(tag), "no handler for $tag; registered: ${seen.keys.sorted()}")
        s.frames(20)
    }

    private fun next(s: FirstRunKit.Scene, step: String) = click(s, "step_setup_${step}__next.$step")

    private fun type(s: FirstRunKit.Scene, tag: String, text: String) {
        TestAutomation.requestTextInput(tag, text, clearFirst = true)
        s.frames(20)
    }

    /** The node answers on other threads: draw until [done], however long the machine takes. */
    private fun until(s: FirstRunKit.Scene, what: String, done: () -> Boolean) {
        val end = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < end) {
            s.frames(1)
            if (done()) return
            Thread.sleep(10)
        }
        throw AssertionError("$what did not come; registered: ${seen.keys.sorted()}")
    }

    /** Step 1 on the path of a person who has a CIRIS ID, with the other device's code in the field. */
    private fun joining(read: SetupRig.(FirstRunKit.Scene) -> Unit) = SetupRig(hasAgent = false).use { r ->
        r.scene(h = 2400, density = 1f).use { s ->
            s.frames(30)
            click(s, SetupTags.ADD_DEVICE)
            type(s, AddDeviceTags.CONTACT, "CIRIS-V4-EXAMPLE")
            r.join.startAnswer = { waiting }
            r.read(s)
        }
    }

    /** To the end of setup, where the request goes out. [status] is what the node says of it from then on. */
    private fun SetupRig.toApply(s: FirstRunKit.Scene, status: () -> AddDeviceProgress) {
        for (step in listOf("you", "secure", "private")) next(s, step)
        assertNull(seen[AddDeviceTags.MATCH_CODE], "Review itself waits for nobody")
        join.statusAnswer = status
        next(s, "review")
    }

    // csd-case: CSD-093 send=done
    // csd-case: CSD-093 join.phase=waiting
    // csd-case: CSD-093 join.phase=joined
    @Test
    fun aRequestFirstSentAtTheEndOfSetupShowsWhatToCompare() = joining { s ->
        toApply(s) { waiting }
        until(s, "the code") { AddDeviceTags.MATCH_CODE in seen }
        assertEquals(1, join.calls.count { it == "start" }, "sent once, by the join itself: ${join.calls}")
        assertEquals("482913", seen[AddDeviceTags.MATCH_CODE]?.text)
        assertEquals("harbor lantern quartz", seen[AddDeviceTags.MATCH_WORDS]?.text)
        assertEquals("pending", seen[joinLine]?.text, "its line is under way")
        assertFalse(AddDeviceTags.NEW_REQUEST in seen, "nothing here sends a second request")

        join.statusAnswer = { AddDeviceProgress(state = "seated", person = "eric-v1", nodeOwner = "bound", session = "waiting") }
        until(s, "the seat") { AddDeviceTags.MATCH_CODE !in seen && seen[joinLine]?.text == "done" }
        assertFalse(AddDeviceTags.STATUS in seen, "the line says the rest")
    }

    // csd-case: CSD-093 join.phase=dialling
    @Test
    fun beforeTheDigitsArriveItSaysThatItIsReachingTheOtherDevice() = joining { s ->
        join.startAnswer = { AddDeviceProgress(state = "dialling", person = "eric-v1", sessionPickup = "pickup") }
        toApply(s) { AddDeviceProgress(state = "dialling", person = "eric-v1") }
        until(s, "the line") { AddDeviceTags.STATUS in seen }
        assertNull(seen[AddDeviceTags.MATCH_CODE], "no digits the node didn't send")
        join.statusAnswer = { waiting }
        until(s, "the code") { AddDeviceTags.MATCH_CODE in seen }
    }

    // csd-case: CSD-093 join.phase=denied
    @Test
    fun aDeniedRequestLeavesTheLineItsReasonAndOneTryAgain() = joining { s ->
        toApply(s) { AddDeviceProgress(state = "denied", reasonId = "add_device.denied") }
        until(s, "the end") { seen[joinLine]?.text == "failed" }
        assertNull(seen[AddDeviceTags.MATCH_CODE])
        assertNull(seen[AddDeviceTags.NEW_REQUEST])
        assertTrue(TestAutomation.hasClickHandler("${SetupTags.APPLY}__act.join"))
    }

    // csd-case: CSD-093 result=refused
    // csd-case: CSD-093 send=refused
    @Test
    fun sendSaysWhyItIsOffWhileThereIsNoCode() = joining { s ->
        val needs = "Paste or scan the code from your other device first."
        val reason = AddDeviceTags.SEND_REASON
        assertNull(seen[reason])
        type(s, AddDeviceTags.CONTACT, "  ")
        assertFalse(TestAutomation.hasClickHandler(AddDeviceTags.SEND))
        assertEquals(needs, seen[reason]?.text)

        // The same for Try again after a refusal.
        type(s, AddDeviceTags.CONTACT, "CIRIS-V4-EXAMPLE")
        join.startAnswer = { throw ai.ciris.mobile.shared.api.NodeRefusal("add_device.malformed_code", "english", 400) }
        click(s, AddDeviceTags.SEND)
        until(s, "the refusal") { AddDeviceTags.REFUSAL in seen }
        assertNull(seen[reason])
        type(s, AddDeviceTags.CONTACT, "")
        assertEquals(needs, seen[reason]?.text)

        // And for a new request after an end.
        type(s, AddDeviceTags.CONTACT, "CIRIS-V4-EXAMPLE")
        join.startAnswer = { AddDeviceProgress(state = "denied", reasonId = "add_device.denied") }
        click(s, AddDeviceTags.SEND)
        until(s, "the end") { AddDeviceTags.NEW_REQUEST in seen }
        assertNull(seen[AddDeviceTags.NEW_REQUEST_REASON])
        type(s, AddDeviceTags.CONTACT, "")
        assertEquals(needs, seen[AddDeviceTags.NEW_REQUEST_REASON]?.text)
    }
}
