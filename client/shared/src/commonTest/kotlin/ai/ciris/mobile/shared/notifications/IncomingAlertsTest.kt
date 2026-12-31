package ai.ciris.mobile.shared.notifications

import ai.ciris.mobile.shared.calls.Tell
import ai.ciris.mobile.shared.models.notifications.IncomingEvent
import ai.ciris.mobile.shared.sounds.Sound
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What the app does when something comes in (CSD-155): the device says what a message, a request or an invitation
 * does here, and the app's own part only takes away. No sound is made and nothing is shown: both are recorders.
 */
class IncomingAlertsTest {
    private class Device {
        val heard = mutableListOf<String>()
        val shown = mutableListOf<IncomingNotice.Where>()
        var takenBack = 0
        var front = false
        var open: String? = null
        var busy = false
        var now = 1_000_000L
        val alerts = IncomingAlerts(
            sound = object : OnceSound { override fun play(sound: Sound) { heard += sound.name } },
            notice = object : IncomingNotice {
                override fun show(where: IncomingNotice.Where) { shown += where }
                override fun takeBack() { takenBack++ }
            },
            inFront = { front }, openRoom = { open }, busy = { busy }, nowMs = { now },
        )
    }

    private fun message(room: String = "r1", tell: Tell? = Tell(show = true, sound = "default")) = IncomingEvent.Message(room, "k-anna", 5L, tell)

    private fun frame(text: String) = Json.parseToJsonElement(text) as JsonObject

    // ── what the device sends, as it sends it (CIRISServer `src/notification_routes.rs`) ──

    @Test fun aMessageIsReadWithWhatTheDeviceSaysItDoes() {
        val e = IncomingEvent.parse("message", frame("""{"room":"r1","person":"k-anna","at_ms":1767139200000,"type":"message","tell":{"show":true,"sound":"chime","vibrate":true,"through_dnd":false}}"""))
        assertEquals(IncomingEvent.Message("r1", "k-anna", 1767139200000, Tell(show = true, sound = "chime", vibrate = true)), e)
    }

    @Test fun aPersonTheDeviceDoesNotKnowYetIsNull() {
        val e = IncomingEvent.parse("message", frame("""{"room":"r1","person":null,"at_ms":7,"type":"message","tell":{"show":true,"sound":null,"vibrate":false,"through_dnd":false}}"""))
        assertEquals(IncomingEvent.Message("r1", null, 7, Tell(show = true)), e)
    }

    @Test fun aRequestAndAnInvitationCarryHowManyWait() {
        assertEquals(
            IncomingEvent.Request("k-cleo", 3, Tell(show = true)),
            IncomingEvent.parse("request", frame("""{"person":"k-cleo","waiting":3,"type":"request","tell":{"show":true,"sound":null,"vibrate":false,"through_dnd":false}}""")),
        )
        assertEquals(
            IncomingEvent.Invitation("r9", null, 2, Tell(show = false)),
            IncomingEvent.parse("invitation", frame("""{"person":null,"waiting":2,"room":"r9","type":"invitation","tell":{"show":false,"sound":null,"vibrate":false,"through_dnd":false}}""")),
        )
    }

    @Test fun theEventsNameIsEnoughAndSoIsItsTypeAlone() {
        assertEquals(IncomingEvent.Resync, IncomingEvent.parse("resync", frame("""{"type":"resync"}""")))
        assertEquals(IncomingEvent.Resync, IncomingEvent.parse(null, frame("""{"type":"resync"}""")))
    }

    @Test fun whatThisAppDoesNotKnowIsSkipped() {
        assertNull(IncomingEvent.parse("from_a_newer_device", frame("""{"type":"from_a_newer_device"}""")))
        assertNull(IncomingEvent.parse("message", frame("""{"person":"k","type":"message"}""")), "a message that names no chat")
    }

    @Test fun anEventWithoutATellIsOneTheDeviceShowsNothingFor() {
        val e = IncomingEvent.parse("message", frame("""{"room":"r1","person":"k","at_ms":1,"type":"message"}"""))
        assertEquals(IncomingEvent.Message("r1", "k", 1, null), e)
    }

    // ── what the app does ──

