package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.notifications.NotifyMode
import ai.ciris.mobile.shared.models.notifications.Own
import ai.ciris.mobile.shared.models.notifications.Quiet
import ai.ciris.mobile.shared.models.notifications.Told
import ai.ciris.mobile.shared.viewmodels.NotificationSettingsViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The notifications of one person and of one chat (CSD-155) drawn for real, against the same stand-in for the device
 * as the general page: what stands on it for what the device holds, and what a press sends.
 */
class NotificationsOwnPageDrawnTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private val zone = TimeZone.of("America/Chicago")
    /** 2026-12-30 16:30 in Chicago. */
    private val now = Instant.parse("2026-12-30T22:30:00Z")
    private val ada = OwnSubject(OwnSubject.Kind.PERSON, "urn:ietf:params:oauth:ckt:sha-256:AdaAdaAda")
    private val team = OwnSubject(OwnSubject.Kind.ROOM, "group-Team")
    private val T = NotificationsOwnTags

    private fun <X> page(device: NotifyDevice, who: OwnSubject = ada, name: String = "Ada", heard: Heard? = Heard(), read: TaggedPage.() -> X): X {
        val vm = NotificationSettingsViewModel(device, { "http://node.test" }, { -360 }).also { made += it }
        return TaggedPage.of(words = true, content = { NotificationsOwnScreen(vm, who, name, preview = heard, now = { now }, zone = zone) }, read = read)
    }

    // csd-case: CSD-155 own=ok
    // csd-case: CSD-155 own.kind=served
    @Test fun somebodyWithNothingOfTheirOwnIsLikeEverythingElseOnEveryRow() {
        page(NotifyDevice()) {
            assertEquals("Notifications for Ada", tags[T.TITLE])
            assertEquals("populated", tags[T.STATE])
            for (row in listOf(T.MESSAGES, T.MESSAGE_SOUND, T.CALLS, T.RING)) assertEquals("Like everything else", tags[row], row)
            assertFalse(canPress(T.setCalls("like")), "the answer that holds is no control")
            for (other in listOf("sound", "silent", "off")) assertTrue(canPress(T.setCalls(other)), other)
            for (other in listOf("default", "bell", "pulse", "soft")) assertTrue(canPress(T.setRing(other)), other)
            assertFalse(T.MUTED in this)
            for (way in listOf(T.MUTE_HOUR, T.MUTE_MORNING, T.MUTE_ON)) assertTrue(canPress(way), way)
            assertTrue(canPress(T.ALWAYS_ON)); assertFalse(T.ALWAYS_OFF in this)
            assertFalse(T.OFF_HERE in this)
        }
    }

    // csd-case: CSD-155 save_own=done
    @Test fun aRingOfTheirOwnIsHeardAndSavedForThatPersonAndNothingElseMoves() {
        val device = NotifyDevice("""{"v": 1, "revision": 5, "on": true, "calls": {"sound": "pulse"}, "people": {"urn:ietf:params:oauth:ckt:sha-256:Bob": {"always": true}}}""")
        val heard = Heard()
        page(device, heard = heard) {
            press(T.setRing("bell"))
            assertEquals("Bell", tags[T.RING])
            assertTrue(canPress(T.setRing("like")))
        }
        assertEquals(listOf("bell"), heard.played)
        val sent = device.writes.single()
        assertEquals(Own(calls = Told(sound = "bell")), sent.people[ada.id])
        assertEquals(true, sent.people["urn:ietf:params:oauth:ckt:sha-256:Bob"]?.always, "another person's own is sent back as it was read")
        assertEquals("pulse", sent.calls.sound)
        assertEquals(5, sent.revision)
    }

    @Test fun likeEverythingElseOnTheLastRowTakesThePersonOutOfTheDocument() {
        val device = NotifyDevice("""{"v": 1, "revision": 2, "on": true, "calls": {"sound": "pulse"}, "people": {"${ada.id}": {"calls": {"sound": "bell"}}}}""")
        val heard = Heard()
        page(device, heard = heard) {
            assertEquals("Bell", tags[T.RING])
            press(T.setRing("like"))
            assertEquals("Like everything else", tags[T.RING])
        }
        assertEquals(listOf("pulse"), heard.played, "what is heard is what will ring: the general ring")
        assertNull((device.writes.single().doc["people"] as? JsonObject)?.get(ada.id))
        assertNull(device.writes.single().doc["people"], "nobody is left with settings of their own")
    }

    @Test fun silentForOnePersonHasNoRingToChooseAndKeepsNoSound() {
        val device = NotifyDevice("""{"v": 1, "revision": 2, "on": true, "people": {"${ada.id}": {"calls": {"sound": "bell"}}}}""")
        page(device) {
            press(T.setCalls("silent"))
            assertEquals("Silent", tags[T.CALLS])
            assertFalse(T.RING in this)
        }
        assertEquals(Own(calls = Told(mode = NotifyMode.SILENT)), device.writes.single().people[ada.id])
    }

    @Test fun whereMessagesAreSilentForEverybodyAPersonHasNoSoundListUntilTheyAreSetToSound() {
        val device = NotifyDevice("""{"v": 1, "revision": 2, "on": true, "messages": {"mode": "silent"}}""")
        page(device) {
            assertEquals("Like everything else", tags[T.MESSAGES])
            assertFalse(T.MESSAGE_SOUND in this)
            press(T.setMessages("sound"))
            assertEquals("With a sound", tags[T.MESSAGES])
            assertEquals("Like everything else", tags[T.MESSAGE_SOUND])
        }
    }

    @Test fun muteForAnHourSaysUntilWhenAndIsTakenOffAgain() {
        val device = NotifyDevice()
        page(device, who = team, name = "The team") {
            press(T.MUTE_HOUR)
            assertEquals("Muted until 17:30.", tags[T.MUTED])
            for (way in listOf(T.MUTE_HOUR, T.MUTE_MORNING, T.MUTE_ON)) assertFalse(way in this, way)
            press(T.UNMUTE)
            assertFalse(T.MUTED in this)
        }
        assertEquals(Quiet(now.toEpochMilliseconds() + 3_600_000L), device.writes[0].rooms[team.id]?.mute)
        assertNull(device.writes[1].doc["rooms"])
    }

    @Test fun aMuteThatHasRunOutIsNotDrawnAsOn() {
        val device = NotifyDevice("""{"v": 1, "revision": 2, "on": true, "rooms": {"group-Team": {"mute": {"until_ms": ${now.toEpochMilliseconds() - 1}}}}}""")
        page(device, who = team, name = "The team") {
            assertFalse(T.MUTED in this)
            assertTrue(canPress(T.MUTE_ON))
            press(T.MUTE_ON)
            assertEquals("Muted until you turn it off.", tags[T.MUTED])
        }
    }

    @Test fun aChatHasNoAlwaysGetsThroughAndSendsNone() {
        val device = NotifyDevice()
        page(device, who = team, name = "The team") {
            assertFalse(T.ALWAYS_ON in this); assertFalse(T.ALWAYS_OFF in this)
            press(T.setMessages("off"))
        }
        val entry = (device.writes.single().doc["rooms"] as JsonObject)["group-Team"] as JsonObject
        assertEquals(setOf("messages"), entry.keys, "the device refuses a member it does not know")
    }

    @Test fun alwaysGetsThroughIsOneSwitchForAPerson() {
        val device = NotifyDevice()
        page(device) {
            press(T.ALWAYS_ON)
            assertTrue(canPress(T.ALWAYS_OFF)); assertFalse(T.ALWAYS_ON in this)
            press(T.ALWAYS_OFF)
            assertTrue(canPress(T.ALWAYS_ON))
        }
        assertEquals(true, device.writes[0].people[ada.id]?.always)
        assertNull(device.writes[1].doc["people"])
    }

    @Test fun withNotificationsOffOnThisDeviceThePageSaysWhyNothingComesOfItAndStillSets() {
        val device = NotifyDevice("""{"v": 1, "revision": 2, "on": false}""")
        page(device) {
            assertEquals("Nothing is shown outside CIRIS on this device. New messages are still in their chats.", tags[T.OFF_HERE])
            press(T.MUTE_ON)
            assertTrue(T.MUTED in this)
        }
        assertFalse(device.writes.single().on)
    }

    // csd-case: CSD-155 save_own=refused
    @Test fun aChangeMadeSomewhereElseMeanwhileIsNotOverwrittenAndThePageSaysSo() {
        val device = NotifyDevice()
        device.writeError = NodeRefusal("notifications.changed_meanwhile", "These settings were changed somewhere else in the meantime. They are shown here as they are now.", 409)
        page(device) {
            press(T.ALWAYS_ON)
            assertEquals("Not saved. These settings were changed somewhere else in the meantime. They are shown here as they are now.", tags[T.NOT_SAVED])
            assertTrue(canPress(T.ALWAYS_ON), "the switch reads as the device holds it")
        }
    }

    // csd-case: CSD-155 own.kind=not_served
    @Test fun aDeviceWithoutThePageSaysSoAndOffersNothing() {
        val device = NotifyDevice().apply { readError = NodeRefusal(null, null, 404) }
        page(device) {
            assertEquals("not_on_this_node", tags[T.STATE])
            assertFalse(T.MESSAGES in this)
        }
    }

    // csd-case: CSD-155 own.kind=refused
    @Test fun aDeviceThatRefusesTheReaderSaysWhyAndOffersNothing() {
        val device = NotifyDevice().apply { readError = NodeRefusal("auth.owner_gate.not_owner", "owner only", 403) }
        page(device) {
            assertEquals("refused", tags[T.STATE])
            assertTrue(T.REFUSED in this)
            assertFalse(T.MESSAGES in this); assertFalse(T.RETRY in this)
        }
    }

    // csd-case: CSD-155 own=failed
    @Test fun whereNothingReadableCameThePageOffersToAskAgain() {
        val device = NotifyDevice().apply { readError = IllegalStateException("no route to host") }
        page(device) {
            assertEquals("error", tags[T.STATE])
            assertTrue(canPress(T.RETRY))
            device.readError = null
            press(T.RETRY)
            assertEquals("populated", tags[T.STATE])
        }
    }

    // csd-case: CSD-155 save_own=failed
    @Test fun aChangeWithNoAnswerIsSaidToBeUnknownAndTheRowsAreAsTheDeviceHasThem() {
        val device = NotifyDevice().apply { writeError = IllegalStateException("connection reset") }
        page(device) {
            press(T.MUTE_ON)
            assertEquals(
                "No answer came back, so it isn't known whether that was saved. These are the settings as this device has them.",
                tags[T.NOT_KNOWN],
            )
            assertFalse(T.MUTED in this, "the device was read again and holds no mute")
        }
    }
}
