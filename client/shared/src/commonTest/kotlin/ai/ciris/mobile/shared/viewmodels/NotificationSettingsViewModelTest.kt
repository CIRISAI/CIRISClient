package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.NotificationsApi
import ai.ciris.mobile.shared.models.notifications.NotificationSettings
import ai.ciris.mobile.shared.models.notifications.NotificationSettingsAnswer
import ai.ciris.mobile.shared.models.notifications.PushAddress
import ai.ciris.mobile.shared.models.notifications.PushStanding
import ai.ciris.mobile.shared.models.notifications.PushState
import ai.ciris.mobile.shared.models.notifications.NotifyMode
import ai.ciris.mobile.shared.models.notifications.Quiet
import ai.ciris.mobile.shared.models.notifications.QuietSpan
import ai.ciris.mobile.shared.models.notifications.Told
import ai.ciris.mobile.shared.notifications.PushRegistrar
import ai.ciris.mobile.shared.platform.PushSource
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
    // Waking this device: the address the app handed over, and what the device says of it.
    var address: PushAddress? = null
    var announced = true
    var gatewayTakes = true
    var pushError: Exception? = null
    val handedOver = mutableListOf<PushAddress>()
    var forgotten = 0
    private fun standing(): PushStanding {
        val state = when {
            !(kept.on && kept.push) -> PushState.OFF
            !announced -> PushState.NOT_ANNOUNCED
            address == null -> PushState.NO_TOKEN
            gatewayTakes -> PushState.REGISTERED
            else -> PushState.WAITING
        }
        return PushStanding(kept.on && kept.push, state, address?.platform, devicesTold = 0, handles = 0)
    }
    override suspend fun push(nodeUrl: String): PushStanding { pushError?.let { throw it }; return standing() }
    override suspend fun handOver(nodeUrl: String, address: PushAddress): PushStanding { pushError?.let { throw it }; handedOver += address; this.address = address; return standing() }
    override suspend fun forget(nodeUrl: String): PushStanding { pushError?.let { throw it }; forgotten++; address = null; return standing() }
}

/** This device's push service: what it gives when asked, and how often it was asked. */
private class Service(var gives: PushAddress? = PushAddress("fcm", "an-invented-token")) : PushSource {
    var asked = 0
    var listener: ((PushAddress) -> Unit)? = null
    override suspend fun address(): PushAddress? { asked++; return gives }
    override fun onNew(listener: (PushAddress) -> Unit) { this.listener = listener }
}

class NotificationSettingsViewModelTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private var zone = -360
    private fun page(device: Device) = NotificationSettingsViewModel(device, { "http://node.test" }, { zone }).also { made += it; it.open() }
    private fun page(device: Device, service: Service) =
        NotificationSettingsViewModel(device, { "http://node.test" }, { zone }, PushRegistrar(device, { "http://node.test" }, service)).also { made += it; it.open() }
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

    // ── Waking this device while CIRIS is closed ─────────────────────────────

    @Test fun aDeviceNothingWakesIsNotAskedAboutWaking() {
        val device = Device()
        val vm = page(device)
        assertFalse(vm.wakeable); assertNull(vm.push.value)
        vm.change { it.withPush(true) }
        assertTrue(device.handedOver.isEmpty(), "a computer has no address to hand over")
    }

    @Test fun thePushServiceIsNotAskedBeforeThePersonSaysSo() {
        val device = Device(); val service = Service()
        val vm = page(device, service)
        assertTrue(vm.wakeable)
        assertEquals(PushState.OFF, vm.push.value?.state)
        assertEquals(0, service.asked, "asking tells the service that this app is on this device")
        assertTrue(device.handedOver.isEmpty())
    }

    @Test fun turningItOnHandsTheAddressOverAndSaysHowItStands() {
        val device = Device(); val service = Service()
        val vm = page(device, service)
        vm.change { it.withPush(true) }
        assertTrue(device.kept.push)
        assertEquals(listOf(service.gives), device.handedOver.toList())
        assertEquals(PushState.REGISTERED, vm.push.value?.state)
        assertFalse(vm.saving.value); assertEquals(NotificationsWrite.NONE, vm.result.value)
        // A change that is not about waking hands nothing over again.
        vm.change { it.withRepeatCalls(false) }
        assertEquals(1, device.handedOver.size)
    }

    @Test fun whatTheDeviceSaysIsDrawnAndNothingElse() {
        val waiting = Device().apply { gatewayTakes = false }
        assertEquals(PushState.WAITING, page(waiting, Service()).also { vm -> vm.change { it.withPush(true) } }.push.value?.state)
        val quietDevice = Device().apply { announced = false }
        assertEquals(PushState.NOT_ANNOUNCED, page(quietDevice, Service()).also { vm -> vm.change { it.withPush(true) } }.push.value?.state)
        // The service gives no address: nothing is handed over, and the device says it has none.
        val none = Device()
        val vm = page(none, Service(gives = null)).also { vm -> vm.change { it.withPush(true) } }
        assertTrue(none.handedOver.isEmpty()); assertEquals(PushState.NO_TOKEN, vm.push.value?.state)
    }

    @Test fun turningItOffTakesTheAddressBack() {
        val device = Device(); val service = Service()
        val vm = page(device, service)
        vm.change { it.withPush(true) }
        vm.change { it.withPush(false) }
        assertEquals(1, device.forgotten); assertNull(device.address)
        assertEquals(PushState.OFF, vm.push.value?.state)
        // Notifications off as a whole is the same: nothing is to be shown, so nothing wakes the phone.
        vm.change { it.withPush(true) }
        vm.change { it.withOn(false) }
        assertEquals(2, device.forgotten); assertNull(device.address)
    }

    @Test fun openingThePageSetsRightWhatWasLeftUndone() {
        // Asked to be woken, and the device holds no address (the service gave none last time): it is handed over now.
        val lacking = Device("""{"v": 1, "revision": 1, "on": true, "push": {"on": true}}""")
        assertEquals(PushState.REGISTERED, page(lacking, Service()).push.value?.state)
        assertEquals(1, lacking.handedOver.size)
        // Not asked, and the device still holds one: it is taken back.
        val left = Device().apply { address = PushAddress("fcm", "an-older-invented-token") }
        assertEquals(PushState.OFF, page(left, Service()).push.value?.state)
        assertEquals(1, left.forgotten)
        // Held already: opening the page hands nothing over again (a start of the app does that).
        val held = Device("""{"v": 1, "revision": 1, "on": true, "push": {"on": true}}""").apply { address = PushAddress("fcm", "an-invented-token"); announced = false }
        val service = Service()
        assertEquals(PushState.NOT_ANNOUNCED, page(held, service).push.value?.state)
        assertTrue(held.handedOver.isEmpty()); assertEquals(0, service.asked)
    }

    @Test fun aDeviceThatDoesNotSayHowItStandsDrawsNothingOfIt() {
        val device = Device().apply { pushError = NodeRefusal(null, null, 404) }
        val vm = page(device, Service())
        vm.change { it.withPush(true) }
        assertTrue(device.kept.push, "the setting itself was saved")
        assertNull(vm.push.value); assertEquals(NotificationsWrite.NONE, vm.result.value)
    }
}

