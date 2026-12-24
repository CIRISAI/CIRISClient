package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.OwnedNodeDto
import ai.ciris.mobile.shared.models.federation.OwnedNodesDto
import ai.ciris.mobile.shared.models.safety.AgeAssurance
import ai.ciris.mobile.shared.models.safety.AgeBand
import ai.ciris.mobile.shared.models.safety.AssuranceLevel
import ai.ciris.mobile.shared.models.safety.ExistenceVerdict
import ai.ciris.mobile.shared.models.safety.ModerationDuty
import ai.ciris.mobile.shared.models.safety.ModerationResponse
import ai.ciris.mobile.shared.models.safety.NamedModeratorResponse
import ai.ciris.mobile.shared.models.safety.SafetyStatusResponse
import ai.ciris.mobile.shared.models.safety.WatchlistClass
import ai.ciris.mobile.shared.models.safety.WatchlistEnable
import ai.ciris.mobile.shared.models.safety.WatchlistListResponse
import ai.ciris.mobile.shared.models.safety.WatchlistMode
import ai.ciris.mobile.shared.models.safety.WatchlistResponse
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.messageKey
import ai.ciris.mobile.shared.ui.screens.minorStands
import ai.ciris.mobile.shared.ui.screens.needsOwnerLine
import ai.ciris.mobile.shared.ui.screens.standingBand
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val OWNER = "eric-moore-v1"
private const val NODE_KEY = "ciris-client-node"
private const val GROUP = "wa-grp-4f19c2"

/** A local node that answers what it is told to and records whose posture was asked for. */
private class FakeSafety(
    var owner: String? = OWNER,
    var ownedNodesFails: Boolean = false,
    var selfKeyFails: Boolean = false,
    var status: (String) -> SafetyStatusResponse = { SafetyStatusResponse(it, null, null) },
    var enables: suspend () -> WatchlistListResponse = { WatchlistListResponse(GROUP) },
    var write: suspend () -> WatchlistResponse = { WatchlistResponse("att-1", true, "watchlist:x") },
    var ageWrite: () -> Unit = {},
    var file: () -> ModerationResponse = { ModerationResponse("att-m", ModerationDuty.entries.first()) },
    var flag: () -> String = { "flag-1" },
    var named: suspend (String) -> NamedModeratorResponse = {
        NamedModeratorResponse(it, ExistenceVerdict("operate", moderatorPresent = true))
    },
) : SafetyApi {
    val statusAskedFor = mutableListOf<String>()
    val bandsRecorded = mutableListOf<AgeBand>()
    /** Every report, flag and watchlist change that left the app. */
    val sent = mutableListOf<String>()

    var owned: suspend () -> Unit = {}
    override suspend fun ownedNodes(): OwnedNodesDto {
        owned()
        if (ownedNodesFails) throw RuntimeException("owned-nodes: 503")
        return OwnedNodesDto(owner = owner, nodes = listOf(OwnedNodeDto(NODE_KEY, isSelf = true)))
    }
    override suspend fun selfKeyId(): String {
        if (selfKeyFails) throw RuntimeException("self-key-record: 503")
        return NODE_KEY
    }
    override suspend fun safetyStatus(keyId: String): SafetyStatusResponse {
        statusAskedFor += keyId
        return status(keyId)
    }
    override suspend fun watchlist(groupKeyId: String): WatchlistListResponse = enables()
    override suspend fun setWatchlist(
        signerKeyId: String,
        groupKeyId: String,
        watchlistId: String,
        watchlistClass: WatchlistClass,
        enabled: Boolean,
        mode: WatchlistMode,
        routeToModerator: String?,
    ): WatchlistResponse { sent += "watchlist $enabled"; return write() }
    override suspend fun fileModeration(
        signerKeyId: String,
        communityKeyId: String,
        duty: ModerationDuty,
        allegationType: String,
        targetKeyIds: List<String>,
        note: String?,
    ): ModerationResponse { sent += "report"; return file() }
    override suspend fun flagSubject(
        signerKeyId: String,
        communityKeyId: String,
        subjectKeyId: String,
        contentClass: String,
        action: String,
    ): String { sent += "flag"; return flag() }
    var namedAsked = 0
    override suspend fun namedModerator(communityKeyId: String): NamedModeratorResponse { namedAsked += 1; return named(communityKeyId) }
    override suspend fun setAgeSelf(band: AgeBand): String {
        bandsRecorded += band
        ageWrite()
        return """{"attestation_id":"att-age-1"}"""
    }
}

