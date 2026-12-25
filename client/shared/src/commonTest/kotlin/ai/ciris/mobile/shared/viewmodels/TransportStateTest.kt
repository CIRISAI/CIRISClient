package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.models.federation.FederationIdentity
import ai.ciris.mobile.shared.models.federation.peersCanonicalReading
import ai.ciris.mobile.shared.models.federation.peersTotalReading
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.factsState
import ai.ciris.mobile.shared.ui.screens.savedState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The pure halves of Transport (CSD-031): what an answer is, what the form holds, what an Apply writes and came to. */
class TransportStateTest {

    private fun decode(body: String) = Json { ignoreUnknownKeys = true }.decodeFromString(FederationIdentity.serializer(), body)

    /** CIRISServer sends the counts to the device's operator only, and a key it cannot read as null: both are answers. */
    @Test
    fun an_answer_without_counts_or_without_a_key_is_still_an_answer() {
        val withheld = decode("""{"signer_key_id":"k","crate_version":"0.7.8","server_version":"0.7.8","capabilities":["blob"]}""")
        assertNull(withheld.peerCountTotal)
        assertNull(withheld.peersTotalReading())
        assertEquals("populated", factsState(PageRead.Ok(withheld)))
        val keyless = decode("""{"signer_key_id":null,"crate_version":"0.7.8","capabilities":[]}""")
        assertNull(keyless.signerKeyId)
        assertEquals("populated", factsState(PageRead.Ok(keyless)))
    }

    /** A zero is `empty` only when the device counted; a mesh that is not running has counted nobody. */
    @Test
    fun only_a_measured_zero_is_nobody_reachable() {
        fun counts(total: Int, canonical: Int, standing: String?) = FederationIdentity("k", "0.7.8", total, canonical, emptyList(), standing)
        assertEquals("empty", factsState(PageRead.Ok(counts(0, 0, "measured"))))
        assertEquals("empty", factsState(PageRead.Ok(counts(0, 0, null))), "an older device does not say, and counted")
        assertEquals("populated", factsState(PageRead.Ok(counts(0, 0, "mesh_not_running"))))
        assertEquals("populated", factsState(PageRead.Ok(counts(3, 0, "store_unavailable"))))
        assertEquals("populated", factsState(PageRead.Ok(counts(3, 1, "measured"))))

        assertNull(counts(0, 0, "mesh_not_running").peersTotalReading())
        assertNull(counts(0, 0, "mesh_not_running").peersCanonicalReading())
        assertEquals("3", counts(3, 0, "store_unavailable").peersTotalReading(), "the peers were counted; which are canonical was not read")
        assertNull(counts(3, 0, "store_unavailable").peersCanonicalReading())
        assertEquals("0", counts(0, 0, "measured").peersTotalReading(), "a counted zero is a reading")
    }

    @Test
    fun each_read_is_in_one_state_and_says_which() {
        assertEquals("idle", factsState(PageRead.Idle))
        assertEquals("loading", factsState(PageRead.Loading))
        assertEquals("error", factsState(PageRead.Failed(ReadFailure.Failed("HTTP 500"))))
        assertEquals("idle", savedState(PageRead.Idle))
        assertEquals("loading", savedState(PageRead.Loading))
        assertEquals("error", savedState(PageRead.Failed(ReadFailure.Failed("HTTP 503"))))
        assertEquals("refused", savedState(PageRead.Failed(ReadFailure.Refused("config.not_owner"))))
        assertEquals("populated", savedState(PageRead.Ok(Unit)))
    }

    private fun saved(key: String, value: JsonPrimitive) = ConfigItemData(key, value.content, null, "owner", null, value)

    @Test
    fun a_value_nobody_saved_is_an_empty_field_and_no_number_of_ours() {
        val none = TransportScreenState().withSavedRadio(emptyList())
        assertTrue(none.mayApply)
        assertFalse(none.radioEnabled)
        assertEquals(listOf("", "", "", "", "", ""),
            listOf(none.serialPort, none.frequencyHz, none.bandwidthHz, none.spreadingFactor, none.codingRate, none.txPowerDbm))
        val some = TransportScreenState(frequencyHz = "7", serialPort = "typed").withSavedRadio(listOf(
            saved(TransportViewModel.KEY_ENABLED, JsonPrimitive(true)), saved(TransportViewModel.KEY_FREQUENCY_HZ, JsonPrimitive(915000000)),
            saved(TransportViewModel.KEY_TX_POWER_DBM, JsonNull),
        ))
        assertTrue(some.radioEnabled)
        assertEquals("915000000", some.frequencyHz)
        assertEquals("", some.serialPort, "the form is what this device has, not what was typed before")
        assertEquals("", some.txPowerDbm, "a null is no value")
    }

    @Test
    fun the_switch_is_written_last_and_an_empty_number_not_at_all() {
        val form = TransportScreenState(radioEnabled = true, serialPort = " COM3 ", frequencyHz = "915000000", spreadingFactor = "8")
        assertTrue(form.hasEmptyNumber)
        assertEquals(
            listOf(
                TransportViewModel.KEY_SERIAL_PORT to JsonPrimitive("COM3"),
                TransportViewModel.KEY_FREQUENCY_HZ to JsonPrimitive(915000000L),
                TransportViewModel.KEY_SPREADING_FACTOR to JsonPrimitive(8L),
                TransportViewModel.KEY_ENABLED to JsonPrimitive(true),
            ),
            radioConfigValues(form),
        )
    }

    /** A 4xx is a no and says why; a 5xx or silence leaves it open what was saved. */
    @Test
    fun what_an_apply_that_did_not_go_through_came_to() {
        fun ended(status: Int, body: String) = radioApplyEnded(AnsweredError.of("API error: HTTP $status", status, body, carriedSession = true))
        assertEquals(RadioApply.Refused("config.delegation_denied"), ended(403, """{"error":"delegation_denied","denied_by":"grant","detail":"english"}"""))
        assertEquals(RadioApply.Refused("auth.not_the_owner"), ended(403, "{}"))
        assertEquals(RadioApply.Refused("config.write_failed"), ended(400, """{"detail":"english"}"""), "a no nobody has words for")
        assertEquals(RadioApply.Unknown, ended(500, """{"error":"x","reason_id":"config.write_failed"}"""))
        assertEquals(RadioApply.Unknown, ended(503, ""))
        assertEquals(RadioApply.Unknown, radioApplyEnded(IllegalStateException("connect timed out")))
    }
}