/** [PushRegistrar]: what a start of the app does with the address, written once for every push service. */
class PushRegistrarTest {
    private fun device(doc: String) = Device(doc)

    @Test fun aStartHandsTheAddressOverWhereThePersonAskedToBeWoken() = kotlinx.coroutines.test.runTest {
        val device = device("""{"v": 1, "revision": 1, "on": true, "push": {"on": true}}"""); val service = Service()
        val now = PushRegistrar(device, { "http://node.test" }, service).atStart()
        assertEquals(PushState.REGISTERED, now.state); assertEquals(1, device.handedOver.size)
        // Every start again: the device may have lost it, and the service may have given another.
        service.gives = PushAddress("fcm", "another-invented-token")
        PushRegistrar(device, { "http://node.test" }, service).atStart()
        assertEquals(2, device.handedOver.size); assertEquals(service.gives, device.address)
    }

    @Test fun aStartAsksNoServiceWhereThePersonDidNotAsk() = kotlinx.coroutines.test.runTest {
        val device = device("""{"v": 1, "revision": 1, "on": true}"""); val service = Service()
        assertEquals(PushState.OFF, PushRegistrar(device, { "http://node.test" }, service).atStart().state)
        assertEquals(0, service.asked); assertEquals(0, device.forgotten, "nothing is held, so nothing is taken back")
        // An address left from before the switch went off is taken back.
        device.address = PushAddress("apns", "0a1b2c")
        PushRegistrar(device, { "http://node.test" }, service).atStart()
        assertEquals(1, device.forgotten); assertEquals(0, service.asked)
    }

    @Test fun theAddressIsInNothingThatIsPrinted() {
        val address = PushAddress("apns", "0a1b2c3d4e5f", sandbox = true)
        assertFalse(address.toString().contains("0a1b2c3d4e5f"))
        assertEquals("""{"platform":"apns","token":"0a1b2c3d4e5f","sandbox":true}""", address.body().toString())
        assertEquals("""{"platform":"web","token":"https://push.example/abc","p256dh":"k","auth":"a"}""", PushAddress("web", "https://push.example/abc", p256dh = "k", auth = "a").body().toString())
    }

    @Test fun aWordThisAppDoesNotKnowIsNotGuessedAt() {
        fun parse(raw: String) = PushStanding.parse(Json.parseToJsonElement(raw).jsonObject)
        val known = parse("""{"on": true, "state": "registered", "platform": "fcm", "gateways": ["a"], "devices_told": 2, "handles": ["x", "y", "z"]}""")
        assertEquals(PushStanding(true, PushState.REGISTERED, "fcm", 2, 3), known)
        assertNull(parse("""{"on": true, "state": "paused"}""")?.state)
        assertNull(parse("""{"on": true}"""), "an answer with no state is no answer")
        assertNull(parse("""{"on": false, "state": "no_token", "platform": null}""")?.platform)
    }
}