/**
 * The Safety card (CSD-066): whose posture it shows, and the four states of a
 * group's watchlist. Driven through [SafetyApi] by a fake; no network.
 */
class SafetyCardTest {
    private val dispatcher = UnconfinedTestDispatcher()
    /** Every view model a test makes: stopped AND joined before Main is reset (see [stopViewModels]). */
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private fun vm(fake: FakeSafety) = SafetyViewModel(CIRISApiClient(baseUrl = "http://127.0.0.1:9"), api = fake).also { made += it }

    // ── The posture is the PERSON's, not the node's ────────────────────────

    @Test
    fun thePostureIsTheOwnersNotTheNodes() {
        val fake = FakeSafety(status = { key ->
            // The node has a band on record for the OWNER and none for its own key.
            if (key == OWNER) SafetyStatusResponse(key, AgeAssurance(AgeBand.ADULT, AssuranceLevel.SELF_DECLARED))
            else SafetyStatusResponse(key, null)
        })
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        val s = vm.state.value
        assertEquals(listOf(OWNER), fake.statusAskedFor, "the posture read names the owner's fed-ID, not the node's signer")
        assertEquals(OWNER, s.subjectKeyId)
        assertTrue(s.subjectIsOwner)
        assertEquals(AgeBand.ADULT, s.ageAssurance?.band, "the band the person declared, not the node's unknown")
        // The node key stays the signer for moderation and watchlist actions.
        assertEquals(NODE_KEY, s.selfKeyId)
    }

    @Test
    fun anUnclaimedNodeFallsBackToItsOwnKeyAndSaysSo() {
        val fake = FakeSafety(owner = null)
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        assertEquals(NODE_KEY, vm.state.value.subjectKeyId)
        assertEquals(false, vm.state.value.subjectIsOwner)
    }

    @Test
    fun aFailedOwnerLookupIsNotAnUnclaimedNode() {
        // Codex, PR #126: owned-nodes failing is "we could not ask", never
        // "no owner" — asking about the node key drew the wrong posture and
        // hid the owner's restate controls.
        val fake = FakeSafety(ownedNodesFails = true)
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        val s = vm.state.value
        assertTrue(fake.statusAskedFor.isEmpty(), "no posture is read when whose posture it is could not be resolved")
        assertNull(s.subjectKeyId)
        assertIs<ReadFailure.Failed>(s.subjectFailure)
        assertEquals(NODE_KEY, s.selfKeyId, "the node key stays the signer")
    }

    @Test
    fun aFailedPostureReadIsNotNoBandOnRecord() {
        val fake = FakeSafety(status = { throw RuntimeException("status: 503") })
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        val s = vm.state.value
        assertNull(s.ageAssurance)
        assertIs<ReadFailure.Failed>(s.statusFailure, "a read that failed is a failure, never the protective default drawn as a fact")
    }

    // ── The watchlist has four states, and none of them is blank ───────────

    @Test
    fun aGroupNeverAskedAboutIsNotAsked() {
        assertEquals(WatchlistRead.NotAsked, vm(FakeSafety()).state.value.watchlistRead)
    }

    @Test
    fun anEmptyListIsTheTrueEmptyAndAFailedReadIsNot() {
        val fake = FakeSafety()
        val vm = vm(fake)
        vm.setWatchlistGroupKeyId(GROUP)
        vm.loadWatchlist()
        val loaded = assertIs<WatchlistRead.Loaded>(vm.state.value.watchlistRead)
        assertTrue(loaded.enables.isEmpty())

        fake.enables = { throw RuntimeException("watchlist fetch failed: 503 for $GROUP") }
        vm.loadWatchlist()
        assertIs<WatchlistRead.Failed>(vm.state.value.watchlistRead, "a failed read must not render as 'nothing is watched'")
        assertTrue(vm.state.value.watchlistEnables.isEmpty())
    }

    @Test
    fun aNodeWithoutTheRouteIsSaidInWords() {
        val fake = FakeSafety(enables = { throw RuntimeException("watchlist fetch failed: 404 Not Found for $GROUP") })
        val vm = vm(fake)
        vm.setWatchlistGroupKeyId(GROUP)
        vm.loadWatchlist()
        val failed = assertIs<WatchlistRead.Failed>(vm.state.value.watchlistRead)
        assertIs<ReadFailure.NotOnThisNode>(failed.failure)
    }