    @Test fun aMessageWhileTheAppIsAwaySoundsAndIsShownOnce() {
        val d = Device()
        d.alerts.on(message())
        assertEquals(listOf("default"), d.heard)
        assertEquals(listOf(IncomingNotice.Where.CHATS), d.shown)
    }

    @Test fun inFrontOnAnotherPageItSoundsAndTheSystemIsToldNothing() {
        val d = Device().apply { front = true; open = "another" }
        d.alerts.on(message())
        assertEquals(listOf("default"), d.heard)
        assertTrue(d.shown.isEmpty())
    }

    @Test fun inTheChatThatIsOpenAndInFrontNothingHappens() {
        val d = Device().apply { front = true; open = "r1" }
        d.alerts.on(message())
        assertTrue(d.heard.isEmpty() && d.shown.isEmpty())
        // The same chat open while the app is away is not before anybody's eyes.
        d.front = false
        d.alerts.on(message())
        assertEquals(1, d.heard.size); assertEquals(1, d.shown.size)
    }

    @Test fun whatTheDeviceSaysIsSilentMakesNoSoundAndIsStillShown() {
        val d = Device()
        d.alerts.on(message(tell = Tell(show = true, sound = null)))
        assertTrue(d.heard.isEmpty())
        assertEquals(1, d.shown.size)
    }

    @Test fun vibrationOnlyIsNoSound() {
        val d = Device()
        d.alerts.on(message(tell = Tell(show = true, sound = "none", vibrate = true)))
        assertTrue(d.heard.isEmpty())
    }

    @Test fun whatTheDeviceSaysIsNotShownDoesNothingAtAll() {
        val d = Device()
        d.alerts.on(message(tell = Tell(show = false, sound = "default")))
        d.alerts.on(message(tell = null))
        assertTrue(d.heard.isEmpty() && d.shown.isEmpty())
    }

    @Test fun theSoundTheDeviceNamesIsTheOnePlayedAndAnUnknownNameIsTheFirst() {
        val d = Device()
        d.alerts.on(message(tell = Tell(show = true, sound = "chime")))
        d.now += IncomingAlerts.SOUND_EVERY_MS
        d.alerts.on(message(tell = Tell(show = true, sound = "from_a_newer_app")))
        assertEquals(listOf("chime", "default"), d.heard)
    }

    @Test fun manyAtOnceAreOneSound() {
        val d = Device()
        repeat(5) { d.alerts.on(message(room = "r$it")); d.now += 100 }
        assertEquals(1, d.heard.size)
        d.now += IncomingAlerts.SOUND_EVERY_MS
        d.alerts.on(message())
        assertEquals(2, d.heard.size)
    }

    @Test fun inACallOrWhileSomethingRingsThereIsNoSoundAndTheNoticeStays() {
        val d = Device().apply { busy = true }
        d.alerts.on(message())
        assertTrue(d.heard.isEmpty())
        assertEquals(1, d.shown.size)
    }

    @Test fun aRequestsNoticeIsPeoplesAndHereItIsOnlyTheSound() {
        val d = Device()
        d.alerts.on(IncomingEvent.Request("k-cleo", 1, Tell(show = true, sound = "default")))
        assertEquals(listOf("default"), d.heard)
        assertTrue(d.shown.isEmpty(), "People keeps the one notice for requests (CSD-109)")
        // Silent unless the person set a sound, which is what the device then says.
        val quiet = Device()
        quiet.alerts.on(IncomingEvent.Request("k-cleo", 1, Tell(show = true)))
        assertTrue(quiet.heard.isEmpty())
    }

    @Test fun anInvitationLeadsToPeople() {
        val d = Device()
        d.alerts.on(IncomingEvent.Invitation("r9", "k-anna", 1, Tell(show = true)))
        assertEquals(listOf(IncomingNotice.Where.PEOPLE), d.shown)
    }

    @Test fun theNoticeIsTakenBackWhenThePersonHasTheAppInFrontAgain() {
        val d = Device()
        d.alerts.cameToFront()
        assertEquals(1, d.takenBack, "a wake may have shown one before this run of the app")
        d.alerts.on(message())
        d.alerts.cameToFront()
        assertEquals(2, d.takenBack)
    }
}
