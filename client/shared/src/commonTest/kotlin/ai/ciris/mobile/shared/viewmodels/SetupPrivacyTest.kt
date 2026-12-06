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

    private fun vm(node: Node, adult: Boolean = true, store: LocalCommunityIntentStore? = null): SetupViewModel =
        SetupViewModel(
            ai.ciris.mobile.shared.viewmodels.FakeCIRISApiClientForBilling(),
            hasAgent = false,
            setupOptionsOverride = node,
            localCommunityIntentStore = store,
        ).also {
            made += it
            it.chooseIdentityPath(IdentityPath.NEW)
            it.setAgeRange(if (adult) AgeBand.ADULT else AgeBand.MINOR)
        }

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

    @Test
    fun openingReadsOnceAndPreselectsTheNodesDefault() {
        // csd-case: CSD-148 options=ok
        // csd-case: CSD-148 wizard=ok
        val node = Node(options())
        val vm = vm(node)
        vm.loadPrivacyOptions()
        val p = vm.state.value.privacy
        assertEquals(PrivacyRead.OK, p.read)
        assertEquals("off", p.shapingPosition, "the preselected position is the node's default_position")
        assertNull(p.shapingPick)
        assertFalse(p.anonymousPick, "anonymous is never preselected")
        assertEquals(1, node.reads)
        assertTrue(p.canProceed())
    }

    @Test
    fun aReadThatGotNoAnswerIsAFailedReadAndNextStillGoesOn() {
        // csd-case: CSD-148 options=failed
        val node = Node(null)
        val vm = vm(node)
        vm.loadPrivacyOptions()
        assertEquals(PrivacyRead.FAILED, vm.state.value.privacy.read)
        assertTrue(vm.state.value.privacy.canProceed(), "an unanswered read never blocks Next (CC 4.5.13)")
        var went = false
        vm.keepPrivacyThen { went = true }
        assertTrue(went)
        assertTrue(node.writes.isEmpty(), "nothing is sent when nothing was read")
    }

    @Test
    fun selectingWritesNothingAndNextWritesOnceWithAllFourMembers() {
        // csd-case: CSD-148 options_result=kept
        // csd-case: CSD-148 keep_relay=done
        val node = Node(options())
        val vm = vm(node)
        vm.loadPrivacyOptions()
        vm.setPrivacyShaping("offering")
        vm.setPrivacyRelayOff(true)
        assertTrue(node.writes.isEmpty(), "selecting writes nothing")
        var went = 0
        vm.keepPrivacyThen { went++ }
        assertEquals(1, went)
        assertEquals(1, node.writes.size, "Next writes once")
        // announce is the JOIN answer (ON by ruling); relay off was drawn and picked; anonymous was never chosen.
        assertEquals(SetupOptionsBody(announce = true, shaping = "offering", relay = false, anonymous = false), node.writes.single())
        assertEquals(PrivacyResult.KEPT, vm.state.value.privacy.result)
        assertTrue(vm.state.value.privacy.sent)
    }

    @Test
    fun theSecondNextAfterKeptDoesNotWriteAgain() {
        val node = Node(options())
        val vm = vm(node)
        vm.loadPrivacyOptions()
        vm.keepPrivacyThen {}
        vm.keepPrivacyThen {}
        assertEquals(1, node.writes.size)
    }

    @Test
    fun theThirdPositionIsSelectableAndIsSentAsPicked() {
        val node = Node(options())
        val vm = vm(node)
        vm.loadPrivacyOptions()
        vm.setPrivacyShaping("shaped_only")
        assertEquals("shaped_only", vm.state.value.privacy.shapingPick, "the node accepts all three positions")
        vm.keepPrivacyThen {}
        assertEquals("shaped_only", node.writes.single().shaping)
    }

    @Test
    fun aRefusalKeepsTheStepAndIsDrawnByReasonThenAChangeClearsIt() {
        // csd-case: CSD-148 options_result=refused:setup_anonymous_requires_unannounced
        // csd-case: CSD-148 keep_relay=refused
        // csd-case: CSD-148 options_result=refused
        val node = Node(options())
        node.onWrite = { SetupOptionsWrite.Refused(409, "setup_anonymous_requires_unannounced", "anonymous", "Anonymous mode needs an unannounced node", emptyList()) }
        val vm = vm(node)
        vm.loadPrivacyOptions()
        var went = false
        vm.keepPrivacyThen { went = true }
        assertFalse(went, "a refusal keeps the person on the step")
        val p = vm.state.value.privacy
        assertEquals(PrivacyResult.REFUSED, p.result)
        assertEquals("setup_anonymous_requires_unannounced", p.refusal?.reasonId)
        assertEquals("anonymous", p.refusal?.field)
        assertFalse(p.sent)
        vm.setPrivacyShaping("offering")
        assertNull(vm.state.value.privacy.refusal, "a changed choice clears the refusal")
        assertEquals(PrivacyResult.NONE, vm.state.value.privacy.result)
    }

    @Test
    fun everyReasonIdTheNodeCanGiveIsKeptWithItsField() {
        // csd-case: CSD-148 options_result=refused:onion_tier_unavailable_floor
        // csd-case: CSD-148 options_result=refused:onion_tier_unavailable_liveness
        // csd-case: CSD-148 options_result=refused:setup_seat_must_relay
        // csd-case: CSD-148 options_result=refused:setup_options_bad_request
        // csd-case: CSD-148 options_result=refused:setup_options_store_unavailable
        for ((status, id, field) in listOf(
            Triple(409, "onion_tier_unavailable_floor", "anonymous"),
            Triple(409, "onion_tier_unavailable_liveness", "anonymous"),
            Triple(409, "setup_seat_must_relay", "relay"),
            Triple(400, "setup_options_bad_request", "body"),
            Triple(503, "setup_options_store_unavailable", "body"),
        )) {
            val node = Node(options())
            node.onWrite = { SetupOptionsWrite.Refused(status, id, field, null, listOf(0L, 0L, 0L)) }
            val vm = vm(node)
            vm.loadPrivacyOptions()
            vm.keepPrivacyThen {}
            assertEquals(id, vm.state.value.privacy.refusal?.reasonId)
            assertEquals(field, vm.state.value.privacy.refusal?.field)
            assertEquals(listOf(0L, 0L, 0L), vm.state.value.privacy.refusal?.relaysPerLayer)
        }
    }

    @Test
    fun noAnswerIsNotKnownNeverARefusalAndASecondNextGoesOnUnsent() {
        // csd-case: CSD-148 options_result=failed
        // csd-case: CSD-148 keep_relay=failed
        val node = Node(options())
        node.onWrite = { SetupOptionsWrite.NoAnswer }
        val vm = vm(node)
        vm.loadPrivacyOptions()
        var went = 0
        vm.keepPrivacyThen { went++ }
        assertEquals(0, went)
        assertEquals(PrivacyResult.FAILED, vm.state.value.privacy.result)
        assertNull(vm.state.value.privacy.refusal, "no answer is never drawn as a refusal")
        vm.keepPrivacyThen { went++ }
        assertEquals(1, went, "the second press goes on")
        assertEquals(1, node.writes.size, "and does not send again: the chain sends once after the claim")
        assertFalse(vm.state.value.privacy.sent)
        assertNotNull(vm.state.value.privacy.held)
    }

    @Test
    fun aRemoteClientBeforeTheClaimWritesNothingAndHoldsTheAnswers() {
        val node = Node(options(), isThisDevice = false)
        val vm = vm(node)
        vm.loadPrivacyOptions()
        var went = false
        vm.keepPrivacyThen { went = true }
        assertTrue(went)
        assertTrue(node.writes.isEmpty(), "the node takes this write from its own device before the claim")
        assertEquals("off", vm.state.value.privacy.held?.shaping)
        assertFalse(vm.state.value.privacy.sent)
    }

    @Test
    fun tappingAnonymousBelowTheFloorSelectsNothingAndSendsNothing() {
        // csd-case: CSD-148 refusal=ok
        val node = Node(options())
        val vm = vm(node)
        vm.loadPrivacyOptions()
        vm.tapAnonymous()
        val p = vm.state.value.privacy
        assertTrue(p.anonymousAsked)
        assertFalse(p.anonymousPick)
        assertTrue(node.writes.isEmpty())
        vm.keepPrivacyThen {}
        assertFalse(node.writes.single().anonymous, "the choice stays unmade and nothing falls back")
    }

    @Test
    fun anAvailableTierTakesThePickAndHidesHelping() {
        // csd-case: CSD-148 keep_anon=done
        val node = Node(options(live.replace("\"available\":false", "\"available\":true")))
        val vm = vm(node)
        vm.loadPrivacyOptions()
        assertTrue(vm.state.value.privacy.relayDrawn(true))
        vm.tapAnonymous()
        val p = vm.state.value.privacy
        assertTrue(p.anonymousPick)
        assertFalse(p.relayDrawn(true), "helping is absent under anonymous")
        vm.keepPrivacyThen {}
        assertEquals(SetupOptionsBody(announce = true, shaping = "off", relay = true, anonymous = true), node.writes.single())
    }

    /** The four writes by what was drawn, each answered done, refused and with no answer. */
    @Test
    fun eachWriteByWhatWasDrawnIsKeptRefusedOrUnanswered() {
        // csd-case: CSD-148 keep_all=done
        // csd-case: CSD-148 keep_all=refused
        // csd-case: CSD-148 keep_all=failed
        // csd-case: CSD-148 keep_anon=refused
        // csd-case: CSD-148 keep_anon=failed
        // csd-case: CSD-148 keep_plain=refused
        // csd-case: CSD-148 keep_plain=failed
        val available = live.replace("\"available\":false", "\"available\":true")
        // (what the person did, adult) for keep_all (both controls drawn), keep_anon (anonymous picked), keep_plain (a minor)
        val shapes = listOf<Triple<String, Boolean, (SetupViewModel) -> Unit>>(
            Triple("keep_all", true) { },
            Triple("keep_anon", true) { it.tapAnonymous() },
            Triple("keep_plain", false) { },
        )
        for ((name, adult, act) in shapes) {
            for (answer in listOf<SetupOptionsWrite>(
                SetupOptionsWrite.Kept("next_start"),
                SetupOptionsWrite.Refused(409, "setup_seat_must_relay", "relay", null, emptyList()),
                SetupOptionsWrite.NoAnswer,
            )) {
                val node = Node(options(available))
                node.onWrite = { answer }
                val vm = vm(node, adult = adult)
                vm.loadPrivacyOptions()
                act(vm)
                var went = false
                vm.keepPrivacyThen { went = true }
                assertEquals(1, node.writes.size, "$name writes once")
                val expected = when (answer) {
                    is SetupOptionsWrite.Kept -> PrivacyResult.KEPT
                    is SetupOptionsWrite.Refused -> PrivacyResult.REFUSED
                    SetupOptionsWrite.NoAnswer -> PrivacyResult.FAILED
                }
                assertEquals(expected, vm.state.value.privacy.result, name)
                assertEquals(answer is SetupOptionsWrite.Kept, went, "$name goes on only when kept")
            }
        }
    }

    @Test
    fun aMinorOrAnUndeclaredAgeSeesNoAnonymousLineAndNoHelping() {
        // csd-case: CSD-148 keep_plain=done
        val node = Node(options(live.replace("\"available\":false", "\"available\":true")))
        val vm = vm(node, adult = false)
        vm.loadPrivacyOptions()
        val p = vm.state.value.privacy
        assertFalse(p.relayDrawn(false))
        assertFalse(p.anonymousDrawn(false))
        vm.keepPrivacyThen {}
        // the members whose controls were not drawn are the node's defaults, and announce is false for a minor
        assertEquals(SetupOptionsBody(announce = false, shaping = "off", relay = true, anonymous = false), node.writes.single())
    }

    @Test
    fun aDefaultThatNamesNoSingleNextGoesOnAndSendsNothing() {
        val node = Node(options("""{"shaping":{"positions":["off","offering"],"default_position":{"wifi":"offering","cellular":"off"}}}"""))
        val vm = vm(node)
        vm.loadPrivacyOptions()
        assertTrue(vm.state.value.privacy.canProceed(), "nothing is preselected and Next is not held")
        var went = false
        vm.keepPrivacyThen { went = true }
        assertTrue(went)
        assertTrue(node.writes.isEmpty(), "no write: the node's defaults stand")
        vm.setPrivacyShaping("off")
        assertTrue(vm.state.value.privacy.canProceed())
    }

    @Test
    fun aServeSeatShowsHelpingAsAFactNotAControl() {
        val seat = options(live.replace("\"can_opt_out\":true", "\"can_opt_out\":false").replace("\"is_fact\":false", "\"is_fact\":true"))
        val node = Node(seat)
        val vm = vm(node)
        vm.loadPrivacyOptions()
        val p = vm.state.value.privacy
        assertFalse(p.relayDrawn(true))
        assertTrue(p.relayFact(true))
    }

    // ── local communities: kept on this device, sent nowhere ───────────

    @Test
    fun theLocalCommunityAnswerStartsUnansweredAndNextDoesNotWaitForIt() {
        val vm = vm(Node(options()))
        assertEquals(LocalCommunityIntent.UNANSWERED, vm.state.value.localCommunityIntent)
        // JOIN waits only for the disclosure; the intent is not part of canProceed.
        val join = vm.state.value.copy(currentStep = SetupStep.JOIN_FEDERATION, consentDisclosureShown = true)
        assertTrue(join.canProceedFromCurrentStep())
    }

    @Test
    fun aYesIsWrittenToTheDeviceOnlyAndMakesNoRequest() {
        val node = Node(options())
        var saved: String? = null
        val store = LocalCommunityIntentStore(write = { saved = it })
        val vm = vm(node, store = store)
        vm.setLocalCommunityIntent(LocalCommunityIntent.YES)
        assertEquals(LocalCommunityIntent.YES, vm.state.value.localCommunityIntent)
        assertEquals("yes", saved)
        assertEquals(0, node.reads)
        assertTrue(node.writes.isEmpty(), "nothing is sent to any node")
        vm.setLocalCommunityIntent(LocalCommunityIntent.NO)
        assertEquals("no", saved)
    }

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