    @Test
    fun aListedEnableIsRendered() {
        val e = WatchlistEnable(GROUP, "iwf-2026q3", WatchlistClass.CSAM, true, WatchlistMode.ALERT_ONLY)
        val vm = vm(FakeSafety(enables = { WatchlistListResponse(GROUP, listOf(e)) }))
        vm.setWatchlistGroupKeyId(GROUP)
        vm.loadWatchlist()
        assertEquals(listOf(e), assertIs<WatchlistRead.Loaded>(vm.state.value.watchlistRead).enables)
    }

    // ── A write the node will not take says why ────────────────────────────

    @Test
    fun aFourOhOneIsTheSigningGapNotAWrongPassword() {
        val fake = FakeSafety(write = { throw NodeRefusal(null, "missing x-ciris-signing-key-id", 401) })
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        vm.setWatchlistGroupKeyId(GROUP)
        vm.setWatchlistId("iwf-2026q3")
        vm.setWatchlistEnabled(true)
        assertEquals(WatchlistWriteRefusal.Unsigned, vm.state.value.watchlistWriteRefusal)
        assertNull(vm.state.value.error, "the refusal is typed, not a sentence in the shared error slot")
    }

    @Test
    fun aFourOhThreeIsNotAHolder() {
        val fake = FakeSafety(write = { throw NodeRefusal(null, "signer is neither the acting key nor an admitted occurrence of it", 403) })
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        vm.setWatchlistGroupKeyId(GROUP)
        vm.setWatchlistId("iwf-2026q3")
        vm.setWatchlistEnabled(false)
        assertEquals(WatchlistWriteRefusal.NotAHolder, vm.state.value.watchlistWriteRefusal)
    }

    @Test
    fun aTakenWriteReReadsTheGroupAndTheNodesListIsWhatShows() {
        var reads = 0
        val fake = FakeSafety(enables = { reads += 1; WatchlistListResponse(GROUP) })
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        vm.setWatchlistGroupKeyId(GROUP)
        vm.setWatchlistId("iwf-2026q3")
        vm.setWatchlistEnabled(true)
        assertEquals(1, reads, "what is on is what the node lists after the write, not what was asked for")
        assertNull(vm.state.value.watchlistWriteRefusal)
    }

    // ── Restating the band goes to the owner-session route and re-reads ────

    @Test
    fun restatingTheBandRecordsItAndReReadsThePosture() {
        var band: AgeBand? = null
        val fake = FakeSafety(status = { key -> SafetyStatusResponse(key, band?.let { AgeAssurance(it, AssuranceLevel.SELF_DECLARED) }) })
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        assertNull(vm.state.value.ageAssurance)
        band = AgeBand.MINOR
        vm.restateAgeBand(AgeBand.MINOR)
        assertEquals(listOf(AgeBand.MINOR), fake.bandsRecorded)
        assertEquals(AgeRestate.Recorded(AgeBand.MINOR), vm.state.value.ageRestate)
        assertEquals(listOf(OWNER, OWNER), fake.statusAskedFor, "the posture is re-read from the node after the write")
        assertEquals(AgeBand.MINOR, vm.state.value.ageAssurance?.band)
    }

    // CIRISClient#379: on a 0.6 node the posture is the node's reading of the owner's own statement,
    // and before 0.6.10 a stated "18 or older" reads back `unknown`. The owner who just answered is not told
    // they are treated as a minor, and is not told they are an adult either: only that nothing is on record.
    @Test
    fun anOwnerWhoStatedAdultOnAnEdition2NodeIsNotToldTheyAreTreatedAsAMinor() {
        val fake = FakeSafety(status = { key -> selfAgeStatus(key, "unknown") })
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        vm.restateAgeBand(AgeBand.ADULT)
        val s = vm.state.value
        assertEquals(AgeRestate.Recorded(AgeBand.ADULT), s.ageRestate)
        assertNull(s.ageAssurance, "the node's unknown is never drawn as adult")
        assertTrue(s.postureOwnStatementOnly)
        assertEquals("mobile.child_safety_posture_nothing_recorded", postureLineKey(s.ageAssurance?.band, s.postureOwnStatementOnly))
    }

