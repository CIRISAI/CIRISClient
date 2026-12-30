package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.NotificationsApi
import ai.ciris.mobile.shared.models.notifications.NotificationSettings
import ai.ciris.mobile.shared.models.notifications.NotificationSettingsAnswer
import ai.ciris.mobile.shared.models.notifications.NotifyMode
import ai.ciris.mobile.shared.models.notifications.Quiet
import ai.ciris.mobile.shared.models.notifications.QuietSpan
import ai.ciris.mobile.shared.models.notifications.Told
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The device: keeps one document, counts its revision, and answers as it is told to. */
private class Device(start: String = """{"v": 1, "revision": 1, "on": true}""") : NotificationsApi {
    var kept = NotificationSettings(Json.parseToJsonElement(start).jsonObject)
    var quiet = false
    var readError: Exception? = null
    var writeError: Exception? = null
    var writeGate: CompletableDeferred<Unit>? = null
    val writes = mutableListOf<NotificationSettings>()
    var reads = 0
    override suspend fun read(nodeUrl: String): NotificationSettingsAnswer { reads++; readError?.let { throw it }; return NotificationSettingsAnswer(kept, quiet) }
    override suspend fun write(nodeUrl: String, settings: NotificationSettings): NotificationSettingsAnswer {
        writes += settings
        writeGate?.await()
        writeError?.let { throw it }
        if (settings.revision != kept.revision) throw NodeRefusal("notifications.changed_meanwhile", "Another window changed these settings.", 409, body = """{"reason_id": "notifications.changed_meanwhile", "settings": ${kept.doc}, "dnd_on": $quiet}""")
        kept = NotificationSettings(kotlinx.serialization.json.JsonObject(settings.doc + ("revision" to JsonPrimitive(kept.revision + 1))))
        return NotificationSettingsAnswer(kept, quiet)
    }
}

class NotificationSettingsViewModelTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private var zone = -360
    private fun page(device: Device) = NotificationSettingsViewModel(device, { "http://node.test" }, { zone }).also { made += it; it.open() }
    private fun NotificationSettingsViewModel.settings() = assertIs<NotificationsRead.Loaded>(read.value).settings

    @Test fun thePageAsksWhenItOpensAndDrawsWhatTheDeviceHolds() {
        val device = Device().apply { quiet = true }
        val vm = page(device)
        val read = assertIs<NotificationsRead.Loaded>(vm.read.value)
        assertTrue(read.settings.on); assertTrue(read.quietNow, "the device says whether do not disturb is on now; the page does not work it out")
        assertEquals(1, device.reads)
    }

    @Test fun aDeviceWithoutTheSettingsIsNotDrawnAsEmpty() {
        val vm = page(Device().apply { readError = NodeRefusal(null, null, 404) })
        assertEquals(NotificationsRead.NotOnThisDevice, vm.read.value)
    }

    @Test fun theDevicesRefusalAndNoAnswerAreTwoThings() {
        val no = NodeRefusal("auth.owner_gate.not_owner", "Only the owner may.", 403)
        assertEquals(no, assertIs<NotificationsRead.Failed>(page(Device().apply { readError = no }).read.value).refusal)
        assertNull(assertIs<NotificationsRead.Failed>(page(Device().apply { readError = RuntimeException("connection reset") }).read.value).refusal)
    }

    @Test fun aChangeIsSavedAtOnceAsTheWholeDocumentWithTheRevisionRead() {
        val device = Device("""{"v": 1, "revision": 4, "on": true, "from_a_newer_app": 1}""")
        val vm = page(device)
        vm.change { it.withCalls(Told(NotifyMode.SILENT)) }
        assertEquals(1, device.writes.size)
        assertEquals(4, device.writes.single().revision)
        assertEquals(JsonPrimitive(1), device.writes.single().doc["from_a_newer_app"], "the whole document goes back")
        assertEquals(5, vm.settings().revision, "what is drawn is the device's answer")
        assertEquals(NotifyMode.SILENT, vm.settings().calls.mode)
        assertEquals(NotificationsWrite.NONE, vm.result.value); assertFalse(vm.saving.value)
        assertEquals(1, device.reads, "the answer to the change is the settings: nothing more is asked")
    }

    @Test fun whileOneChangeIsOutNoOtherIsSent() {
        val device = Device().apply { writeGate = CompletableDeferred() }
        val vm = page(device)
        vm.change { it.withOn(false) }
        assertTrue(vm.saving.value)
        vm.change { it.withRepeatCalls(false) }
        assertEquals(1, device.writes.size)
        device.writeGate!!.complete(Unit)
        assertFalse(vm.saving.value); assertFalse(vm.settings().on)
    }

    @Test fun aChangeThatChangesNothingIsNotSent() {
        val device = Device()
        page(device).change { it.withOn(true) }
        assertEquals(0, device.writes.size)
    }

    @Test fun whenAnotherWindowWasQuickerThePageSaysNotSavedAndDrawsThePresentSettings() {
        val device = Device()
        val vm = page(device)
        // The same person, in another window: the device holds a newer revision than this page read.
        device.kept = NotificationSettings(Json.parseToJsonElement("""{"v": 1, "revision": 9, "on": true, "calls": {"sound": "bell"}}""").jsonObject)
        vm.change { it.withOn(false) }
        assertEquals(NotificationsWrite.REFUSED, vm.result.value)
        assertEquals("notifications.changed_meanwhile", vm.refusal.value?.reasonId)
        assertEquals(9, vm.settings().revision); assertEquals("bell", vm.settings().calls.sound); assertTrue(vm.settings().on)
        assertEquals(1, device.reads, "the refusal carried the present settings")
        // The next change is made on those, and goes through.
        vm.change { it.withOn(false) }
        assertEquals(NotificationsWrite.NONE, vm.result.value); assertNull(vm.refusal.value)
        assertFalse(vm.settings().on); assertEquals("bell", vm.settings().calls.sound)
    }

    @Test fun anyOtherNoIsSaidAndTheSettingsAreReadAgain() {
        val device = Device().apply { writeError = NodeRefusal("notifications.unknown_field", "The device doesn't know \"x\".", 400) }
        val vm = page(device)
        vm.change { it.withOn(false) }
        assertEquals(NotificationsWrite.REFUSED, vm.result.value)
        assertEquals(2, device.reads); assertTrue(vm.settings().on, "nothing is drawn that the device did not say")
        assertFalse(vm.saving.value)
    }

    @Test fun noAnswerIsNotKnownAndNeverARefusal() {
        val device = Device().apply { writeError = RuntimeException("connection reset") }
        val vm = page(device)
        vm.change { it.withQuietNow(Quiet(null)) }
        assertEquals(NotificationsWrite.NOT_KNOWN, vm.result.value); assertNull(vm.refusal.value)
        assertEquals(2, device.reads, "it is read again, to see what the device holds")
        vm.clearResult()
        assertEquals(NotificationsWrite.NONE, vm.result.value)
    }

    @Test fun theTimesAreSentWithThisDevicesZoneAndAgainWhenItHasMoved() {
        val device = Device()
        val vm = page(device)
        vm.changeTimes(listOf(QuietSpan(listOf(1, 2, 3, 4, 5), "22:00", "07:00")))
        assertEquals(-360, device.kept.utcOffsetMin)
        // The person travels: the next time the page opens, the device is told the new zone, with nothing pressed and nothing said.
        zone = 60
        vm.open()
        assertEquals(60, device.kept.utcOffsetMin)
        assertEquals(NotificationsWrite.NONE, vm.result.value)
        assertEquals(2, device.writes.size)
        // With no times set there is nothing the zone is for.
        val other = Device(); page(other)
        assertEquals(0, other.writes.size)
    }

    @Test fun anotherVisitDrawsNothingOfTheLastOnesOutcome() {
        val device = Device().apply { writeError = RuntimeException("gone") }
        val vm = page(device)
        vm.change { it.withOn(false) }
        assertEquals(NotificationsWrite.NOT_KNOWN, vm.result.value)
        vm.open()
        assertEquals(NotificationsWrite.NONE, vm.result.value)
    }
}
