package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.NotificationsApi
import ai.ciris.mobile.shared.calls.RingSound
import ai.ciris.mobile.shared.models.notifications.NotificationSettings
import ai.ciris.mobile.shared.models.notifications.NotificationSettingsAnswer
import ai.ciris.mobile.shared.models.notifications.PushAddress
import ai.ciris.mobile.shared.models.notifications.PushStanding
import ai.ciris.mobile.shared.models.notifications.PushState
import ai.ciris.mobile.shared.notifications.PushRegistrar
import ai.ciris.mobile.shared.platform.PushSource
import ai.ciris.mobile.shared.models.notifications.NotifyMode
import ai.ciris.mobile.shared.platform.SystemNotices
import ai.ciris.mobile.shared.platform.SystemNoticesAccess
import ai.ciris.mobile.shared.platform.systemNoticesOf
import ai.ciris.mobile.shared.sounds.Sound
import ai.ciris.mobile.shared.viewmodels.NotificationSettingsViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The device: keeps one document, counts its revision, and answers as it is told to. */
internal class NotifyDevice(start: String = """{"v": 1, "revision": 1, "on": true}""") : NotificationsApi {
    var kept = NotificationSettings(Json.parseToJsonElement(start).jsonObject)
    var quiet = false
    var readError: Exception? = null
    var writeError: Exception? = null
    var writeGate: CompletableDeferred<Unit>? = null
    val writes = mutableListOf<NotificationSettings>()
    override suspend fun read(nodeUrl: String): NotificationSettingsAnswer { readError?.let { throw it }; return NotificationSettingsAnswer(kept, quiet) }
    override suspend fun write(nodeUrl: String, settings: NotificationSettings): NotificationSettingsAnswer {
        writes += settings
        writeGate?.await()
        writeError?.let { throw it }
        kept = NotificationSettings(JsonObject(settings.doc + ("revision" to JsonPrimitive(kept.revision + 1))))
        return NotificationSettingsAnswer(kept, quiet)
    }
    // Waking this device: the address the app handed over, and what the device says of it.
    var address: PushAddress? = null
    var announced = true
    var gatewayTakes = true
    var pushError: Exception? = null
    var handOverError: Exception? = null
    var forgetError: Exception? = null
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
    override suspend fun handOver(nodeUrl: String, address: PushAddress): PushStanding { pushError?.let { throw it }; handOverError?.let { throw it }; handedOver += address; this.address = address; return standing() }
    override suspend fun forget(nodeUrl: String): PushStanding { pushError?.let { throw it }; forgetError?.let { throw it }; forgotten++; address = null; return standing() }
}

/** A phone's own system: what it says, what its question is answered with, and what the page asked of it. */
private class Phone(var says: SystemNotices, private val answers: SystemNotices = SystemNotices.ALLOWED) : SystemNoticesAccess {
    var asked = 0
    var opened = 0
    override suspend fun state() = says
    override suspend fun ask(): SystemNotices { asked++; says = answers; return says }
    override fun openSettings() { opened++ }
}

/** What the page asked the loudspeaker for. */
internal class Heard : RingSound {
    val played = mutableListOf<String>()
    override fun start() { played += "default" }
    override fun start(sound: Sound) { played += sound.name }
    override fun stop() {}
}

/**
 * The notifications page (CSD-155) drawn for real: what stands on it for what the device holds, and what a press sends.
 * The view model's own rules are `NotificationSettingsViewModelTest`'s.
 */
class NotificationsPageDrawnTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private val zone = TimeZone.of("America/Chicago")
    /** 2026-12-30 16:30 in Chicago. */
    private val now = Instant.parse("2026-12-30T22:30:00Z")

    private fun <T> page(
        device: NotifyDevice, heard: Heard? = Heard(), words: Boolean = true, iPhone: Boolean = false,
        system: SystemNoticesAccess = SystemNoticesAccess.Allowed, read: TaggedPage.() -> T,
    ): T {
        val vm = NotificationSettingsViewModel(device, { "http://node.test" }, { -360 }).also { made += it }
        return TaggedPage.of(words = words, content = { NotificationsScreen(vm, preview = heard, now = { now }, zone = zone, iPhone = iPhone, system = system) }, read = read)
    }

    // ── also when CIRIS is closed ──

    /** This phone's push service, as a test stands in for it. */
    private class Service(var gives: PushAddress? = PushAddress("fcm", "an-invented-token")) : PushSource {
        var asked = 0
        override suspend fun address(): PushAddress? { asked++; return gives }
        override fun onNew(listener: (PushAddress) -> Unit) {}
    }

    private fun <T> phonePage(device: NotifyDevice, service: Service = Service(), read: TaggedPage.() -> T): T {
        val vm = NotificationSettingsViewModel(device, { "http://node.test" }, { -360 }, PushRegistrar(device, { "http://node.test" }, service)).also { made += it }
        return TaggedPage.of(words = true, content = { NotificationsScreen(vm, now = { now }, zone = zone, system = SystemNoticesAccess.Allowed) }, read = read)
    }

    private val pushTags = listOf(NotificationsTags.PUSH_ON, NotificationsTags.PUSH_OFF, NotificationsTags.PUSH_STATE)
    private val notTold = "While CIRIS is closed, nothing new is shown or heard on this device."

    @Test fun aDeviceNothingWakesOffersNoSwitchAndSaysThatAClosedCirisTellsNothing() {
        page(NotifyDevice()) {
            for (tag in pushTags) assertFalse(tag in this, tag)
            assertEquals(notTold, tags[NotificationsTags.CLOSED])
        }
    }

    @Test fun onAPhoneTheSwitchIsOffUntilThePersonTurnsItOnAndNothingIsAskedOfThePushService() {
        val device = NotifyDevice(); val service = Service()
        phonePage(device, service) {
            assertEquals("Also when CIRIS is closed", tags[NotificationsTags.PUSH_ON])
            assertFalse(NotificationsTags.PUSH_OFF in this); assertFalse(NotificationsTags.PUSH_STATE in this)
            assertEquals(notTold, tags[NotificationsTags.CLOSED], "off is said as what it means")
            assertEquals(0, service.asked); assertTrue(device.handedOver.isEmpty())
        }
    }

    // csd-case: CSD-155 hand_over=done
    // csd-case: CSD-155 take_back=done
    @Test fun turningItOnSavesItHandsTheAddressOverAndSaysThatThePhoneIsWoken() {
        val device = NotifyDevice(); val service = Service()
        phonePage(device, service) {
            press(NotificationsTags.PUSH_ON)
            assertTrue(device.kept.push); assertEquals(listOf(service.gives), device.handedOver.toList())
            assertTrue(NotificationsTags.PUSH_OFF in this); assertFalse(NotificationsTags.PUSH_ON in this)
            assertEquals("This device is woken when something new comes in while CIRIS is closed.", tags[NotificationsTags.PUSH_STATE])
            assertFalse(NotificationsTags.CLOSED in this, "the two sentences are never both there")
            // Off again: the address is taken back, and the page says what that means.
            press(NotificationsTags.PUSH_OFF)
            assertFalse(device.kept.push); assertEquals(1, device.forgotten)
            assertEquals(notTold, tags[NotificationsTags.CLOSED]); assertFalse(NotificationsTags.PUSH_STATE in this)
        }
    }

    // csd-case: CSD-155 wake=ok
    @Test fun thePageSaysWhatTheDeviceSaysOfWakingItAndNoMore() {
        val on = """{"v": 1, "revision": 1, "on": true, "push": {"on": true}}"""
        phonePage(NotifyDevice(on).apply { gatewayTakes = false }) {
            assertEquals("This is still being set up. Until then, nothing new is shown or heard while CIRIS is closed.", tags[NotificationsTags.PUSH_STATE])
        }
        phonePage(NotifyDevice(on).apply { announced = false }) {
            assertEquals(
                "This device is not yet known to the federation, and only a device that is can be woken. While CIRIS is closed, nothing new is shown or heard on it.",
                tags[NotificationsTags.PUSH_STATE],
            )
        }
        phonePage(NotifyDevice(on), Service(gives = null)) {
            assertEquals(
                "The notification service has not given CIRIS an address for this device yet, so nothing new is shown or heard while CIRIS is closed. CIRIS asks again each time it starts.",
                tags[NotificationsTags.PUSH_STATE],
            )
        }
    }

    private val noAddress = "The notification service has not given CIRIS an address for this device yet, so nothing new is shown or heard while CIRIS is closed. CIRIS asks again each time it starts."

    // csd-case: CSD-155 hand_over=refused
    @Test fun anAddressTheDeviceRefusesLeavesThePageSayingThatItHasNone() {
        val device = NotifyDevice().apply { handOverError = NodeRefusal("notifications.not_a_push_address", "That is not an address a push service would take.", 400) }
        phonePage(device) {
            press(NotificationsTags.PUSH_ON)
            assertTrue(device.kept.push, "the switch itself was saved")
            assertEquals(noAddress, tags[NotificationsTags.PUSH_STATE], "the device still says it has none, and the page says no more")
            assertNull(device.address)
        }
    }

    // csd-case: CSD-155 hand_over=failed
    @Test fun aHandOverWithNoAnswerLeavesThePageSayingThatItHasNone() {
        val device = NotifyDevice().apply { handOverError = RuntimeException("connection reset") }
        phonePage(device) {
            press(NotificationsTags.PUSH_ON)
            assertEquals(noAddress, tags[NotificationsTags.PUSH_STATE])
        }
    }

    // csd-case: CSD-155 take_back=refused
    // csd-case: CSD-155 take_back=failed
    @Test fun anAddressThatCouldNotBeTakenBackIsTriedAgainAndThePageSaysOff() {
        val on = """{"v": 1, "revision": 1, "on": true, "push": {"on": true}}"""
        for (no in listOf(NodeRefusal("auth.owner_gate.no_session", "Sign in again.", 401), RuntimeException("connection reset"))) {
            val device = NotifyDevice(on).apply { address = PushAddress("fcm", "an-invented-token"); forgetError = no }
            phonePage(device) {
                press(NotificationsTags.PUSH_OFF)
                assertFalse(device.kept.push)
                assertTrue(NotificationsTags.PUSH_ON in this, "the device says off, so the switch is off")
                assertEquals(notTold, tags[NotificationsTags.CLOSED])
                assertEquals(0, device.forgotten); assertEquals("fcm", device.address?.platform)
                // The next change, or the next visit, finds the address still held and takes it back.
                device.forgetError = null
                press(NotificationsTags.PUSH_ON); press(NotificationsTags.PUSH_OFF)
                assertEquals(1, device.forgotten); assertNull(device.address)
            }
        }
    }

    // csd-case: CSD-155 wake=failed
    @Test fun aDeviceThatDoesNotSayHowItStandsOffersNoSwitch() {
        // An older device without the route, or no answer: nothing is promised, and nothing is offered that would do nothing.
        phonePage(NotifyDevice().apply { pushError = NodeRefusal(null, null, 404) }) {
            for (tag in pushTags) assertFalse(tag in this, tag)
            assertEquals(notTold, tags[NotificationsTags.CLOSED])
        }
    }

    @Test fun withNotificationsOffNothingOfWakingIsDrawn() {
        phonePage(NotifyDevice("""{"v": 1, "revision": 1, "on": false, "push": {"on": true}}""")) {
            for (tag in pushTags + NotificationsTags.CLOSED) assertFalse(tag in this, tag)
        }
    }

    // ── people and chats with settings of their own ──

    @Test fun peopleAndChatsWithSettingsOfTheirOwnAreListedAndEachOpensItsPage() {
        val ada = "urn:ietf:params:oauth:ckt:sha-256:AdaAdaAda"
        val device = NotifyDevice("""{"v": 1, "revision": 3, "on": true, "people": {"$ada": {"calls": {"sound": "bell"}}}, "rooms": {"group-Team": {"mute": {"until_ms": null}}, "group-Gone": {"messages": {"mode": "off"}}}}""")
        val opened = mutableListOf<OwnSubject>()
        val vm = NotificationSettingsViewModel(device, { "http://node.test" }, { -360 }).also { made += it }
        val names = mapOf(ada to "Ada", "group-Team" to "The team")
        TaggedPage.of(words = true, content = { NotificationsScreen(vm, now = { now }, zone = zone, system = SystemNoticesAccess.Allowed, nameOf = { names[it.id] }, onOwn = { opened += it }) }) {
            assertEquals("Ada", tags[NotificationsTags.own("AdaAdaAda")])
            assertEquals("The team", tags[NotificationsTags.own("group-Team")])
            // A chat this person is no longer in keeps its row: what was set for it can still be found and taken away.
            assertEquals("A chat that is not in your list", tags[NotificationsTags.own("group-Gone")])
            press(NotificationsTags.openPerson("AdaAdaAda")); press(NotificationsTags.openRoom("group-Gone"))
        }
        assertEquals(listOf(OwnSubject(OwnSubject.Kind.PERSON, ada), OwnSubject(OwnSubject.Kind.ROOM, "group-Gone")), opened)
    }

    @Test fun whereNobodyHasSettingsOfTheirOwnThereIsNoList() {
        page(NotifyDevice()) { assertTrue(tags.keys.none { it.startsWith("row_notifications_own") || it.startsWith("btn_notifications_open") }) }
    }

    // ── what the phone itself allows ──

    private val systemTags = listOf(NotificationsTags.SYSTEM, NotificationsTags.SYSTEM_ASK, NotificationsTags.SYSTEM_SETTINGS)

    // csd-case: CSD-155 system=ok
    @Test fun whereTheSystemAllowsItThePageSaysNothingOfIt() {
        page(NotifyDevice(), system = Phone(SystemNotices.ALLOWED)) { for (tag in systemTags) assertFalse(tag in this, tag) }
    }

    @Test fun aPhoneThatWasNotAskedYetSaysSoUnderTheSwitchAndThePressAsksIt() {
        val phone = Phone(SystemNotices.NOT_ASKED, answers = SystemNotices.ALLOWED)
        val device = NotifyDevice()
        page(device, system = phone) {
            assertEquals(
                "This device has not been asked yet whether CIRIS may show notifications. Until it allows them, nothing is shown outside CIRIS.",
                tags[NotificationsTags.SYSTEM],
            )
            assertTrue(canPress(NotificationsTags.SYSTEM_ASK)); assertFalse(NotificationsTags.SYSTEM_SETTINGS in this)
            // The switch still reads as the device holds it: the line is why it is not the whole truth.
            assertTrue(canPress(NotificationsTags.TURN_OFF))
            press(NotificationsTags.SYSTEM_ASK)
            assertEquals(1, phone.asked)
            for (tag in systemTags) assertFalse(tag in this, "$tag after a yes")
        }
        assertTrue(device.writes.isEmpty(), "the phone's answer is the phone's: nothing is saved on the device")
    }

    @Test fun aNoToThePhonesQuestionLeavesTheWayToItsSettings() {
        val phone = Phone(SystemNotices.NOT_ASKED, answers = SystemNotices.REFUSED)
        page(NotifyDevice(), system = phone) {
            press(NotificationsTags.SYSTEM_ASK)
            assertEquals(
                "This device's own settings do not let CIRIS show notifications. Nothing is shown outside CIRIS until that is changed there.",
                tags[NotificationsTags.SYSTEM],
            )
            assertFalse(NotificationsTags.SYSTEM_ASK in this, "a phone asks once")
            press(NotificationsTags.SYSTEM_SETTINGS)
            assertEquals(1, phone.opened); assertEquals(1, phone.asked)
        }
    }

    // csd-case: CSD-155 system=failed
    @Test fun aPhoneThatDoesNotAnswerIsNotSaidToRefuse() {
        val silent = object : SystemNoticesAccess {
            override suspend fun state(): SystemNotices = throw IllegalStateException("no answer")
            override suspend fun ask(): SystemNotices = throw IllegalStateException("no answer")
            override fun openSettings() = Unit
        }
        page(NotifyDevice(), system = silent) {
            assertEquals("populated", tags[NotificationsTags.STATE])
            for (tag in systemTags) assertFalse(tag in this, tag)
        }
    }

    @Test fun withNotificationsOffInCirisThePhonesAnswerIsNotTheReasonAndIsNotDrawn() {
        page(NotifyDevice("""{"v": 1, "revision": 2, "on": false}"""), system = Phone(SystemNotices.REFUSED)) {
            assertTrue(NotificationsTags.NOTHING_SHOWN in this)
            for (tag in systemTags) assertFalse(tag in this, tag)
        }
    }

    @Test fun whatAndroidSaysBecomesOneOfThree() {
        // Android 13 and later: a question, then the system's settings.
        assertEquals(SystemNotices.NOT_ASKED, systemNoticesOf(asksFirst = true, granted = false, turnedOn = false, saidNo = false))
        assertEquals(SystemNotices.REFUSED, systemNoticesOf(asksFirst = true, granted = false, turnedOn = false, saidNo = true))
        assertEquals(SystemNotices.ALLOWED, systemNoticesOf(asksFirst = true, granted = true, turnedOn = true, saidNo = false))
        // Yes once, and turned on again in the settings after a no: what the system says now is what holds.
        assertEquals(SystemNotices.ALLOWED, systemNoticesOf(asksFirst = true, granted = true, turnedOn = true, saidNo = true))
        assertEquals(SystemNotices.REFUSED, systemNoticesOf(asksFirst = true, granted = true, turnedOn = false, saidNo = false))
        // Before 13 there is no question: on, or off in the settings.
        assertEquals(SystemNotices.ALLOWED, systemNoticesOf(asksFirst = false, granted = true, turnedOn = true, saidNo = false))
        assertEquals(SystemNotices.REFUSED, systemNoticesOf(asksFirst = false, granted = true, turnedOn = false, saidNo = false))
    }

    // csd-case: CSD-155 settings=ok
    // csd-case: CSD-155 settings.kind=served
    @Test fun aDeviceNobodyChangedDrawsEveryRowWithWhatHoldsWhenNothingIsSet() {
        page(NotifyDevice()) {
            assertEquals("populated", tags[NotificationsTags.STATE])
            assertTrue(canPress(NotificationsTags.TURN_OFF)); assertFalse(NotificationsTags.TURN_ON in this)
            // Messages and calls make their sound, a stranger's request is shown silently: what the device does unset.
            assertEquals("With a sound", tags[NotificationsTags.MESSAGES])
            assertEquals("Ring", tags[NotificationsTags.CALLS])
            assertEquals("Silent", tags[NotificationsTags.REQUESTS])
            assertEquals("Standard", tags[NotificationsTags.MESSAGE_SOUND])
            assertEquals("Standard", tags[NotificationsTags.RING])
            // The answer that is held is no control; each other one is.
            assertFalse(canPress(NotificationsTags.setCalls("sound")))
            for (other in listOf("silent", "off")) assertTrue(canPress(NotificationsTags.setCalls(other)), other)
            for (other in listOf("bell", "pulse", "soft")) assertTrue(canPress(NotificationsTags.setRing(other)), other)
            assertFalse(NotificationsTags.QUIET_NOW in this)
            for (way in listOf(NotificationsTags.QUIET_HOUR, NotificationsTags.QUIET_MORNING, NotificationsTags.QUIET_ON)) assertTrue(canPress(way), way)
            assertTrue(canPress(NotificationsTags.REPEAT_OFF), "a second call gets through unless turned off")
            assertEquals("While CIRIS is closed, nothing new is shown or heard on this device.", tags[NotificationsTags.CLOSED])
            for (line in listOf(NotificationsTags.SAVING, NotificationsTags.NOT_SAVED, NotificationsTags.NOT_KNOWN, NotificationsTags.NOTHING_SHOWN)) assertFalse(line in this, line)
        }
    }

    @Test fun onAnIPhoneThePageSaysCirisHasToBeOpen() {
        page(NotifyDevice(), iPhone = true) {
            assertEquals(
                "While CIRIS is closed, nothing new is shown or heard on this device. On an iPhone, CIRIS has to be open on the screen.",
                tags[NotificationsTags.CLOSED],
            )
        }
    }

    @Test fun turnedOffThePageSaysNothingIsShownAndOffersOnlyTheSwitch() {
        val device = NotifyDevice("""{"v": 1, "revision": 4, "on": false, "calls": {"mode": "silent"}}""")
        page(device) {
            assertEquals("populated", tags[NotificationsTags.STATE])
            assertTrue(canPress(NotificationsTags.TURN_ON)); assertFalse(NotificationsTags.TURN_OFF in this)
            assertEquals("Nothing is shown outside CIRIS on this device. New messages are still in their chats.", tags[NotificationsTags.NOTHING_SHOWN])
            for (row in listOf(NotificationsTags.MESSAGES, NotificationsTags.CALLS, NotificationsTags.REQUESTS, NotificationsTags.QUIET_HOUR, NotificationsTags.CLOSED)) assertFalse(row in this, row)
            press(NotificationsTags.TURN_ON)
            assertTrue(canPress(NotificationsTags.TURN_OFF))
            assertTrue(NotificationsTags.CALLS in this)
        }
        // The one member changed; what else the device holds went back as it came.
        assertTrue(device.writes.single().on)
        assertEquals(NotifyMode.SILENT, device.writes.single().calls.mode)
        assertEquals(4, device.writes.single().revision)
    }

    // csd-case: CSD-155 save=done
    @Test fun aModeIsSavedAtOnceAndItsSoundChoiceGoesWithIt() {
        val device = NotifyDevice()
        page(device) {
            press(NotificationsTags.setCalls("silent"))
            assertEquals("Silent", tags[NotificationsTags.CALLS])
            assertFalse(NotificationsTags.RING in this, "a call that makes no sound has no ring to choose")
            assertTrue(NotificationsTags.MESSAGE_SOUND in this)
            press(NotificationsTags.setRequests("off"))
            assertEquals("Off", tags[NotificationsTags.REQUESTS])
            // The answer that is held already is not offered again.
            assertFalse(canPress(NotificationsTags.setRequests("off")))
        }
        assertEquals(NotifyMode.SILENT, device.writes[0].calls.mode)
        assertEquals(2, device.writes.size)
        assertEquals(NotifyMode.OFF, device.kept.requests)
        assertEquals(NotifyMode.SILENT, device.kept.calls.mode)
    }

    @Test fun aChosenSoundIsHeardAndSaved() {
        val device = NotifyDevice()
        val heard = Heard()
        page(device, heard) {
            press(NotificationsTags.setRing("bell"))
            assertEquals("Bell", tags[NotificationsTags.RING])
            press(NotificationsTags.setMessageSound("chime"))
            assertEquals("Chime", tags[NotificationsTags.MESSAGE_SOUND])
        }
        assertEquals(listOf("bell", "chime"), heard.played)
        assertEquals("bell", device.kept.calls.sound)
        assertEquals("chime", device.kept.messages.sound)
    }

    @Test fun aSoundThisAppDoesNotKnowIsShownAsTheFirstOfTheList() {
        page(NotifyDevice("""{"v": 1, "revision": 1, "calls": {"sound": "harp_from_a_newer_app"}}""")) {
            assertEquals("Standard", tags[NotificationsTags.RING])
        }
    }

    @Test fun doNotDisturbIsBegunForAnHourUntilTheMorningOrUntilTurnedOffAndEnded() {
        val device = NotifyDevice()
        page(device) {
            press(NotificationsTags.QUIET_HOUR)
            assertEquals("Do not disturb in CIRIS is on until 17:30.", tags[NotificationsTags.QUIET_NOW])
            for (way in listOf(NotificationsTags.QUIET_HOUR, NotificationsTags.QUIET_MORNING, NotificationsTags.QUIET_ON)) assertFalse(way in this, way)
            press(NotificationsTags.QUIET_END)
            assertFalse(NotificationsTags.QUIET_NOW in this)
            press(NotificationsTags.QUIET_MORNING)
            assertEquals("Do not disturb in CIRIS is on until 07:00.", tags[NotificationsTags.QUIET_NOW])
            press(NotificationsTags.QUIET_END)
            press(NotificationsTags.QUIET_ON)
            assertEquals("Do not disturb in CIRIS is on until you turn it off.", tags[NotificationsTags.QUIET_NOW])
        }
        assertEquals(now.toEpochMilliseconds() + 3_600_000L, device.writes[0].quietNow?.untilMs)
        assertNull(device.writes[1].quietNow)
        // 07:00 on 31 December in Chicago.
        assertEquals(Instant.parse("2026-12-31T13:00:00Z").toEpochMilliseconds(), device.writes[2].quietNow?.untilMs)
        assertNull(device.writes[4].quietNow?.untilMs)
        assertTrue(device.writes[4].quietNow != null)
    }

    @Test fun quietByItsSetTimesIsSaidAndIsNotEndedByHand() {
        page(NotifyDevice().apply { quiet = true }) {
            assertEquals("Do not disturb in CIRIS is on now, by its set times.", tags[NotificationsTags.QUIET_NOW])
            assertFalse(NotificationsTags.QUIET_END in this)
            assertTrue(canPress(NotificationsTags.QUIET_ON))
        }
    }

    @Test fun doNotDisturbThatRanOutIsNotDrawnAsOn() {
        val before = now.toEpochMilliseconds() - 60_000
        page(NotifyDevice("""{"v": 1, "revision": 2, "dnd": {"now": {"until_ms": $before}}}""")) {
            assertFalse(NotificationsTags.QUIET_NOW in this)
            assertTrue(canPress(NotificationsTags.QUIET_HOUR))
        }
    }

    @Test fun theSecondCallSwitchIsSaved() {
        val device = NotifyDevice()
        page(device) {
            press(NotificationsTags.REPEAT_OFF)
            assertTrue(canPress(NotificationsTags.REPEAT_ON))
        }
        assertFalse(device.kept.repeatCalls)
    }

    @Test fun whileAChangeIsOutThePageSaysSavingAndTakesNoOtherPress() {
        val device = NotifyDevice().apply { writeGate = CompletableDeferred() }
        page(device) {
            press(NotificationsTags.setMessages("silent"))
            assertEquals("Saving...", tags[NotificationsTags.SAVING])
            // The device has not answered: the page still draws what it holds, and takes no other press.
            assertEquals("With a sound", tags[NotificationsTags.MESSAGES])
            assertFalse(canPress(NotificationsTags.setCalls("off")))
            assertFalse(canPress(NotificationsTags.TURN_OFF)); assertFalse(canPress(NotificationsTags.QUIET_HOUR))
            assertEquals(1, device.writes.size)
            device.writeGate!!.complete(Unit)
            until("the device's answer") { NotificationsTags.SAVING !in this }
            assertEquals("Silent", tags[NotificationsTags.MESSAGES])
            assertEquals("Ring", tags[NotificationsTags.CALLS])
        }
    }

    // csd-case: CSD-155 save=refused
    // csd-case: CSD-155 write_result=refused
    @Test fun aChangeAnotherWindowWasQuickerThanIsSaidWithThePresentSettings() {
        val device = NotifyDevice().apply {
            writeError = NodeRefusal(
                "notifications.changed_meanwhile", "changed meanwhile", 409,
                body = """{"reason_id": "notifications.changed_meanwhile", "dnd_on": false, "settings": {"v": 1, "revision": 9, "on": true, "messages": {"mode": "off"}}}""",
            )
        }
        page(device) {
            press(NotificationsTags.setCalls("silent"))
            assertEquals(
                "Not saved. These settings were changed somewhere else in the meantime. They are shown here as they are now.",
                tags[NotificationsTags.NOT_SAVED],
            )
            assertEquals("Off", tags[NotificationsTags.MESSAGES], "the other window's change")
            assertEquals("Ring", tags[NotificationsTags.CALLS], "the press that was not saved is not drawn")
        }
    }

    // csd-case: CSD-155 save=failed
    // csd-case: CSD-155 write_result=not_known
    @Test fun noAnswerToAChangeIsSaidAsNotKnown() {
        val device = NotifyDevice().apply { writeError = RuntimeException("connection reset") }
        page(device) {
            press(NotificationsTags.TURN_OFF)
            assertEquals(
                "No answer came back, so it isn't known whether that was saved. These are the settings as this device has them.",
                tags[NotificationsTags.NOT_KNOWN],
            )
            assertTrue(canPress(NotificationsTags.TURN_OFF), "what the device was last known to hold")
        }
    }

    // csd-case: CSD-155 settings=failed
    @Test fun aReadThatFailedOffersToAskAgainAndDrawsNoRow() {
        val device = NotifyDevice().apply { readError = RuntimeException("no route to host") }
        page(device) {
            assertEquals("Couldn't read this device's notification settings.", tags[NotificationsTags.ERROR])
            assertEquals("error", tags[NotificationsTags.STATE])
            assertFalse(NotificationsTags.ROWS in this); assertFalse(NotificationsTags.MESSAGES in this)
            device.readError = null
            press(NotificationsTags.RETRY)
            assertEquals("populated", tags[NotificationsTags.STATE])
        }
    }

    // csd-case: CSD-155 settings.kind=refused
    @Test fun aDeviceThatRefusesTheReaderSaysSoInItsOwnWords() {
        val device = NotifyDevice().apply { readError = NodeRefusal("auth.owner_gate.not_owner", "owner only", 403) }
        page(device) {
            assertTrue(NotificationsTags.REFUSED in this)
            assertEquals("refused", tags[NotificationsTags.STATE])
            assertFalse(NotificationsTags.RETRY in this); assertFalse(NotificationsTags.ROWS in this)
        }
    }

    // csd-case: CSD-155 settings.kind=not_served
    @Test fun aDeviceWithoutTheRouteSaysItIsNotAvailableHere() {
        val device = NotifyDevice().apply { readError = NodeRefusal(null, null, 404) }
        page(device) {
            assertEquals("This isn't available on this device yet.", tags[NotificationsTags.NOT_HERE])
            assertEquals("not_on_this_node", tags[NotificationsTags.STATE])
            assertFalse(NotificationsTags.ROWS in this)
        }
    }

    @Test fun tomorrowMorningIsOnThisDevicesClock() {
        assertEquals(Instant.parse("2026-12-31T13:00:00Z").toEpochMilliseconds(), tomorrowMorningMs(now, zone))
        // Late at night it is still the next calendar day's morning.
        assertEquals(Instant.parse("2026-12-31T13:00:00Z").toEpochMilliseconds(), tomorrowMorningMs(Instant.parse("2026-12-31T05:30:00Z"), zone))
        assertEquals("07:00", clockOf(tomorrowMorningMs(now, zone), now, zone))
        assertEquals("2027-01-02 09:15", clockOf(Instant.parse("2027-01-02T15:15:00Z").toEpochMilliseconds(), now, zone))
    }
}
