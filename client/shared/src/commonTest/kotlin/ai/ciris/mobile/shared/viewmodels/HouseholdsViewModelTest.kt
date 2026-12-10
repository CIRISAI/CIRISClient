package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.HouseholdsApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.FamilyChangeCarry
import ai.ciris.mobile.shared.models.federation.FamilyChangeProposal
import ai.ciris.mobile.shared.models.federation.FamilyCosignResponse
import ai.ciris.mobile.shared.models.federation.FamilyDto
import ai.ciris.mobile.shared.models.federation.FamilyListResponse
import ai.ciris.mobile.shared.models.federation.FamilyMemberDto
import ai.ciris.mobile.shared.models.federation.FamilySignatureDto
import ai.ciris.mobile.shared.models.federation.GroupInvite
import ai.ciris.mobile.shared.models.federation.GroupInviteList
import ai.ciris.mobile.shared.models.federation.InviteSent
import ai.ciris.mobile.shared.models.federation.InviteWithdrawn
import ai.ciris.mobile.shared.ui.screens.HouseholdAct
import ai.ciris.mobile.shared.ui.screens.InviteSupport
import ai.ciris.mobile.shared.ui.screens.MEMBERSHIP_CONSENT_REQUIRED
import ai.ciris.mobile.shared.ui.screens.ProtocolChoice
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val ME = "me-fed-id"
private const val BO = "bo-fed-id"
private const val CY = "cy-fed-id"

private fun family(
    id: String,
    protocol: String = "founder_only",
    myRole: String = "founder",
    members: List<Pair<String, String>> = listOf(ME to "founder", BO to "member"),
) = FamilyDto(
    familyId = id, name = id, consensusProtocol = protocol, myRole = myRole,
    members = members.map { (k, r) -> FamilyMemberDto(k, r) },
)

/** A node that answers what it is told to, and records every write it was asked for. */
private class FakeHouseholds(
    var pages: List<FamilyListResponse> = listOf(FamilyListResponse(listOf(family("family:v1:a")))),
    var listError: Exception? = null,
    var writeError: NodeRefusal? = null,
    var writeFailure: Exception? = null,
) : HouseholdsApi {
    val calls = mutableListOf<String>()
    val afters = mutableListOf<String?>()
    var created: Triple<String, String?, List<String>>? = null
    var cosignedWith: List<FamilySignatureDto>? = null

    override suspend fun listFamilies(after: String?): FamilyListResponse {
        afters += after
        listReads++
        listError?.let { throw it }
        val i = if (after == null) 0 else after.removePrefix("p").toInt()
        return pages[i]
    }
    var listReads = 0
    private fun write(call: String) { calls += call; writeError?.let { throw it }; writeFailure?.let { throw it } }
    override suspend fun createFamily(name: String, consensusProtocol: String?, members: List<String>): FamilyDto {
        write("create"); created = Triple(name, consensusProtocol, members)
        val f = family("family:v1:new")
        pages = listOf(FamilyListResponse(pages.first().families + f))
        return f
    }
    override suspend fun dissolveFamily(familyId: String) = write("dissolve $familyId")
    /** What a direct add answers: null (added) or an invitation (0.5.218's alias). */
    var addAnswer: InviteSent? = null
    override suspend fun addMember(familyId: String, keyId: String, role: String?): InviteSent? {
        write("add $familyId $keyId"); return addAnswer
    }
    /** The invites routes: absent (a bare 404) when [invitesMissing]; [inviteError] refuses a send. */
    var invitesMissing: Boolean = false
    /** 0.6: every families route answers the named 501. */
    var invitesGone: Boolean = false
    var inviteError: NodeRefusal? = null
    var invites: List<GroupInvite> = emptyList()
    var invitesReads = 0
    override suspend fun inviteMember(familyId: String, keyId: String, role: String?): InviteSent {
        calls += "invite $familyId $keyId"
        if (invitesGone) throw NodeRefusal("families.not_in_0_6", "Households are not in this node.", 501)
        if (invitesMissing) throw NodeRefusal(null, null, 404)
        inviteError?.let { throw it }
        return InviteSent(state = "invited", proposalId = "p-$keyId", inviteeKeyId = keyId, expiresAt = "2026-10-15T00:00:00Z")
    }
    override suspend fun listInvites(familyId: String): GroupInviteList {
        invitesReads++
        if (invitesGone) throw NodeRefusal("families.not_in_0_6", "Households are not in this node.", 501)
        if (invitesMissing) throw NodeRefusal(null, null, 404)
        return GroupInviteList(invites)
    }
    override suspend fun withdrawInvite(familyId: String, proposalId: String): InviteWithdrawn {
        write("withdraw $familyId $proposalId")
        return InviteWithdrawn(state = "withdrawn", proposalId = proposalId)
    }
    override suspend fun removeMember(familyId: String, keyId: String) = write("remove $familyId $keyId")
    override suspend fun changeRole(familyId: String, keyId: String, role: String) = write("role $familyId $keyId $role")
    override suspend fun leave(familyId: String) = write("leave $familyId")
    override suspend fun proposeChange(familyId: String, action: String, keyId: String?, role: String?): FamilyChangeProposal {
        write("propose $familyId $action $keyId")
        return FamilyChangeProposal(
            changeEnvelope = buildJsonObject {
                put("family_key_id", JsonPrimitive(familyId)); put("action", JsonPrimitive(action))
                keyId?.let { put("target_key_id", JsonPrimitive(it)) }
            },
            requiredSignatures = 2, signers = listOf(ME, BO, CY),
        )
    }
    override suspend fun cosign(familyId: String, envelope: JsonObject, signatures: List<FamilySignatureDto>): FamilyCosignResponse {
        write("cosign $familyId"); cosignedWith = signatures
        val all = signatures + FamilySignatureDto(ME, "e", "m")
        return FamilyCosignResponse(signatures = all, requiredSignatures = 2, quorumMet = all.size >= 2)
    }
    override suspend fun assemble(familyId: String, envelope: JsonObject, signatures: List<FamilySignatureDto>) =
        write("assemble $familyId ${signatures.size}")
    override suspend fun contacts(): List<Contact> = listOf(Contact(keyId = CY, aliasOverride = "Cy"))
    override suspend fun myKeyId(): String? = ME
}

class HouseholdsViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    /** Every view model a test makes: stopped AND joined before Main is reset (see [stopViewModels]). */
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    /** Loaded as the roster loads it: the households, then the selected one's invitations. */
    private fun loaded(api: FakeHouseholds): HouseholdsViewModel = HouseholdsViewModel(api, { ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1 }).also { made += it }.also { it.load(); it.loadInvites() }

    @Test
    fun readingTheHouseholdsAloneNeverAsksAboutInvitations() {
        // Files reads the household list through this view model (load only).
        val api = FakeHouseholds()
        val vm = HouseholdsViewModel(api, { ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1 }).also { made += it }.also { it.load() }
        assertEquals(0, api.invitesReads)
        assertEquals(GroupInvitesRead.NotAsked, vm.invites.value)
        assertEquals(InviteSupport.UNKNOWN, vm.inviteSupport.value)
    }

    // ── Reading ──────────────────────────────────────────────────────────

    @Test
    fun everyPageIsReadAndTheFirstHouseholdIsSelected() {
        val api = FakeHouseholds(pages = listOf(
            FamilyListResponse(listOf(family("family:v1:a")), resume = "p1"),
            FamilyListResponse(listOf(family("family:v1:b")), resume = null),
        ))
        val vm = loaded(api)
        val l = assertIs<HouseholdsLoad.Loaded>(vm.load.value)
        assertEquals(listOf("family:v1:a", "family:v1:b"), l.families.map { it.familyId })
        assertEquals(listOf(null, "p1"), api.afters, "resume is sent back as after")
        assertEquals("family:v1:a", vm.selectedId.value)
        vm.select("family:v1:b")
        assertEquals("family:v1:b", vm.selected()?.familyId)
    }

    @Test
    fun aNodeWithoutTheRoutesIsNotAnEmptyHousehold() {
        val vm = loaded(FakeHouseholds(listError = NodeRefusal(null, null, 404)))
        val f = assertIs<HouseholdsLoad.Failed>(vm.load.value)
        assertIs<ReadFailure.NotOnThisNode>(f.failure)
    }

    @Test
    fun aRefusedReadIsAnErrorCarryingTheNodesId() {
        val vm = loaded(FakeHouseholds(listError = NodeRefusal("family.owner_session_required", "sign in", 403)))
        val f = assertIs<HouseholdsLoad.Failed>(vm.load.value)
        assertIs<ReadFailure.Failed>(f.failure)
        assertEquals("family.owner_session_required", f.refusal?.reasonId)
    }

    // ── Governance decides the route ─────────────────────────────────────

    @Test
    fun aFoundersRemovalIsOneCall() {
        val api = FakeHouseholds()
        val vm = loaded(api)
        vm.request(HouseholdAct.Remove(BO, "Bo"))
        assertNotNull(vm.confirming.value, "nothing is sent before the confirm")
        assertTrue(api.calls.isEmpty())
        vm.confirmMemberAct()
        assertEquals(listOf("remove family:v1:a $BO"), api.calls)
        assertEquals(HouseholdNotice.REMOVED, vm.notice.value)
        assertNull(vm.pending.value)
    }

    @Test
    fun aQuorumRemovalIsAProposalNotACall() {
        val api = FakeHouseholds(pages = listOf(FamilyListResponse(listOf(
            family("family:v1:q", protocol = "quorum:2/3", myRole = "member",
                members = listOf(ME to "member", BO to "founder", CY to "member")),
        ))))
        val vm = loaded(api)
        vm.request(HouseholdAct.Remove(CY, "Cy"))
        vm.confirmMemberAct()
        assertEquals(listOf("propose family:v1:q remove $CY"), api.calls, "a single-call DELETE would be refused family.quorum_pending")
        val p = assertNotNull(vm.pending.value)
        assertEquals(2, p.required)
        assertEquals(ME, p.proposedBy)
        assertTrue(p.signatures.isEmpty())

        vm.sign()
        assertEquals(emptyList(), api.cosignedWith, "the first signer starts from nothing")
        assertTrue(vm.pending.value!!.signedBy(ME))

        vm.apply()
        assertEquals("assemble family:v1:q 1", api.calls.last())
        assertNull(vm.pending.value, "an applied change is gone")
        assertEquals(HouseholdNotice.APPLIED, vm.notice.value)
    }

    @Test
    fun aMemberOfAFounderOnlyHouseholdSendsNothing() {
        val api = FakeHouseholds(pages = listOf(FamilyListResponse(listOf(family("family:v1:a", myRole = "member")))))
        val vm = loaded(api)
        vm.request(HouseholdAct.Dissolve)
        vm.confirmHouseholdAct()
        assertTrue(api.calls.isEmpty(), "the node would refuse family.not_authorized; nothing is offered or sent")
    }

    @Test
    fun leavingAQuorumHouseholdIsStillOneCall() {
        val api = FakeHouseholds(pages = listOf(FamilyListResponse(listOf(
            family("family:v1:q", protocol = "quorum:2/3", myRole = "member",
                members = listOf(ME to "member", BO to "founder", CY to "member")),
        ))))
        val vm = loaded(api)
        vm.request(HouseholdAct.Leave)
        vm.confirmHouseholdAct()
        assertEquals(listOf("leave family:v1:q"), api.calls)
    }

    // ── One door per act (CSD-100 §3.1) ──────────────────────────────────

    @Test
    fun theRostersConfirmNeverSendsAHouseholdAct() {
        val api = FakeHouseholds()
        val vm = loaded(api)
        vm.request(HouseholdAct.Dissolve)
        vm.confirmMemberAct()
        assertTrue(api.calls.isEmpty(), "dissolve has no control on the roster, so the roster's confirm has no door to it")
        assertEquals(HouseholdAct.Dissolve, vm.confirming.value, "the act is left waiting, not dropped")
        vm.confirmHouseholdAct()
        assertEquals(listOf("dissolve family:v1:a"), api.calls)
    }

    @Test
    fun theHubsConfirmNeverSendsAMemberAct() {
        val api = FakeHouseholds()
        val vm = loaded(api)
        vm.request(HouseholdAct.Remove(BO, "Bo"))
        vm.confirmHouseholdAct()
        assertTrue(api.calls.isEmpty(), "removal has no control on the hub, so the hub's confirm has no door to it")
        vm.confirmMemberAct()
        assertEquals(listOf("remove family:v1:a $BO"), api.calls)
    }

    @Test
    fun aRefusalIsKeptByItsId() {
        val api = FakeHouseholds(writeError = NodeRefusal("family.readd_unsupported", "removed", 409))
        val vm = loaded(api)
        vm.request(HouseholdAct.Add(CY, "Cy"))
        vm.confirmMemberAct()
        assertEquals("family.readd_unsupported", vm.refusal.value?.reasonId)
        assertNull(vm.notice.value)
        assertFalse(vm.busy.value)
    }

    // ── Forming, and changes that arrive as text ─────────────────────────

    @Test
    fun anotherHouseholdsInvitationsAreNeverDrawnOnTheNewOne() {
        val api = FakeHouseholds()
        val perFamily = object : HouseholdsApi by api {
            override suspend fun listInvites(familyId: String): GroupInviteList =
                GroupInviteList(listOf(GroupInvite(proposalId = "p-$familyId", inviteeKeyId = CY, proposerKeyId = ME)))
        }
        val vm = HouseholdsViewModel(perFamily, { ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1 }).also { made += it }.also { it.load(); it.loadInvites() }
        assertEquals(listOf("p-family:v1:a"), assertIs<GroupInvitesRead.Loaded>(vm.invites.value).invites.map { it.proposalId })
        vm.create("Two", ProtocolChoice.MAJORITY, listOf(CY))
        assertEquals("family:v1:new", vm.selectedId.value)
        // Whatever is drawn now belongs to the new household: household A's rows are gone.
        val now = vm.invites.value
        assertTrue(
            now !is GroupInvitesRead.Loaded || now.invites.all { it.proposalId == "p-family:v1:new" },
            "household A's invitees are drawn on the new household: $now",
        )
    }

    @Test
    fun aReadAskedWhileTheNewHouseholdIsNotListedYetNeverDrawsAnotherHouseholdsInvitees() {
        // create() selects the new household before the list holds it; the roster asks then.
        // The old code read the first household through selected()'s fallback and drew its
        // invitees (with Withdraw) on the new one.
        val api = FakeHouseholds()
        val listGate = kotlinx.coroutines.CompletableDeferred<Unit>()
        var gateOn = false
        val slow = object : HouseholdsApi by api {
            override suspend fun listFamilies(after: String?): FamilyListResponse {
                if (gateOn) listGate.await()
                return api.listFamilies(after)
            }
            override suspend fun listInvites(familyId: String): GroupInviteList =
                GroupInviteList(listOf(GroupInvite(proposalId = "p-$familyId", inviteeKeyId = CY, proposerKeyId = ME)))
        }
        val vm = HouseholdsViewModel(slow, { ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1 }).also { made += it }.also { it.load(); it.loadInvites() }
        assertEquals(listOf("p-family:v1:a"), assertIs<GroupInvitesRead.Loaded>(vm.invites.value).invites.map { it.proposalId })
        gateOn = true
        vm.create("Two", ProtocolChoice.MAJORITY, listOf(CY))   // suspended in reload()
        assertEquals("family:v1:new", vm.selectedId.value)
        vm.loadInvites()                                         // the roster's own ask, list not yet updated
        val now = vm.invites.value
        assertTrue(
            now !is GroupInvitesRead.Loaded || now.invites.none { it.proposalId == "p-family:v1:a" },
            "household A's invitees are drawn on the new household: $now",
        )
        listGate.complete(Unit)
        val settled = assertIs<GroupInvitesRead.Loaded>(vm.invites.value)
        assertEquals(listOf("p-family:v1:new"), settled.invites.map { it.proposalId })
    }

    @Test
    fun aHeldWideningOn06IsAChangeWaitingNotAnInvitationWaiting() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val list = json.decodeFromString(
            GroupInviteList.serializer(),
            """{"family_id":"family:v1:a","invites":[{"proposal_id":"w1","voices":["k1"]},{"proposal_id":"w2"}],"total":2}""",
        )
        val e2 = ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2
        assertTrue(list.invites.all { it.isHeldChange(e2) }, "a row that names nobody is not an invitation, with or without voices")
        assertFalse(GroupInvite(proposalId = "p", inviteeKeyId = CY, proposerKeyId = ME).isHeldChange(e2))
        // What is drawn: the roster keeps the row (a change is waiting), and Withdraw is never offered on it.
        val drawn = ai.ciris.mobile.shared.ui.screens.rosterInvites(list.invites)
        assertEquals(listOf("w1", "w2"), drawn.map { it.proposalId }.sorted())
        assertTrue(drawn.none { ai.ciris.mobile.shared.ui.screens.withdrawShown(it, null, e2) }, "Withdraw is never offered on a held change")
        assertTrue(drawn.all { it.isHeldChange(e2) }, "drawn as held changes, not as invitations waiting to be accepted")
    }

    private fun withdrawOn(api: FakeHouseholds): HouseholdsViewModel {
        api.invites = listOf(GroupInvite(proposalId = "p1", inviteeKeyId = CY, proposerKeyId = ME))
        val vm = loaded(api)
        vm.request(HouseholdAct.Withdraw("p1", CY, "Cy"))
        return vm
    }

    @Test
    fun aWithdrawWithNoAnswerIsNotARefusalAndTheHouseholdAndInvitationsAreReadAgain() {
        val api = FakeHouseholds(writeFailure = RuntimeException("timed out"))
        val vm = withdrawOn(api)
        val listsBefore = api.listReads; val invitesBefore = api.invitesReads
        vm.confirmMemberAct()
        assertTrue(assertNotNull(vm.refusal.value).isNoAnswer())
        assertTrue(api.listReads > listsBefore && api.invitesReads > invitesBefore, "the household and its invitations are read again")
    }

    @Test
    fun aSendWithA5xxAndNoIdIsNoAnswerAndReadsAgainWhileAnIdStaysARefusal() {
        val api = FakeHouseholds().apply { inviteError = NodeRefusal(null, "bad gateway", 502) }
        val vm = loaded(api)
        vm.request(HouseholdAct.Invite(CY, "Cy"))
        val invitesBefore = api.invitesReads
        vm.confirmMemberAct()
        assertTrue(assertNotNull(vm.refusal.value).isNoAnswer())
        assertTrue(api.invitesReads > invitesBefore)
        val refused = FakeHouseholds().apply { inviteError = NodeRefusal("membership.not_the_proposer", "no", 403) }
        val vm2 = loaded(refused)
        vm2.request(HouseholdAct.Invite(CY, "Cy"))
        val before = refused.invitesReads
        vm2.confirmMemberAct()
        assertFalse(assertNotNull(vm2.refusal.value).isNoAnswer())
        assertEquals(before, refused.invitesReads, "a refusal with an id is an answer: no re-read")
    }

    @Test
    fun formingSendsTheProtocolOnlyWhenItIsNotTheDefault() {
        val api = FakeHouseholds()
        val vm = loaded(api)
        vm.create("  The Okafors ", ProtocolChoice.FOUNDER_ONLY, emptyList())
        assertEquals(Triple("The Okafors", null, emptyList<String>()), api.created)
        assertEquals("family:v1:new", vm.selectedId.value, "the new household is the one shown")
        vm.create("Two", ProtocolChoice.MAJORITY, listOf(CY))
        assertEquals(Triple("Two", "majority", listOf(CY)), api.created)
    }

    @Test
    fun aPastedChangeForAnotherHouseholdIsRefused() {
        val vm = loaded(FakeHouseholds())
        val foreign = FamilyChangeCarry(buildJsonObject {
            put("family_key_id", JsonPrimitive("family:v1:elsewhere")); put("action", JsonPrimitive("add"))
        })
        assertFalse(vm.importChange(foreign))
        assertFalse(vm.importChange(null))
        // A founder_only household has no quorum to sign for.
        val ours = FamilyChangeCarry(buildJsonObject {
            put("family_key_id", JsonPrimitive("family:v1:a")); put("action", JsonPrimitive("add"))
        })
        assertFalse(vm.importChange(ours))
        assertNull(vm.pending.value)
    }

    @Test
    fun aPastedChangeForAQuorumHouseholdIsSignable() {
        val api = FakeHouseholds(pages = listOf(FamilyListResponse(listOf(
            family("family:v1:q", protocol = "quorum:2/3", myRole = "member",
                members = listOf(ME to "member", BO to "founder", CY to "member")),
        ))))
        val vm = loaded(api)
        val theirs = FamilyChangeCarry(
            buildJsonObject { put("family_key_id", JsonPrimitive("family:v1:q")); put("action", JsonPrimitive("dissolve")) },
            listOf(FamilySignatureDto(BO, "e", "m")),
        )
        assertTrue(vm.importChange(theirs))
        val p = assertNotNull(vm.pending.value)
        assertEquals(listOf(ME, BO, CY), p.signers)
        assertNull(p.proposedBy)
        vm.sign()
        assertEquals(listOf(FamilySignatureDto(BO, "e", "m")), api.cosignedWith, "their signature travels with the change")
        assertTrue(vm.pending.value!!.quorumMet)
    }

    // ── Invitations (CSD-106) ────────────────────────────────────────────

    @Test
    fun onANodeWithInvitesPickingAContactSendsAnInvitationNotAnAdd() {
        val api = FakeHouseholds()
        api.invites = listOf(GroupInvite(proposalId = "p-bo", inviteeKeyId = BO, proposerKeyId = ME, state = "pending"))
        val vm = loaded(api)
        assertEquals(InviteSupport.INVITES, vm.inviteSupport.value, "a 2xx on GET …/invites is a 0.5.218+ node")
        assertEquals(1, assertIs<GroupInvitesRead.Loaded>(vm.invites.value).invites.size)
        val act = vm.pickAct(CY, "Cy")
        assertIs<HouseholdAct.Invite>(act)
        vm.request(act)
        assertTrue(api.calls.isEmpty(), "nothing is sent before the confirm")
        vm.confirmMemberAct()
        assertEquals(listOf("invite family:v1:a $CY"), api.calls)
        assertEquals(HouseholdNotice.INVITED, vm.notice.value, "an invitation is never said as Added")
    }

    @Test
    fun theNamed501ForHouseholdsHidesTheRosterAndOffersNoDirectAdd() {
        val api = FakeHouseholds().apply { invitesGone = true }
        val vm = loaded(api)
        val f = assertIs<HouseholdsLoad.Failed>(vm.load.value)
        assertIs<ReadFailure.NotOnThisNode>(f.failure, "families.not_in_0_6 is 'not on this node', not a failure")
        assertTrue(vm.inviteSupport.value != InviteSupport.LEGACY, "the direct add is no stand-in for a node with no households")
        assertTrue(api.calls.isEmpty(), "nothing was written")
    }

    @Test
    fun aSendThatMeetsTheNamed501DrawsNoInviteAndNoAddInItsPlace() {
        val api = FakeHouseholds()
        val vm = loaded(api)
        api.invitesGone = true
        val act = vm.pickAct(CY, "Cy")
        assertIs<HouseholdAct.Invite>(act)
        vm.request(act)
        vm.confirmMemberAct()
        assertEquals(listOf("invite family:v1:a $CY"), api.calls, "one invite attempt, never an add")
        assertIs<HouseholdsLoad.Failed>(vm.load.value)
        assertEquals("families.not_in_0_6", vm.refusal.value?.reasonId)
    }

    @Test
    fun aBare404OnTheInvitesRouteKeepsTodaysDirectAdd() {
        val api = FakeHouseholds().apply { invitesMissing = true }
        val vm = loaded(api)
        assertEquals(InviteSupport.LEGACY, vm.inviteSupport.value)
        assertEquals(GroupInvitesRead.NotOnThisNode, vm.invites.value)
        val act = vm.pickAct(CY, "Cy")
        assertIs<HouseholdAct.Add>(act)
        vm.request(act)
        vm.confirmMemberAct()
        assertEquals(listOf("add family:v1:a $CY"), api.calls)
        assertEquals(HouseholdNotice.ADDED, vm.notice.value)
    }

    @Test
    fun aConfirmedInvitationThatMeetsNoRouteSendsNothingInItsPlace() {
        val api = FakeHouseholds()
        val vm = loaded(api)
        // The node behind the session is not the one the roster was read from
        // (or the read failed): the act itself finds out.
        api.invitesMissing = true
        vm.request(HouseholdAct.Invite(CY, "Cy"))
        vm.confirmMemberAct()
        assertEquals(listOf("invite family:v1:a $CY"), api.calls, "no direct add was sent: the person confirmed an invitation")
        assertEquals(INVITES_NOT_ON_THIS_NODE, vm.refusal.value?.reasonId)
        assertEquals(InviteSupport.LEGACY, vm.inviteSupport.value)
        assertIs<HouseholdAct.Add>(vm.pickAct(CY, "Cy"), "the roster now offers the add, behind its own confirm")
    }

    @Test
    fun consentRequiredOnTheDirectAddReReadsTheInvitesRouteAndSwitchesToInvite() {
        val api = FakeHouseholds().apply { invitesMissing = true }
        val vm = loaded(api)
        assertEquals(InviteSupport.LEGACY, vm.inviteSupport.value)
        // The node moved on under us: the add door is closed, the invites route is live.
        api.writeError = NodeRefusal(MEMBERSHIP_CONSENT_REQUIRED, "consent", 409)
        api.invitesMissing = false
        val reads = api.invitesReads
        vm.request(vm.pickAct(CY, "Cy"))
        vm.confirmMemberAct()
        assertEquals(MEMBERSHIP_CONSENT_REQUIRED, vm.refusal.value?.reasonId, "the refusal renders by id")
        assertTrue(api.invitesReads > reads, "the invites route was asked again")
        assertEquals(InviteSupport.INVITES, vm.inviteSupport.value)
        assertIs<HouseholdAct.Invite>(vm.pickAct(CY, "Cy"))
        api.writeError = null
        vm.request(vm.pickAct(CY, "Cy"))
        vm.confirmMemberAct()
        assertEquals("invite family:v1:a $CY", api.calls.last())
    }

    @Test
    fun theReloadAfterAnActDoesNotUndoWhatTheActLearned() {
        // invite() → bare 404 sets LEGACY, and no reload follows a refused act,
        // so the roster stays on the add it now offers.
        val api = FakeHouseholds()
        val vm = loaded(api)
        api.invitesMissing = true
        vm.request(HouseholdAct.Invite(CY, "Cy"))
        vm.confirmMemberAct()
        assertEquals(GroupInvitesRead.NotOnThisNode, vm.invites.value)
    }

    @Test
    fun aDirectAddTheNodeAnsweredAsAnInvitationIsAnInvitation() {
        val api = FakeHouseholds().apply { invitesMissing = true; addAnswer = InviteSent(state = "invited", proposalId = "p1") }
        val vm = loaded(api)
        vm.request(HouseholdAct.Add(CY, "Cy"))
        api.invitesMissing = false
        vm.confirmMemberAct()
        assertEquals(HouseholdNotice.INVITED, vm.notice.value)
        assertEquals(InviteSupport.INVITES, vm.inviteSupport.value)
    }

    @Test
    fun everyRefusalOfAnInvitationRendersByItsId() {
        for (id in MEMBERSHIP_IDS) {
            val api = FakeHouseholds().apply { inviteError = NodeRefusal(id, "en", 409) }
            val vm = loaded(api)
            vm.request(HouseholdAct.Invite(CY, "Cy"))
            vm.confirmMemberAct()
            assertEquals(id, vm.refusal.value?.reasonId, id)
            assertNull(vm.notice.value, "$id is not a success")
        }
    }

    @Test
    fun withdrawingIsOneCallByTheProposer() {
        val api = FakeHouseholds()
        val vm = loaded(api)
        vm.request(HouseholdAct.Withdraw("p-cy", CY, "Cy"))
        vm.confirmMemberAct()
        assertEquals(listOf("withdraw family:v1:a p-cy"), api.calls)
        assertEquals(HouseholdNotice.WITHDRAWN, vm.notice.value)
    }

    @Test
    fun inAQuorumHouseholdAnyMemberInvitesDirectlyAndSeatingIsProposed() {
        val api = FakeHouseholds(pages = listOf(FamilyListResponse(listOf(
            family("family:v1:q", protocol = "quorum:2/3", myRole = "member",
                members = listOf(ME to "member", BO to "founder", CY to "member")),
        ))))
        val vm = loaded(api)
        vm.request(HouseholdAct.Invite("dee", "Dee"))
        vm.confirmMemberAct()
        assertEquals(listOf("invite family:v1:q dee"), api.calls, "one inviter signs; the quorum is on the widening")
        // Dee accepted: the roster's "Propose adding" is the envelope's `add`.
        vm.request(HouseholdAct.Add("dee", "Dee"))
        vm.confirmMemberAct()
        assertEquals("propose family:v1:q add dee", api.calls.last())
    }

    @Test
    fun aMemberOfAFounderOnlyHouseholdInvitesNobody() {
        val api = FakeHouseholds(pages = listOf(FamilyListResponse(listOf(family("family:v1:a", myRole = "member")))))
        val vm = loaded(api)
        vm.request(HouseholdAct.Invite(CY, "Cy"))
        vm.confirmMemberAct()
        assertTrue(api.calls.isEmpty(), "persist refuses any proposer but a founder under founder_only")
    }

    @Test
    fun a_node_that_turns_out_to_be_edition_two_or_unread_is_sent_nothing_by_any_read_or_act() {
        var e = ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1
        val api = FakeHouseholds(pages = listOf(FamilyListResponse(listOf(family("family:v1:a", protocol = "quorum:2/3")))))
        val vm = HouseholdsViewModel(api, { e }).also { made += it }
        vm.load(); vm.loadInvites()
        assertNotNull(vm.selected(), "a household is read and selected on edition 1")
        val carry = FamilyChangeCarry(
            buildJsonObject { put("family_key_id", JsonPrimitive("family:v1:a")); put("action", JsonPrimitive("add")); put("target_key_id", JsonPrimitive(CY)) },
            emptyList(),
        )
        assertTrue(vm.importChange(carry), "a pending change is held, so sign and apply have something to send")
        for (next in listOf(ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2, ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN)) {
            e = next
            api.calls.clear(); api.listReads = 0
            vm.create("n", ProtocolChoice.FOUNDER_ONLY, emptyList())
            vm.request(HouseholdAct.Dissolve); vm.confirmHouseholdAct()
            vm.request(HouseholdAct.Add(CY, "cy")); vm.confirmMemberAct()
            vm.sign(); vm.apply()
            vm.load(); vm.loadInvites()
            assertEquals(0, api.listReads, "no read on $next")
            assertTrue(api.calls.isEmpty(), "no write on $next: ${api.calls}")
        }
        e = ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2
        vm.load()
        val l = vm.load.value
        assertIs<HouseholdsLoad.Failed>(l)
        assertIs<ReadFailure.NotOnThisNode>(l.failure)
    }

    @Test
    fun an_unread_edition_on_an_unreachable_node_ends_in_a_failed_state_not_a_spinner() {
        val vm = HouseholdsViewModel(FakeHouseholds(), { ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN }, { true }).also { made += it }
        vm.load()
        assertIs<HouseholdsLoad.Failed>(vm.load.value)
        val waiting = HouseholdsViewModel(FakeHouseholds(), { ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN }).also { made += it }
        waiting.load()
        assertEquals(HouseholdsLoad.Loading, waiting.load.value, "reachable but unread: still waiting for the answer")
    }
}
/** The 18 refusal ids `src/membership_invites.rs` (CIRISServer 0.5.218) can answer an invitation with. */
internal val MEMBERSHIP_IDS = listOf(
    "membership.awaiting_acceptance", "membership.invite_not_here_yet", "membership.declined",
    "membership.invite_expired", "membership.acceptance_mismatch", "membership.already_answered",
    "membership.founding_member_unsigned", "membership.supersede_cannot_add", "membership.refused",
    "membership.invite_not_found", "membership.not_the_invitee", "membership.not_the_proposer",
    "membership.invite_closed", "membership.bad_expiry", "membership.owner_session_required",
    "membership.delegate_may_not_answer", "membership.signer_unavailable", "membership.store_unavailable",
)