    @Test
    fun noBandFromTheAggregateReadKeepsTheProtectiveDefaultLine() {
        val vm = vm(FakeSafety(status = { key -> SafetyStatusResponse(key, null) }))
        vm.probeIdentityAndStatus()
        val s = vm.state.value
        assertEquals("mobile.child_safety_posture_unknown", postureLineKey(s.ageAssurance?.band, s.postureOwnStatementOnly))
    }

    // ── A late existence verdict never lands under an edited key ───────────

    @Test
    fun aLateVerdictForAnEditedCommunityKeyIsDroppedAndLoadingClears() {
        val slow = CompletableDeferred<NamedModeratorResponse>()
        val vm = vm(FakeSafety(named = { slow.await() }))
        vm.setCommunityKeyId("community-a")
        vm.loadNamedModerator()
        assertTrue(vm.state.value.namedModeratorLoading)
        vm.setCommunityKeyId("community-b")
        assertEquals(false, vm.state.value.namedModeratorLoading, "an edit clears loading")
        slow.complete(NamedModeratorResponse("community-a", ExistenceVerdict("operate", moderatorPresent = true)))
        val s = vm.state.value
        assertNull(s.namedModeratorVerdict, "a verdict about community-a is never drawn under community-b")
        assertNull(s.namedModeratorFailure)
        assertEquals("community-b", s.communityKeyId)
    }

    @Test
    fun aLateFailureForAnEditedCommunityKeyIsDroppedToo() {
        val slow = CompletableDeferred<NamedModeratorResponse>()
        val vm = vm(FakeSafety(named = { slow.await() }))
        vm.setCommunityKeyId("community-a")
        vm.loadNamedModerator()
        vm.setCommunityKeyId("community-b")
        slow.completeExceptionally(RuntimeException("503"))
        assertNull(vm.state.value.namedModeratorFailure)
        assertEquals(false, vm.state.value.namedModeratorLoading)
    }

    @Test
    fun theAnswerForTheKeyStillInTheFieldIsKept() {
        val slow = CompletableDeferred<NamedModeratorResponse>()
        val vm = vm(FakeSafety(named = { slow.await() }))
        vm.setCommunityKeyId("community-a")
        vm.loadNamedModerator()
        vm.setCommunityKeyId("community-a ")
        slow.complete(NamedModeratorResponse("community-a", ExistenceVerdict("quiesce", hardCase = "none")))
        assertEquals("quiesce", vm.state.value.namedModeratorVerdict?.verdict)
        assertEquals(false, vm.state.value.namedModeratorLoading)
    }

    // ── Batch C: what is drawn is what is known ────────────────────────────

    @Test
    fun aDifferentGroupKeyDropsTheLastGroupsAnswer() {
        val vm = vm(FakeSafety())
        vm.setWatchlistGroupKeyId(GROUP)
        vm.loadWatchlist()
        assertIs<WatchlistRead.Loaded>(vm.state.value.watchlistRead)
        vm.setWatchlistGroupKeyId("wa-grp-other")
        assertEquals(WatchlistRead.NotAsked, vm.state.value.watchlistRead, "the answer was about another group")
        assertTrue(vm.state.value.watchlistEnables.isEmpty())
    }

    @Test
    fun aLateAnswerForAnOldGroupKeyIsNotDrawn() {
        val gate = CompletableDeferred<Unit>()
        val vm = vm(FakeSafety(enables = { gate.await(); WatchlistListResponse(GROUP) }))
        vm.setWatchlistGroupKeyId(GROUP)
        vm.loadWatchlist()
        vm.setWatchlistGroupKeyId("wa-grp-other")
        gate.complete(Unit)
        assertEquals(WatchlistRead.NotAsked, vm.state.value.watchlistRead)
    }

    @Test
    fun aBandStatementWithNoAnswerIsUnanswered() {
        val fake = FakeSafety(ageWrite = { throw RuntimeException("timeout") })
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        vm.restateAgeBand(AgeBand.ADULT)
        assertIs<AgeRestate.Unanswered>(vm.state.value.ageRestate)
        assertEquals(listOf(OWNER, OWNER), fake.statusAskedFor, "the posture is read again")
    }

    @Test
    fun aRefusedBandStatementIsFailedAndNotReRead() {
        val fake = FakeSafety(ageWrite = { throw NodeRefusal(null, "already stated", 409) })
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        vm.restateAgeBand(AgeBand.MINOR)
        assertIs<AgeRestate.Failed>(vm.state.value.ageRestate)
        assertEquals(listOf(OWNER), fake.statusAskedFor)
    }

