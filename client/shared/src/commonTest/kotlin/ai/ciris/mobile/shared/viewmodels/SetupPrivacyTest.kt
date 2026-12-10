package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.SetupOptionsApi
import ai.ciris.mobile.shared.models.SetupOptions
import ai.ciris.mobile.shared.models.SetupOptionsBody
import ai.ciris.mobile.shared.models.SetupOptionsWrite
import ai.ciris.mobile.shared.models.safety.AgeBand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The PRIVACY step (CSD-148) against a scripted node, and the answer to "local communities" (CSD-102).
 *
 * The body below is what a fresh 0.6 node (CIRISServer e06b8e71, `home` class) served on 2026-12-05.
 *
 * The cases this file proves are named in the markers on each test (CSD-148's generated ids).
 */
class SetupPrivacyTest {

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined) }
    private val made = mutableListOf<SetupViewModel>()
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private val live = """{"announce":{"default":true},"anonymous":{"available":false,"min_relays_per_layer":3,"refusal_token":"onion_tier_unavailable_floor","relays_per_layer":[0,0,0],"text":"The mesh is not large enough for anonymous mode yet"},"relay":{"can_opt_out":true,"carries":{"shaped_only":"rows_and_tier_packets"},"default":{"off":true,"offering":true,"shaped_only":true},"is_fact":false,"phone_wifi_charging_only":false,"reach":{"announced":"all","unannounced":"contacts_only"}},"shaping":{"classes":[{"bytes_per_s":7000,"class":"server","file_1mb_ms":149797,"mean_latency_ms":200,"monthly_cell_bytes_each_way":145152000000,"monthly_cover_bytes_each_way":167546880000,"on_by_default":true},{"bytes_per_s":2800,"class":"home","file_1mb_ms":374492,"mean_latency_ms":500,"monthly_cell_bytes_each_way":58060800000,"monthly_cover_bytes_each_way":67018752000,"on_by_default":false},{"bytes_per_s":1400,"class":"phone_wifi","file_1mb_ms":748983,"mean_latency_ms":1000,"monthly_cell_bytes_each_way":29030400000,"monthly_cover_bytes_each_way":33509376000,"on_by_default":false},{"bytes_per_s":350,"class":"phone_cellular","file_1mb_ms":2995932,"mean_latency_ms":4000,"monthly_cell_bytes_each_way":7257600000,"monthly_cover_bytes_each_way":8377344000,"on_by_default":false}],"default_position":"off","files_max_bytes":{"off":null,"offering":null,"shaped_only":0},"link_count":8,"node_class":"home","positions":["off","offering","shaped_only"]}}"""

    /** A node that answers from a script and records every call. */
    private class Node(
        var options: SetupOptions?,
        var onWrite: (SetupOptionsBody) -> SetupOptionsWrite = { SetupOptionsWrite.Kept("next_start") },
        override var isThisDevice: Boolean = true,
    ) : SetupOptionsApi {
        var reads = 0
        val writes = mutableListOf<SetupOptionsBody>()
        override suspend fun read(): SetupOptions? { reads++; return options }
        override suspend fun write(body: SetupOptionsBody): SetupOptionsWrite { writes += body; return onWrite(body) }
    }

    private fun options(json: String = live) = SetupOptions.fromBody(Json.parseToJsonElement(json))


    // ── the node's answer ───────────────────────────────────────────────

    @Test
    fun theLiveBodyIsReadAsServed() {
        // csd-case: CSD-148 options=ok
        val o = assertNotNull(options())
        val sh = assertNotNull(o.shaping)
        assertEquals("home", sh.nodeClass)
        assertEquals(listOf("off", "offering", "shaped_only"), sh.positions)
        assertEquals("off", sh.defaultPosition)
        assertFalse(sh.defaultSplit)
        assertEquals(0L, sh.filesMaxBytes["shaped_only"])
        assertTrue(sh.filesMaxBytes.containsKey("off") && sh.filesMaxBytes["off"] == null)
        assertEquals(500L, sh.thisDevice?.meanLatencyMs)
        assertEquals(2800L, sh.thisDevice?.bytesPerSecond)
        assertEquals(67_018_752_000L, sh.thisDevice?.monthlyCoverBytes)
        assertTrue(assertNotNull(o.relay).canOptOut)
        assertEquals("contacts_only", o.relay?.reach?.get("unannounced"))
        val a = assertNotNull(o.anonymous)
        assertFalse(a.available)
        assertEquals("onion_tier_unavailable_floor", a.refusalToken)
        assertEquals(listOf(0L, 0L, 0L), a.relaysPerLayer)
        assertEquals(3L, a.minRelaysPerLayer)
    }

    @Test
    fun aMemberItDoesNotKnowIsIgnoredAndAMissingOneIsNeverZero() {
        val o = assertNotNull(options("""{"shaping":{"positions":["off"],"future":{"x":1}},"extra":true}"""))
        assertNull(o.shaping?.thisDevice)
        assertNull(PrivacyFigures.of(o.shaping?.thisDevice).latencySeconds)
        assertNull(o.anonymous)
        assertNull(SetupOptions.fromBody(Json.parseToJsonElement("[1]")))
    }

    @Test
    fun aPhonesTwoNetworksThatAgreeGiveOneDefaultAndThatDifferGiveNone() {
        val same = assertNotNull(options("""{"shaping":{"positions":["off"],"default_position":{"wifi":"off","cellular":"off"}}}"""))
        assertEquals("off", same.shaping?.defaultPosition)
        val split = assertNotNull(options("""{"shaping":{"positions":["off","offering"],"default_position":{"wifi":"offering","cellular":"off"}}}"""))
        assertNull(split.shaping?.defaultPosition)
        assertTrue(split.shaping!!.defaultSplit)
    }

    @Test
    fun figuresAreTheNodesNumbersInPlainUnits() {
        assertEquals("0.5", PrivacyFigures.number(0.5))
        assertEquals("4", PrivacyFigures.number(4.0))
        assertEquals("67" to true, PrivacyFigures.data(67_018_752_000L))
        assertEquals("16.4" to false, PrivacyFigures.data(16_384L * 1000))
    }

    // ── the step ────────────────────────────────────────────────────────

    // ── local communities: kept on this device, sent nowhere ───────────

    @Test
    fun theStoredAnswerDecodesAndAnythingElseIsUnanswered() {
        assertEquals(LocalCommunityIntent.YES, LocalCommunityIntentStore.decode("yes"))
        assertEquals(LocalCommunityIntent.NO, LocalCommunityIntentStore.decode("no"))
        assertEquals(LocalCommunityIntent.UNANSWERED, LocalCommunityIntentStore.decode(null))
        assertEquals(LocalCommunityIntent.UNANSWERED, LocalCommunityIntentStore.decode("maybe"))
        runBlocking {
            val store = LocalCommunityIntentStore(read = { "yes" })
            store.load()
            assertEquals(LocalCommunityIntent.YES, store.intent.value)
        }
    }

    @Test
    fun theTraceLocationEntryIsOfferedOnlyWhereTheNodeSaysTheGrantExists() {
        val comingSoon = Json { ignoreUnknownKeys = true }.decodeFromString(
            ai.ciris.mobile.shared.models.LocationDisclosure.serializer(),
            """{"available":false,"status":"coming_soon","reason_id":"location.not_in_0_6","title":{"id":"a","text":"t"},"purpose":{"id":"b","text":"p"}}""",
        )
        assertFalse(comingSoon.offered)
        val old = Json { ignoreUnknownKeys = true }.decodeFromString(
            ai.ciris.mobile.shared.models.LocationDisclosure.serializer(),
            """{"title":{"id":"a","text":"t"},"purpose":{"id":"b","text":"p"},"permits":{"id":"c","text":"x"},"kind":"k","carrier":"c","cell_format":"f","max_resolution":5}""",
        )
        assertFalse(old.offered, "an entry with no status is the 0.5 shape: the client cannot tell, so it draws nothing")
    }
}
