package ai.ciris.mobile.shared.notifications

import ai.ciris.mobile.shared.models.notifications.NotificationSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class WakeSoundTest {
    // 2026-12-31 is a Thursday. Times below are UTC; the offset moves them.
    private val noon = 1_798_718_400_000L
    private fun hours(h: Int) = h * 3_600_000L

    private fun at(doc: String, nowMs: Long = noon, offset: Int = 0) =
        WakeSound.of(WakeSound.kept(NotificationSettings(Json.parseToJsonElement(doc).jsonObject)), nowMs, offset)

    @Test fun aWakeSoundsWithThePersonsOwnChoice() {
        assertEquals("default", at("{}"))
        assertEquals("chime", at("""{"messages":{"sound":"chime"}}"""))
        assertNull(WakeSound.of(null, noon, 0), "nothing kept yet: shown without a sound")
    }

    @Test fun itSoundsOnlyWhereThatIsRightWhateverItIs() {
        assertNull(at("""{"on":false}"""))
        assertNull(at("""{"messages":{"mode":"silent"}}"""))
        assertNull(at("""{"calls":{"mode":"silent"}}"""))
        assertEquals("default", at("""{"messages":{"mode":"off","sound":"chime"}}"""), "messages wake nobody, so this is a call")
        assertNull(at("""{"people":{"somebody":{"messages":{"mode":"silent"}}}}"""), "it may be from them")
        assertNull(at("""{"rooms":{"a-room":{"calls":{"mode":"silent"}}}}"""))
        assertEquals("default", at("""{"people":{"somebody":{"messages":{"mode":"off"}}}}"""), "they wake nobody")
    }

    @Test fun nobodyIsNamedInWhatIsKept() {
        val doc = """{"people":{"somebody":{"always":true}},"rooms":{"a-room":{"mute":{"until_ms":null}}},"revision":4}"""
        val kept = WakeSound.kept(NotificationSettings(Json.parseToJsonElement(doc).jsonObject)).toString()
        assertFalse("somebody" in kept || "a-room" in kept, kept)
    }

    @Test fun doNotDisturbByHand() {
        assertNull(at("""{"dnd":{"now":{"until_ms":null}}}"""))
        assertNull(at("""{"dnd":{"now":{"until_ms":${noon + 1}}}}"""))
        assertEquals("default", at("""{"dnd":{"now":{"until_ms":$noon}}}"""))
    }

    @Test fun doNotDisturbAtItsTimes() {
        val nights = """{"dnd":{"schedule":[{"days":[4],"from":"22:00","to":"07:00"}]}}"""
        assertEquals("default", at(nights))
        assertNull(at(nights, noon + hours(10)), "Thursday, 22:00")
        assertNull(at(nights, noon + hours(18)), "it goes on to Friday, 06:00")
        assertEquals("default", at(nights, noon + hours(19)), "and ends at 07:00")
        assertEquals("default", at(nights, noon + hours(34)), "Friday, 22:00: not a day of it")
        assertEquals("default", at(nights, noon - hours(6)), "Thursday, 06:00: Wednesday is no day of it")
        assertNull(at(nights, noon, offset = 600), "22:00 where the person is")
        assertEquals("default", at(nights, noon + hours(10), offset = -60), "21:00 where the person is")
    }
}