    @Test
    fun aWatchlistWriteWithNoAnswerReReadsTheList() {
        var reads = 0
        val fake = FakeSafety(
            enables = { reads += 1; WatchlistListResponse(GROUP) },
            write = { throw RuntimeException("timeout") },
        )
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        vm.setWatchlistGroupKeyId(GROUP)
        vm.setWatchlistId("iwf-2026q3")
        vm.setWatchlistEnabled(true)
        assertIs<WatchlistWriteRefusal.Failed>(vm.state.value.watchlistWriteRefusal)
        assertEquals(1, reads)
    }

    @Test
    fun aFailedOwnerLookupDoesNotDrawTheNoOwnerLine() {
        val vm = vm(FakeSafety(ownedNodesFails = true))
        assertTrue(!vm.state.value.needsOwnerLine(), "before the answer")
        vm.probeIdentityAndStatus()
        assertTrue(!vm.state.value.needsOwnerLine(), "the lookup failed: not known to be ownerless")
        val unclaimed = vm(FakeSafety(owner = null))
        unclaimed.probeIdentityAndStatus()
        assertTrue(unclaimed.state.value.needsOwnerLine())
    }

    @Test
    fun aFailedSelfKeyReadWithNoOwnerIsAFailureNotNoIdentity() {
        val vm = vm(FakeSafety(owner = null, selfKeyFails = true))
        assertTrue(!vm.state.value.identityProbed)
        vm.probeIdentityAndStatus()
        val s = vm.state.value
        assertTrue(s.identityProbed)
        assertNull(s.subjectKeyId)
        assertIs<ReadFailure.Failed>(s.subjectFailure)
    }

    @Test
    fun aServerErrorOnTheBandWriteIsUnknownNotUnrecorded() {
        val fake = FakeSafety(ageWrite = { throw NodeRefusal(null, null, 503) })
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        vm.restateAgeBand(AgeBand.ADULT)
        assertIs<AgeRestate.Unanswered>(vm.state.value.ageRestate)
        assertEquals(listOf(OWNER, OWNER), fake.statusAskedFor, "the posture is read again to settle it")
    }

    @Test
    fun aWriteRefusalForAnEditedGroupIsNotDrawnUnderTheNewKey() {
        val gate = CompletableDeferred<Unit>()
        var reads = 0
        val fake = FakeSafety(
            enables = { reads += 1; WatchlistListResponse(GROUP) },
            write = { gate.await(); throw RuntimeException("timeout") },
        )
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        vm.setWatchlistGroupKeyId(GROUP)
        vm.setWatchlistId("iwf-2026q3")
        vm.setWatchlistEnabled(true)
        vm.setWatchlistGroupKeyId("wa-grp-other")
        gate.complete(Unit)
        assertNull(vm.state.value.watchlistWriteRefusal)
        assertEquals(0, reads, "the new key's list is not read on the old key's behalf")
        assertTrue(!vm.state.value.watchlistMutating)
    }

    @Test
    fun aForbiddenWriteIsNotReRead() {
        var reads = 0
        val fake = FakeSafety(enables = { reads += 1; WatchlistListResponse(GROUP) }, write = { throw NodeRefusal(null, "no duty", 403) })
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        vm.setWatchlistGroupKeyId(GROUP)
        vm.setWatchlistId("iwf-2026q3")
        vm.setWatchlistEnabled(true)
        assertEquals(0, reads)
    }

    @Test
    fun protectiveDefaultsAreNamedOnlyForAMinor() {
        assertEquals("mobile.child_safety_restate_recorded_adult", AgeRestate.Recorded(AgeBand.ADULT).messageKey())
        assertEquals("mobile.child_safety_restate_recorded_minor", AgeRestate.Recorded(AgeBand.MINOR).messageKey())
    }

