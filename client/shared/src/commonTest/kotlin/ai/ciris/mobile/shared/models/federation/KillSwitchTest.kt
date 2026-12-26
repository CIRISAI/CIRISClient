package ai.ciris.mobile.shared.models.federation

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/** CSD-003 §2.1a: armed and the halt's standing are two facts; not halted is never "disarmed". */
class KillSwitchTest {

    private fun status(raw: String) =
        Json { ignoreUnknownKeys = true }.decodeFromString(AccordHaltStatusResponse.serializer(), raw)

    @Test
    fun standingIsReadFromTheLatchAndItsFuse() {
        assertEquals(HaltStanding.Reading, KillSwitch.read(null, loading = true).standing)
        assertEquals(HaltStanding.Unknown, KillSwitch.read(null, loading = false).standing)
        assertEquals(HaltStanding.Unknown, KillSwitch.read(status("""{"halted":null,"error":"unreadable"}"""), false).standing)
        assertEquals(HaltStanding.NotHalted, KillSwitch.read(status("""{"halted":false}"""), false).standing)
        assertEquals(HaltStanding.Lapsed, KillSwitch.read(status("""{"halted":false,"lapsed":true}"""), false).standing)
        assertEquals(
            HaltStanding.Lone("2026-11-22T00:00:00Z"),
            KillSwitch.read(status("""{"halted":true,"halt":{"fuse_secs":86400,"lapses_at":"2026-11-22T00:00:00Z","confirmed":false}}"""), false).standing,
        )
        assertEquals(HaltStanding.Lone(null), KillSwitch.read(status("""{"halted":true}"""), false).standing)
        assertEquals(
            HaltStanding.Confirmed,
            KillSwitch.read(status("""{"halted":true,"halt":{"confirmed":true,"lapses_at":"2026-11-22T00:00:00Z"}}"""), false).standing,
        )
    }

    @Test
    fun armedIsNeverDerivedFromNotHalted() {
        // No node reports armed yet (0.6: pending), so "not halted" says nothing about reach.
        for (raw in listOf("""{"halted":false}""", """{"halted":true}""", """{"halted":false,"lapsed":true}""")) {
            assertEquals(HaltArmed.UNKNOWN, KillSwitch.read(status(raw), false).armed, raw)
        }
        assertEquals(HaltArmed.UNKNOWN, KillSwitch.read(null, false).armed)
    }

    private val lapsesAt = """"lapses_at":"2026-11-22T00:00:00Z""""

    @Test
    fun confirmedIsABoolOrAnObjectAndNullIsNotConfirmed() {
        // The 0.6 held row: a bool.
        assertEquals(
            HaltStanding.Confirmed,
            KillSwitch.read(status("""{"halted":true,"halt":{"confirmed":true}}"""), false).standing,
        )
        assertEquals(
            HaltStanding.Lone("2026-11-22T00:00:00Z"),
            KillSwitch.read(status("""{"halted":true,"halt":{"confirmed":false,$lapsesAt}}"""), false).standing,
        )
        // The 0.6 disk latch: a bool, with the confirmation beside it (object or null).
        assertEquals(
            HaltStanding.Confirmed,
            KillSwitch.read(
                status("""{"halted":true,"halt":{"confirmed":true,"confirmation":{"invocation_id":"h1","signers":["a","b"],"received_at":"2026-11-21T00:00:00Z"},"lapses_at":null}}"""),
                false,
            ).standing,
        )
        assertEquals(
            HaltStanding.Lone(null),
            KillSwitch.read(status("""{"halted":true,"halt":{"confirmed":false,"confirmation":null,"lapses_at":null}}"""), false).standing,
        )
        // The 0.5.254 disk latch: the confirmation object means confirmed; null means not.
        assertEquals(
            HaltStanding.Confirmed,
            KillSwitch.read(
                status("""{"halted":true,"halt":{"confirmed":{"invocation_id":"h1","signers":["a","b"],"received_at":"2026-11-21T00:00:00Z"},"lapses_at":null}}"""),
                false,
            ).standing,
        )
        assertEquals(
            HaltStanding.Lone("2026-11-22T00:00:00Z"),
            KillSwitch.read(status("""{"halted":true,"halt":{"confirmed":null,$lapsesAt}}"""), false).standing,
        )
        // No member at all is not confirmed either.
        assertEquals(
            HaltStanding.Lone("2026-11-22T00:00:00Z"),
            KillSwitch.read(status("""{"halted":true,"halt":{$lapsesAt}}"""), false).standing,
        )
    }

    /** Server 0.7.9: the member says it, and a null is "could not be read", never "not armed". */
    @Test
    fun armedIsTheDevicesOwnWord() {
        fun read(more: String) = KillSwitch.read(status("""{"halted":false$more}"""), false)
        assertEquals(KillSwitchReading(HaltArmed.ARMED, HaltStanding.NotHalted, holders = 3), read(""","armed":true,"holders":3"""))
        assertEquals(KillSwitchReading(HaltArmed.NOT_ARMED, HaltStanding.NotHalted), read(""","armed":false,"holders":0"""))
        assertEquals(KillSwitchReading(HaltArmed.UNREAD, HaltStanding.NotHalted), read(""","armed":null,"holders":null"""))
        assertEquals(HaltArmed.UNKNOWN, read("").armed, "a server before 0.7.9 sends neither member")
        assertEquals(HaltArmed.ARMED, KillSwitch.read(status("""{"halted":true,"armed":true,"holders":3}"""), false).armed, "halted and armed are two facts")
    }

    @Test
    fun aBodyWithoutHaltedIsUnknownNeverNotHalted() {
        assertEquals(HaltStanding.Unknown, KillSwitch.read(status("""{}"""), false).standing)
    }

    @Test
    fun lapsedNeverWinsOverAHaltedNull() {
        assertEquals(HaltStanding.Unknown, KillSwitch.read(status("""{"halted":null,"lapsed":true}"""), false).standing)
        assertEquals(HaltStanding.Lapsed, KillSwitch.read(status("""{"halted":false,"lapsed":true}"""), false).standing)
    }
}
