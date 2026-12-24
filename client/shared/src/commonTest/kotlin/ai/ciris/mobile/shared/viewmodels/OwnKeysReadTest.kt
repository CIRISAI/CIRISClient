package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.SelfDevicesApi
import ai.ciris.mobile.shared.models.federation.AssociateResponse
import ai.ciris.mobile.shared.models.federation.LabelOccurrenceResponse
import ai.ciris.mobile.shared.models.federation.OwnedNodeDto
import ai.ciris.mobile.shared.models.federation.OwnedNodesDto
import ai.ciris.mobile.shared.models.federation.ReleaseNodeResponse
import ai.ciris.mobile.shared.models.federation.RevokeOccurrenceResponse
import ai.ciris.mobile.shared.models.federation.SelfOccurrence
import ai.ciris.mobile.shared.models.federation.SelfOccurrencesResponse
import ai.ciris.mobile.shared.ui.screens.ReadFailure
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

/**
 * **My keys and the AI assistants a person owns, as reads** (CSD-037, CSD-132): what is asked when a page opens, whose
 * keys are shown, and what is said when an act or a read gets no answer (CIRISClient#680, #681, #715).
 */
class OwnKeysReadTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private class LostAnswer : RuntimeException("Connection reset by 10.0.0.7:4243")

    /** A device that answers what the test says, and counts what it was asked. */
    private class Device : SelfDevicesApi {
        var owner: String? = "mira"
        var ownedError: Throwable? = null
        var ownedReads = 0
        val rosterAsked = mutableListOf<String>()
        /** What each roster read answers, by its number (1 is the first). */
        var roster: suspend (Int) -> SelfOccurrencesResponse = { SelfOccurrencesResponse("mira", listOf(row("laptop"))) }
        var act: () -> Unit = {}
        val acts = mutableListOf<String>()

        override suspend fun ownedNodes(): OwnedNodesDto {
            ownedReads += 1
            ownedError?.let { throw it }
            return OwnedNodesDto(owner = owner, nodes = listOf(OwnedNodeDto("laptop", isSelf = true)))
        }
        override suspend fun occurrences(identityKeyId: String): SelfOccurrencesResponse {
            rosterAsked += identityKeyId
            return roster(rosterAsked.size)
        }
        override suspend fun labelOccurrence(occurrenceKeyId: String, label: String): LabelOccurrenceResponse {
            acts += "label $occurrenceKeyId $label"; act()
            return LabelOccurrenceResponse(occurrenceKeyId, label, "a")
        }
        override suspend fun announceNode(nodeKeyId: String) {
            acts += "announce $nodeKeyId"; act()
        }
        override suspend fun revokeOccurrence(identityKeyId: String, occurrenceKeyId: String, reason: String?, forceSelf: Boolean): RevokeOccurrenceResponse {
            acts += "revoke $occurrenceKeyId $forceSelf"; act()
            return RevokeOccurrenceResponse(identityKeyId = identityKeyId, occurrenceKeyId = occurrenceKeyId, revoked = true, releasedSelf = forceSelf)
        }
        override suspend fun releaseNode(nodeKeyId: String, forceSelf: Boolean): ReleaseNodeResponse = error("not asked")
        override suspend fun associate(sourceDir: String, device: String?): AssociateResponse = error("not asked")
    }

    private fun vm(device: Device) =
        IdentityManagementViewModel(CIRISApiClient(baseUrl = "http://127.0.0.1:9"), "http://127.0.0.1:9", device).also { made += it }

    /** The three ways an act can end without the device having said anything. */
    private val noAnswers = listOf(LostAnswer(), NodeRefusal(null, null, 500), NodeRefusal(null, "a page of a proxy", 502))

    // ── What is asked when the page opens (#681 no-read-on-entry) ───────────────────────────────────────────────

    // csd-case: CSD-037 roster=ok
    @Test
    fun aPageReadsWhenItOpensAndNotOnlyWhenTheAppStarted() {
        // The app starts before anybody has signed in: the device answers as it answers anyone.
        val device = Device().apply { roster = { SelfOccurrencesResponse("mira", emptyList(), audience = "public") } }
        val vm = vm(device)
        assertEquals(RosterRead.Read(publicView = true), vm.rosterRead.value)

        device.roster = { SelfOccurrencesResponse("mira", listOf(row("laptop", "Mira's laptop")), audience = "owner") }
        vm.enter()
        assertEquals(RosterRead.Read(publicView = false), vm.rosterRead.value, "signed in since: the page asks again")
        assertEquals("Mira's laptop", vm.occurrences.value.single().label)

        vm.enter()
        assertEquals(3, device.rosterAsked.size, "each opening reads")
    }

    @Test
    fun aPageOpensWithoutWhatTheLastVisitLeftOnIt() {
        val device = Device()
        val vm = vm(device)
        vm.startLabel("laptop")
        device.act = { throw NodeRefusal("self.label_empty", null, 400) }
        vm.saveLabel("x")
        vm.askRevoke("laptop"); vm.confirmRevoke()
        device.act = { throw NodeRefusal("self.announce_refused", null, 409) }
        vm.announceNode("laptop")
        assertIs<RevokeState.Refused>(vm.revoke.value)

        vm.enter()
        assertNull(vm.labelling.value)
        assertNull(vm.labelRefusal.value)
        assertNull(vm.announceRefusal.value)
        assertEquals(RevokeState.Idle, vm.revoke.value)
    }

    @Test
    fun anActThatIsStillOutIsToldWhenThePageOpensAgain() {
        // Only the reads are let go of on the way in; a revoke that was sent keeps its answer.
        val device = Device()
        val vm = vm(device)
        val answer = CompletableDeferred<Unit>()
        val gated = object : SelfDevicesApi by device {
            override suspend fun revokeOccurrence(identityKeyId: String, occurrenceKeyId: String, reason: String?, forceSelf: Boolean): RevokeOccurrenceResponse {
                answer.await()
                return RevokeOccurrenceResponse(identityKeyId = identityKeyId, occurrenceKeyId = occurrenceKeyId, revoked = true)
            }
        }
        val slow = IdentityManagementViewModel(CIRISApiClient(baseUrl = "http://127.0.0.1:9"), "http://127.0.0.1:9", gated).also { made += it }
        slow.askRevoke("laptop"); slow.confirmRevoke()
        slow.enter()
        assertIs<RevokeState.Working>(slow.revoke.value)
        answer.complete(Unit)
        assertIs<RevokeState.Revoked>(slow.revoke.value)
        assertEquals(RevokeState.Idle, vm.revoke.value)
    }

    // ── Whose keys (#681 node-key-fallback) ─────────────────────────────────────────────────────────────────────

    // csd-case: CSD-037 owned=failed
    @Test
    fun withoutAnOwnerNoKeyIsShownAndNoRosterIsAskedFor() {
        val ways = listOf<Device.() -> Unit>(
            { owner = null },
            { ownedError = NodeRefusal("auth.loopback_only", null, 403) },
            { ownedError = LostAnswer() },
        )
        ways.forEachIndexed { i, way ->
            val device = Device().apply(way)
            val vm = vm(device)
            vm.enter()
            assertNull(vm.identityKeyId.value, "case $i: this device's own key is not a person's")
            assertEquals(RosterRead.Idle, vm.rosterRead.value, "case $i")
            assertTrue(device.rosterAsked.isEmpty(), "case $i: no roster of anybody is asked for")
            assertFalse(vm.loading.value, "case $i")
            assertNull(vm.error.value, "case $i: the page says why from the read itself, not from an exception")
        }
    }

    @Test
    fun theKeyShownIsTheOneTheDeviceNamesNow() {
        val device = Device()
        val vm = vm(device)
        assertEquals("mira", vm.identityKeyId.value)
        device.owner = "sam"
        device.roster = { SelfOccurrencesResponse("sam", listOf(row("tablet"))) }
        vm.refresh()
        assertEquals("sam", vm.identityKeyId.value)
        assertEquals("sam", device.rosterAsked.last())
        device.owner = null
        vm.refresh()
        assertNull(vm.identityKeyId.value, "released since: the last owner's key is not kept")
        assertTrue(vm.occurrences.value.isEmpty())
    }

    @Test
    fun afterThisDeviceWasRevokedItIsAskedWhoOwnsItNow() {
        val device = Device()
        val vm = vm(device)
        device.act = { throw NodeRefusal(IdentityManagementViewModel.REASON_RELEASE_SELF_REQUIRES_FORCE, null, 409) }
        vm.askRevoke("laptop"); vm.confirmRevoke()
        device.act = { device.owner = null }
        vm.askForceRevoke(); vm.confirmForceRevoke()
        assertIs<RevokeState.Revoked>(vm.revoke.value)
        assertNull(vm.identityKeyId.value)
        assertEquals(1, device.rosterAsked.size, "the roster of an owner this device no longer has is not asked for")
    }

    // ── The roster's read (#715) ────────────────────────────────────────────────────────────────────────────────

    // csd-case: CSD-037 roster=failed
    @Test
    fun aSecondReadStandsInPlaceOfTheRowsAndAFailedOneIsNotTheOldList() {
        val out = CompletableDeferred<Unit>()
        val device = Device().apply {
            roster = { n -> if (n == 1) SelfOccurrencesResponse("mira", listOf(row("laptop"))) else { out.await(); throw LostAnswer() } }
        }
        val vm = vm(device)
        assertEquals(1, vm.occurrences.value.size)
        vm.refresh()
        assertEquals(RosterRead.Loading, vm.rosterRead.value)
        assertTrue(vm.occurrences.value.isEmpty(), "rows of an earlier read are not drawn as what the device says now")
        out.complete(Unit)
        val failed = assertIs<RosterRead.Failed>(vm.rosterRead.value)
        assertIs<ReadFailure.Failed>(failed.failure)
        assertTrue(vm.occurrences.value.isEmpty())
        assertNull(vm.error.value, "no exception's text")
    }

    @Test
    fun theAnswerToAReadThatWasLetGoOfIsNeverDrawn() {
        val slow = CompletableDeferred<Unit>()
        val device = Device().apply {
            roster = { n -> if (n == 1) { slow.await(); SelfOccurrencesResponse("mira", listOf(row("old"))) } else SelfOccurrencesResponse("mira", listOf(row("new"))) }
        }
        val vm = vm(device)
        vm.refresh()
        assertEquals(listOf("new"), vm.occurrences.value.map { it.occurrenceKeyId })
        slow.complete(Unit)
        assertEquals(listOf("new"), vm.occurrences.value.map { it.occurrenceKeyId }, "the older answer came last and is dropped")
        assertEquals(RosterRead.Read(publicView = false), vm.rosterRead.value)
        assertFalse(vm.loading.value)
    }

    // ── An act that got no answer (#680, #715) ──────────────────────────────────────────────────────────────────

    @Test
    fun aRevokeWithoutAnAnswerIsNoRefusalAndTheListIsReadAgain() {
        noAnswers.forEach { lost ->
            val device = Device().apply { act = { throw lost } }
            val vm = vm(device)
            vm.askRevoke("laptop"); vm.confirmRevoke()
            assertEquals(RevokeState.NoAnswer("laptop", force = false), vm.revoke.value, "$lost")
            assertEquals(2, device.rosterAsked.size, "$lost: what the device lists now")
            assertEquals(listOf("revoke laptop false"), device.acts, "$lost: nothing is sent a second time")
            assertNull(vm.error.value)
        }
    }

    @Test
    fun aRefusedRevokeIsStillARefusal() {
        val device = Device().apply { act = { throw NodeRefusal("self.not_your_device", null, 404) } }
        val vm = vm(device)
        vm.askRevoke("laptop"); vm.confirmRevoke()
        assertEquals("self.not_your_device", assertIs<RevokeState.Refused>(vm.revoke.value).refusal.reasonId)
        assertEquals(1, device.rosterAsked.size)
    }

    // csd-case: CSD-037 label_result=unknown
    @Test
    fun aNameWhoseSaveGotNoAnswerIsNotRefusedAndTheListIsReadAgain() {
        noAnswers.forEach { lost ->
            val device = Device().apply { act = { throw lost } }
            val vm = vm(device)
            vm.startLabel("laptop")
            vm.saveLabel("Study")
            assertTrue(vm.labelNoAnswer.value, "$lost")
            assertNull(vm.labelRefusal.value, "$lost")
            assertEquals("laptop", vm.labelling.value, "$lost: the editor stays, with the name in it")
            assertEquals(2, device.rosterAsked.size, "$lost")
            assertEquals(1, device.acts.size, "$lost: not sent again")
            vm.cancelLabel()
            assertFalse(vm.labelNoAnswer.value)
        }
    }

    // csd-case: CSD-132 announce_result=unknown
    @Test
    fun anAnnounceWithoutAnAnswerIsNoRefusalAndTheDevicesAreReadAgain() {
        noAnswers.forEach { lost ->
            val device = Device().apply { act = { throw lost } }
            val vm = vm(device)
            vm.announceNode("laptop")
            assertTrue(vm.announceNoAnswer.value, "$lost")
            assertNull(vm.announceRefusal.value, "$lost")
            assertNull(vm.announcing.value)
            assertEquals(2, device.ownedReads, "$lost")
            assertEquals(listOf("announce laptop"), device.acts, "$lost: not sent again")
        }
    }

    // csd-case: CSD-132 announce_result=refused
    @Test
    fun aRefusedAnnounceIsNamedByItsId() {
        val device = Device().apply { act = { throw NodeRefusal("self.announce_refused", "announcing did not land", 409) } }
        val vm = vm(device)
        vm.announceNode("laptop")
        assertEquals("self.announce_refused", vm.announceRefusal.value?.reasonId)
        assertFalse(vm.announceNoAnswer.value)
        vm.announceNode("laptop")
        assertEquals(2, device.acts.size, "a person may ask again")
    }
}

private fun row(id: String, label: String? = null) = SelfOccurrence(occurrenceKeyId = id, revoked = false, label = label)