    /** Since server 0.6.10 the lowest band ever stated is the one read: "18 or older" over a minor band is taken and changes nothing. */
    @Test
    fun eighteenOrOlderOverAMinorBandIsNotToldAsSet() {
        val vm = vm(FakeSafety(status = { key -> selfAgeStatus(key, "under_13") }))
        vm.probeIdentityAndStatus()
        vm.restateAgeBand(AgeBand.ADULT)
        val s = vm.state.value
        assertEquals(AgeRestate.Recorded(AgeBand.ADULT), s.ageRestate)
        assertEquals("mobile.child_safety_restate_stays_minor", (s.ageRestate as AgeRestate.Recorded).messageKey(s.standingBand()))
        // A 0.5 node answers with its aggregate and keeps no such rule, so nothing of the kind is said for it.
        val older = s.copy(postureOwnStatementOnly = false)
        assertNull(older.standingBand())
        assertTrue(s.minorStands() && !older.minorStands())
        assertEquals("mobile.child_safety_restate_recorded_adult", AgeRestate.Recorded(AgeBand.ADULT).messageKey(AgeBand.ADULT))
        assertEquals("mobile.child_safety_restate_recorded_minor", AgeRestate.Recorded(AgeBand.MINOR).messageKey(AgeBand.MINOR))
    }

    // ── A press names what is missing, and opens and sends nothing ──

    @Test
    fun enableAndDisableOpenTheirConfirmOnlyOverAChangeThatCanBeSent() {
        val fake = FakeSafety()
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        var opened = 0
        fun press() = vm.beforeWatchlistChange { opened += 1 }
        press()
        assertEquals("mobile.child_safety_group_required", vm.state.value.error)
        vm.setWatchlistId("iwf-2026q3")
        press()
        assertEquals("mobile.child_safety_group_required", vm.state.value.error, "the group is still missing")
        vm.setWatchlistGroupKeyId(GROUP)
        assertNull(vm.state.value.error, "the line goes once its field is filled")
        vm.setWatchlistId(" ")
        press()
        assertEquals("mobile.child_safety_watchlist_id_required", vm.state.value.error)
        assertEquals(0, opened, "a confirm over a form that names nothing")
        vm.setWatchlistId("iwf-2026q3")
        assertNull(vm.state.value.error)
        press()
        assertEquals(1, opened)
        assertEquals(emptyList(), fake.sent, "only the confirm sends")

        // Read again with a blank group: the same line, and nothing asked.
        vm.setWatchlistGroupKeyId("")
        vm.loadWatchlist()
        assertEquals("mobile.child_safety_group_required", vm.state.value.error)
        assertEquals(WatchlistRead.NotAsked, vm.state.value.watchlistRead)
    }

    @Test
    fun aReportAndAFlagNameTheFieldThatIsMissing() {
        val fake = FakeSafety()
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        val community = "mobile.moderation_community_required"
        for (press in listOf(vm::fileModeration, vm::flagSubject, vm::loadNamedModerator)) {
            press()
            assertEquals(community, vm.state.value.error)
        }
        vm.setCommunityKeyId(GROUP)
        assertNull(vm.state.value.error)
        vm.fileModeration()
        assertEquals("mobile.moderation_allegation_required", vm.state.value.error)
        vm.setAllegationType("spam")
        assertNull(vm.state.value.error)
        vm.flagSubject()
        assertEquals("mobile.moderation_subject_required", vm.state.value.error)
        vm.setFlagSubject("someone-key")
        assertNull(vm.state.value.error)
        assertEquals(emptyList(), fake.sent)

        vm.fileModeration()
        assertEquals("mobile.moderation_report_filed", vm.state.value.message)
        assertEquals("att-m", vm.state.value.lastModerationAttestationId)
        assertEquals(listOf("report"), fake.sent)
    }

    // ── The device's own key, which signs all of these ──

    @Test
    fun aKeyThatCouldNotBeReadIsAReadThatFailedAndNothingIsSent() {
        val unread = "mobile.safety_own_key_unread"
        val fake = FakeSafety(selfKeyFails = true)
        val vm = filled(fake)
        vm.setWatchlistGroupKeyId(GROUP)
        vm.setWatchlistId("iwf-2026q3")
        assertEquals(OWNER, vm.state.value.subjectKeyId, "whose posture it is was answered: only the device's own key is missing")
        var opened = 0
        val presses = listOf<() -> Unit>(
            vm::fileModeration, vm::flagSubject, { vm.beforeWatchlistChange { opened += 1 } }, { vm.setWatchlistEnabled(true) },
        )
        for ((i, press) in presses.withIndex()) {
            vm.probeIdentityAndStatus()
            assertNull(vm.state.value.error)
            press()
            assertEquals(unread, vm.state.value.error, "press $i")
            assertEquals(listOf(false, false, false), vm.state.value.let { listOf(it.filing, it.flagging, it.watchlistMutating) }, "press $i")
        }
        assertEquals(0, opened)
        assertEquals(emptyList(), fake.sent)

        // Readable again: the next press reads it and goes on. Nothing has to be opened anew.
        fake.selfKeyFails = false
        vm.beforeWatchlistChange { opened += 1 }
        assertEquals(1, opened)
        vm.fileModeration()
        vm.flagSubject()
        assertEquals(listOf("report", "flag"), fake.sent)
        assertNull(vm.state.value.error)
    }

