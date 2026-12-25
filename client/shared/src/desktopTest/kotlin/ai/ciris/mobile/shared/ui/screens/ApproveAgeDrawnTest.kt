package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.AddDeviceOwnerApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.AddDeviceList
import ai.ciris.mobile.shared.models.federation.AddDeviceRow
import ai.ciris.mobile.shared.models.federation.CloseAddDeviceResponse
import ai.ciris.mobile.shared.models.federation.ConfirmAddDeviceResponse
import ai.ciris.mobile.shared.models.federation.DenyAddDeviceResponse
import ai.ciris.mobile.shared.models.federation.OpenAddDeviceResponse
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import ai.ciris.mobile.shared.viewmodels.ApproveDeviceViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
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
 * Approving a new device makes the person responsible for it, and that has to be an adult (CC 3.2, CIRISClient#684).
 * The device a person approves on says so itself, before anything is sent (CSD-094).
 */
class ApproveAgeDrawnTest {
    private val made = mutableListOf<ViewModel>()

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun tearDown() {
        stopViewModels(made)
        FirstRunKit.disarm()
        Dispatchers.resetMain()
    }

    /** [ended]: the request is over by the time the person says no, which the list doesn't show yet. */
    private class Owner(private val band: String?, private val ended: Boolean = false) : AddDeviceOwnerApi {
        val calls = mutableListOf<String>()
        private var state = "held"
        override suspend fun open(seconds: Long?) = OpenAddDeviceResponse(open = true, windowSecs = 600, code = "code", qrPayload = "qr")
        override suspend fun list() = AddDeviceList(
            open = true, windowSecsLeft = 500,
            requests = listOf(AddDeviceRow(link = 7, digits = "482913", words = listOf("amber", "otter"), shownSecsAgo = 20, state = state)),
        )
        override suspend fun close() = CloseAddDeviceResponse(open = false)
        override suspend fun confirm(link: Long): ConfirmAddDeviceResponse {
            calls += "confirm:$link"
            state = "confirmed"
            return ConfirmAddDeviceResponse(confirmed = true, link = link)
        }
        override suspend fun deny(link: Long): DenyAddDeviceResponse {
            calls += "deny:$link"
            if (ended) throw NodeRefusal("add_device.request_unknown", "no such pending request", 404)
            state = "denied"
            return DenyAddDeviceResponse(denied = true, link = link)
        }
        override suspend fun ageOnRecord(): String? { calls += "age"; return band }
    }

    private fun drawn(tag: String) = tag in FirstRunKit.registered
    private fun WordScene.press(tag: String) {
        assertTrue(TestAutomation.triggerClick(tag), "$tag takes no press; drawn: ${FirstRunKit.registered.keys.sorted()}")
        frames()
    }

    private fun card(owner: Owner, check: (WordScene) -> Unit) {
        val approving = ApproveDeviceViewModel(owner).also { made += it }
        WordScene(420, 1800) { FirstRunKit.Themed { ApproveDeviceCard(viewModel = approving) } }.use { s ->
            s.until("the request to be listed") { drawn(AddDeviceTags.approve("7")) }
            check(s)
        }
    }

    // csd-case: CSD-094 result=refused:mobile.approve_device_adult_required
    @Test
    fun aPersonRecordedAsUnderEighteenIsToldWhyAndNothingWasSent() {
        val owner = Owner("13_15")
        card(owner) { s ->
            s.press(AddDeviceTags.approve("7"))
            s.press("btn_${AddDeviceTags.CONFIRM_PREFIX}_confirm")
            s.until("the refusal") { drawn(AddDeviceTags.APPROVE_REFUSAL) }
            assertEquals(ADULT, s.words(AddDeviceTags.APPROVE_REFUSAL).last(), "the reason, with nothing under it")
            assertFalse(drawn(AddDeviceTags.APPROVE_OUTCOME), "no outcome is said: nothing was sent")
            assertEquals(listOf("age"), owner.calls)

            // The request is still there, and Deny ends it for the new device.
            s.press(AddDeviceTags.deny("7"))
            s.until("the no") { drawn(AddDeviceTags.APPROVE_OUTCOME) }
            assertEquals(listOf("age", "deny:7"), owner.calls)
            assertFalse(drawn(AddDeviceTags.APPROVE_REFUSAL))
        }
    }

    @Test
    fun anAdultApprovesAsBefore() {
        val owner = Owner("adult")
        card(owner) { s ->
            s.press(AddDeviceTags.approve("7"))
            s.press("btn_${AddDeviceTags.CONFIRM_PREFIX}_confirm")
            s.until("the answer") { drawn(AddDeviceTags.APPROVE_OUTCOME) }
            assertEquals("confirmed", FirstRunKit.registered[AddDeviceTags.APPROVE_OUTCOME]?.text)
            assertFalse(drawn(AddDeviceTags.APPROVE_REFUSAL))
            assertEquals(listOf("age", "confirm:7"), owner.calls)
        }
    }

    /** The node answers Approve and Deny of a request that is over alike, so nobody who said no may be told to have it asked again. */
    // csd-case: CSD-094 deny=refused
    @Test
    fun aNoToARequestThatIsOverSaysSoAndDoesNotCallForAnother() {
        card(Owner("adult", ended = true)) { s ->
            s.press(AddDeviceTags.deny("7"))
            s.until("the refusal") { drawn(AddDeviceTags.APPROVE_REFUSAL) }
            assertEquals(OVER, s.words(AddDeviceTags.APPROVE_REFUSAL).last(), "the reason, with nothing under it")
            assertFalse(drawn(AddDeviceTags.APPROVE_OUTCOME), "the device was not told no by this press")
        }
    }

    private companion object {
        const val ADULT = "This CIRIS ID is recorded as under 18, and the person responsible for a device has to be an adult. Nothing was sent and the device wasn't added."
        const val OVER = "That request isn't waiting any more. To add that device, send a new request from it."
    }
}
