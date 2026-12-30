package ai.ciris.mobile.shared.models.notifications

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NotificationSettingsTest {
    private fun doc(s: String) = NotificationSettings(Json.parseToJsonElement(s).jsonObject)

    /** CIRISServer FSD/NOTIFICATIONS.md section 2, as written there. */
    private val whole = doc(
        """
        {
          "v": 1, "revision": 7, "on": true,
          "messages": { "mode": "sound", "sound": "default", "vibrate": true },
          "calls":    { "mode": "sound", "sound": "bell", "vibrate": true },
          "requests": { "mode": "silent" },
          "people": { "ada": { "messages": {}, "calls": {"sound": "pulse"}, "mute": { "until_ms": null }, "always": false } },
          "rooms":  { "r1":  { "messages": {"mode": "off"}, "calls": {}, "mute": { "until_ms": 1798700000000 } } },
          "dnd": {
            "now": { "until_ms": null },
            "schedule": [ { "days": [1,2,3,4,5,6,7], "from": "22:00", "to": "07:00" } ],
            "utc_offset_min": -360,
            "repeat_calls": true
          },
          "push": { "on": false }
        }
        """,
    )

    @Test fun theDocumentIsReadAsTheDeviceWritesIt() {
        assertEquals(7, whole.revision); assertTrue(whole.on)
        assertEquals(Told(NotifyMode.SOUND, "default", true), whole.messages)
        assertEquals("bell", whole.calls.sound)
        assertEquals(NotifyMode.SILENT, whole.requests)
        assertEquals(Quiet(null), whole.quietNow)
        assertEquals(listOf(QuietSpan(listOf(1, 2, 3, 4, 5, 6, 7), "22:00", "07:00")), whole.quietSpans)
        assertEquals(-360, whole.utcOffsetMin); assertTrue(whole.repeatCalls); assertFalse(whole.push)
        val ada = whole.people.getValue("ada")
        assertTrue(ada.messages.isLeftOut); assertEquals("pulse", ada.calls.sound); assertEquals(Quiet(null), ada.mute); assertFalse(ada.always)
        val room = whole.rooms.getValue("r1")
        assertEquals(NotifyMode.OFF, room.messages.mode); assertEquals(Quiet(1798700000000), room.mute)
    }

    @Test fun whatIsLeftOutTakesWhatTheDeviceTakes() {
        val bare = doc("""{"v": 1, "revision": 0}""")
        assertTrue(bare.on, "a document without the member counts as on")
        assertTrue(bare.messages.isLeftOut && bare.calls.isLeftOut)
        assertEquals(NotifyMode.SILENT, bare.requests, "requests are silent unless set")
        assertNull(bare.quietNow); assertEquals(emptyList(), bare.quietSpans); assertNull(bare.utcOffsetMin)
        assertTrue(bare.repeatCalls); assertFalse(bare.push)
        assertEquals(emptyMap(), bare.people); assertEquals(emptyMap(), bare.rooms)
    }

    @Test fun aChangeReplacesItsOwnMemberAndPassesTheRestBackUntouched() {
        val newer = doc("""{"v": 2, "revision": 3, "from_a_newer_app": {"x": [1, 2]}, "dnd": {"repeat_calls": false, "later": 1}, "calls": {"mode": "sound"}}""")
        val changed = newer.withCalls(Told(NotifyMode.SILENT)).withQuietNow(Quiet(1_000)).withOn(false)
        assertEquals(Json.parseToJsonElement("""{"x": [1, 2]}"""), changed.doc["from_a_newer_app"], "what this app does not know is not dropped")
        assertEquals(Json.parseToJsonElement("""{"repeat_calls": false, "later": 1, "now": {"until_ms": 1000}}"""), changed.doc["dnd"])
        assertEquals(3, changed.revision, "the revision that was read goes back with it")
        assertEquals(NotifyMode.SILENT, changed.calls.mode); assertFalse(changed.on)
        assertEquals(newer.doc["v"], changed.doc["v"])
    }

    @Test fun doNotDisturbByHandIsThereUntilATimeOrUntilTurnedOffOrNotAtAll() {
        assertEquals(Json.parseToJsonElement("""{"until_ms": null}"""), whole.withQuietNow(Quiet(null)).doc["dnd"]!!.jsonObject["now"])
        assertEquals(Quiet(5), whole.withQuietNow(Quiet(5)).quietNow)
        val off = whole.withQuietNow(null)
        assertNull(off.quietNow); assertFalse("now" in off.doc["dnd"]!!.jsonObject, "not there is off")
        assertEquals(whole.quietSpans, off.quietSpans, "the times are not touched by it")
    }

    @Test fun theTimesGoWithThisDevicesZone() {
        val set = doc("""{"revision": 1}""").withQuietSpans(listOf(QuietSpan(listOf(6, 7), "23:30", "08:00")), utcOffsetMin = 120)
        assertEquals(Json.parseToJsonElement("""{"schedule": [{"days": [6, 7], "from": "23:30", "to": "08:00"}], "utc_offset_min": 120}"""), set.doc["dnd"])
        assertEquals(60, set.withUtcOffset(60).utcOffsetMin)
    }

    @Test fun aPersonsOwnSettingsAreTakenOutAgainByLikeEverythingElse() {
        val bare = doc("""{"revision": 1}""")
        val set = bare.withPerson("ada", Own(calls = Told(sound = "bell"), mute = Quiet(null), always = true))
        assertEquals(Json.parseToJsonElement("""{"ada": {"calls": {"sound": "bell"}, "mute": {"until_ms": null}, "always": true}}"""), set.doc["people"])
        val back = set.withPerson("ada", Own())
        assertFalse("people" in back.doc, "nobody has a setting of their own: ${back.doc}")
        assertEquals(bare, back)
    }

    @Test fun aChatHasNoAlways() {
        val set = doc("""{"revision": 1}""").withRoom("r", Own(messages = Told(NotifyMode.OFF), always = true))
        assertEquals(Json.parseToJsonElement("""{"r": {"messages": {"mode": "off"}}}"""), set.doc["rooms"], "the device refuses a member it does not know")
    }

    @Test fun theAnswerCarriesWhetherDoNotDisturbIsOnNow() {
        val a = NotificationSettingsAnswer.parse(Json.parseToJsonElement("""{"settings": {"revision": 2}, "dnd_on": true}""") as JsonObject)
        assertEquals(2, a?.settings?.revision); assertEquals(true, a?.quietNow)
        assertNull(NotificationSettingsAnswer.parse(Json.parseToJsonElement("""{"error": "no"}""") as JsonObject))
    }
}