    /** A report is about one person: what was typed about another author, or in another room, isn't carried over. */
    @Test
    fun aFormOpenedFromAnItemHoldsNothingTypedAboutSomebodyElse() {
        val vm = vm(FakeSafety())
        fun typed() = vm.state.value.run { listOf(communityKeyId, targetKeyIdsRaw, flagSubjectKeyId, allegationType, reportNote) }
        vm.prefillFromItem("room-1", "author-a")
        vm.setAllegationType("harassment")
        vm.setReportNote("what they wrote")
        vm.prefillFromItem("room-1", "author-a")
        assertEquals(listOf("room-1", "author-a", "author-a", "harassment", "what they wrote"), typed(), "the same author in the same room")
        vm.prefillFromItem("room-1", "author-b")
        assertEquals(listOf("room-1", "author-b", "author-b", "", ""), typed())
        vm.setAllegationType("spam")
        vm.prefillFromItem("room-2", "author-b")
        assertEquals(listOf("room-2", "author-b", "author-b", "", ""), typed())
    }

    /** Moderation and Child safety share this view model: what one drew is no answer on the other, or on the next visit. */
    @Test
    fun theLinesOfOneVisitDoNotOutliveIt() {
        val fake = FakeSafety(write = { throw NodeRefusal(null, "no duty", 403) })
        val vm = filled(fake)
        vm.fileModeration()
        vm.flagSubject()
        vm.restateAgeBand(AgeBand.MINOR)
        vm.setWatchlistGroupKeyId(GROUP)
        vm.setWatchlistId("iwf-2026q3")
        vm.setWatchlistEnabled(true)
        vm.fileModeration()
        vm.state.value.let {
            assertEquals("mobile.moderation_report_filed", it.message)
            assertTrue(it.watchlistWriteRefusal != null && it.ageRestate is AgeRestate.Recorded && it.lastModerationAttestationId != null)
        }
        vm.probeIdentityAndStatus()
        vm.state.value.let {
            assertEquals(listOf(null, null, null, null, null), listOf(it.message, it.error, it.watchlistWriteRefusal, it.lastFlagId, it.lastModerationAttestationId))
            assertEquals(AgeRestate.Idle, it.ageRestate)
            assertFalse(it.noAnswer)
        }
    }

    @Test
    fun aReportOnItsWayIsNotSentTwice() {
        val gate = CompletableDeferred<Unit>()
        val fake = FakeSafety(owner = OWNER)
        val slow = object : SafetyApi by fake {
            override suspend fun selfKeyId(): String { gate.await(); return NODE_KEY }
        }
        val vm = SafetyViewModel(CIRISApiClient(baseUrl = "http://127.0.0.1:9"), api = slow).also { made += it }
        vm.setCommunityKeyId(GROUP)
        vm.setAllegationType("spam")
        vm.setFlagSubject("someone-key")
        repeat(2) { vm.fileModeration(); vm.flagSubject() }
        gate.complete(Unit)
        assertEquals(listOf("report", "flag"), fake.sent)
    }

    @Test
    fun aWatchlistChangeOnItsWayIsNotSentTwice() {
        val gate = CompletableDeferred<Unit>()
        val fake = FakeSafety(write = { gate.await(); WatchlistResponse("att-1", true, "watchlist:x") })
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        vm.setWatchlistGroupKeyId(GROUP)
        vm.setWatchlistId("iwf-2026q3")
        vm.setWatchlistEnabled(true)
        vm.setWatchlistEnabled(false)
        gate.complete(Unit)
        assertEquals(listOf("watchlist true"), fake.sent)
        assertFalse(vm.state.value.watchlistMutating)
    }

    // ── A write that got no answer is "not known", and the community is read again ──

    private fun filled(fake: FakeSafety): SafetyViewModel {
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        vm.setCommunityKeyId(GROUP)
        vm.setAllegationType("harassment")
        vm.setFlagSubject("someone-key")
        fake.namedAsked = 0
        return vm
    }

    @Test
    fun aReportThatGetsNoAnswerSaysSoAndReadsTheCommunityAgain() {
        val fake = FakeSafety(file = { throw RuntimeException("timeout") })
        val vm = filled(fake)
        vm.fileModeration()
        val s = vm.state.value
        assertTrue(s.noAnswer, "the no-answer line (key mobile.safety_no_answer) survives the re-read")
        assertNull(s.error)
        assertNull(s.lastModerationAttestationId)
        assertEquals(1, fake.namedAsked)
        assertEquals("operate", s.namedModeratorVerdict?.verdict)
    }

    @Test
    fun aFlagThatGetsNoAnswerSaysSoAndReadsTheCommunityAgain() {
        val fake = FakeSafety(flag = { throw RuntimeException("502") })
        val vm = filled(fake)
        vm.flagSubject()
        assertTrue(vm.state.value.noAnswer)
        assertEquals(1, fake.namedAsked)
    }

    @Test
    fun aRefusalWithAnIdStaysARefusalAndReadsNothing() {
        val refusal = { NodeRefusal("moderation.not_a_holder", null, 403) }
        val a = FakeSafety(file = { throw refusal() })
        val vmA = filled(a)
        vmA.fileModeration()
        assertTrue(vmA.state.value.error?.contains("moderation.not_a_holder") == true)
        assertEquals(0, a.namedAsked)
        val b = FakeSafety(flag = { throw refusal() })
        val vmB = filled(b)
        vmB.flagSubject()
        assertEquals("moderation.not_a_holder", vmB.state.value.error)
        assertEquals(0, b.namedAsked)
    }

    /** CSD-066: opened again, the page asks again, and draws nobody's posture meanwhile. */
    @Test
    fun aPageOpenedAgainKeepsNothingOfTheLastVisit() {
        val fake = FakeSafety(status = { SafetyStatusResponse(it, AgeAssurance(AgeBand.ADULT, AssuranceLevel.SELF_DECLARED), null) })
        val vm = vm(fake)
        vm.probeIdentityAndStatus()
        assertEquals(OWNER, vm.state.value.subjectKeyId)
        assertTrue(vm.state.value.ageAssurance != null)
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        fake.owned = { gate.await() }
        vm.probeIdentityAndStatus()
        assertEquals(listOf(false, null, null, null), vm.state.value.let { listOf(it.identityProbed, it.subjectKeyId, it.ageAssurance, it.subjectFailure) })
        gate.complete(Unit)
        assertEquals(OWNER, vm.state.value.subjectKeyId)
        assertTrue(vm.state.value.ageAssurance != null)
    }

    /** A 0.6 device has neither route and answers 404 with no reason: nothing was recorded there, and that is known. */
    @Test
    fun aDeviceWithoutTheRouteTakesNoReportAndNoFlagAndSaysSo() {
        val absent = { NodeRefusal(null, null, 404) }
        val a = FakeSafety(file = { throw absent() })
        val vmA = filled(a)
        vmA.fileModeration()
        assertEquals("moderation.ladder.not_on_this_node", vmA.state.value.error)
        assertFalse(vmA.state.value.noAnswer)
        assertEquals(0, a.namedAsked)
        val b = FakeSafety(flag = { throw absent() })
        val vmB = filled(b)
        vmB.flagSubject()
        assertEquals("moderation.ladder.not_on_this_node", vmB.state.value.error)
        assertFalse(vmB.state.value.noAnswer)
        assertEquals(0, b.namedAsked)
    }

    @Test
    fun aRefusalWithoutAnIdIsToldInTheDevicesWords() {
        val fake = FakeSafety(file = { throw NodeRefusal(null, "This account may not file reports.", 403) })
        val vm = filled(fake)
        vm.fileModeration()
        assertEquals("This account may not file reports.", vm.state.value.error)
        assertFalse(vm.state.value.noAnswer)
        assertEquals(0, fake.namedAsked)
    }

    @Test
    fun aRefusalWithNoIdIsNoAnswer() {
        val fake = FakeSafety(flag = { throw NodeRefusal(null, null, 502) })
        val vm = filled(fake)
        vm.flagSubject()
        assertTrue(vm.state.value.noAnswer)
        assertEquals(1, fake.namedAsked)
    }
}
