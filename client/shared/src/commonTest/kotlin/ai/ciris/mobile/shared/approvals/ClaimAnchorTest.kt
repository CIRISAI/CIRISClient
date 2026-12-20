package ai.ciris.mobile.shared.approvals

import ai.ciris.mobile.shared.api.DeferralData
import ai.ciris.mobile.shared.api.IdentityResolveData
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.ResolveDeferralData
import ai.ciris.mobile.shared.api.TicketData
import ai.ciris.mobile.shared.api.WAStatusData
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * THE OWNER APPROVES THE SIGNED TEMPLATE'S BASE LINK AT CLAIM (Eric, 2026-12-05).
 * The wire is the agent's: `context.proposed_base_link` is JSON text of ProposedBaseLink,
 * and the approval is `{resolution: "approve", base_link_digest: manifest_digest}`.
 */
class ClaimAnchorTest {
    private val digestA = "a".repeat(64)
    private val digestB = "b".repeat(64)

    @BeforeTest fun fresh() { ClaimAnchor.forgetWrittenForTests() }

    /** The template base-link deferral the agent opens for [digest]; each part can be bent by a test. */
    private fun baseLink(
        id: String, digest: String, preApproved: String? = "true", status: String = "pending",
        taskId: String = "BASE_LINK_${digest.take(16)}_20261205", changeDigest: String? = digest, kind: String = "base_link",
    ) = DeferralData(
        deferralId = id, createdAt = "2026-12-05T00:00:00Z", deferredBy = "agent", taskId = taskId, thoughtId = "th",
        reason = "base link", channelId = null, userId = null, priority = "normal", assignedWaId = null,
        requiresRole = null, status = status, resolution = null, resolvedAt = null, question = null,
        context = buildMap {
            put("proposed_base_link", buildString {
                append("""{"template_name":"default","template_version":"3.0","manifest_digest":"$digest"""")
                if (preApproved != null) append(""","pre_approved":$preApproved""")
                append("}")
            })
            if (changeDigest != null) {
                put("identity_change", """{"kind":"$kind","template":{"template_name":"default","template_version":"3.0","manifest_digest":"$changeDigest"}}""")
            }
        },
        timeoutAt = null,
    )

    private fun list(status: IdentityProfileStatus, vararg d: DeferralData) =
        DeferralList(d.toList(), DeferralListMeta(profile = IdentityProfile(status, null)))

    private class Api(var lists: List<() -> DeferralList>) : ApprovalsApi {
        val resolves = mutableListOf<List<Any?>>()
        var reads = 0
        var onResolve: () -> Unit = {}
        /** Runs inside the write, before it is recorded: a test holds the request open here. */
        var whileResolving: suspend () -> Unit = {}
        var answer: () -> IdentityResolveData = { IdentityResolveData("d1", true, null, "req", "res") }
        override suspend fun fetchWAStatus() = WAStatusData(true, 1, 0, 0, 0.0, null)
        override suspend fun fetchDeferrals(): List<DeferralData> = emptyList()
        override suspend fun fetchDeferralList(): DeferralList {
            val f = lists.getOrElse(reads) { lists.last() }
            reads++
            return f()
        }
        override suspend fun resolveDeferral(deferralId: String, resolution: String, guidance: String): ResolveDeferralData =
            error("the plain resolve is never used for a base link")
        override suspend fun resolveIdentityDeferral(deferralId: String, resolution: String, guidance: String, subject: ResolveSubject?): IdentityResolveData {
            onResolve()
            whileResolving()
            resolves += listOf(deferralId, resolution, guidance, subject)
            return answer()
        }
        override suspend fun fetchProposals(): List<TicketData> = emptyList()
        override suspend fun fetchTicketBudget(ticketId: String): TicketBudgetState? = null
        override suspend fun grantBudget(ticketId: String, amount: String, currency: String, purpose: String, expiresInHours: Int): BudgetGrantOutcome = error("unused")
        override suspend fun updateTicketStatus(ticketId: String, status: String, notes: String?, expectedStatus: String?) = error("unused")
        override suspend fun readTicketStatus(ticketId: String): String = error("unused")
    }

    private fun api(vararg lists: DeferralList) = Api(lists.map { l -> { l } })
    private fun anchor(api: Api) = ClaimAnchor(api, pollMs = 1, windowMs = 5, lookPollMs = 1)

    private val pending get() = list(IdentityProfileStatus.UNANCHORED, baseLink("d-base", digestA))
    private val anchored get() = list(IdentityProfileStatus.ANCHORED)

    // csd-case: CSD-147 anchor=done:anchored @CSD-083(mode=agent)
    // csd-case: CSD-147 deferrals_seen=ok @CSD-083(mode=agent)
    // csd-case: CSD-147 anchor_result=done @CSD-083(mode=agent)
    @Test
    fun theTemplateBaseLinkIsApprovedOnceWithItsOwnDigestAndAnchoredOnlyOnceTheProfileShowsIt() = runBlocking<Unit> {
        val api = api(pending, anchored)
        assertEquals(ClaimAnchorResult.Anchored("default", "3.0", digestA), anchor(api).run("http://n1"))
        assertEquals(listOf<List<Any?>>(listOf("d-base", "approve", "", ResolveSubject.BaseLinkDigest(digestA))), api.resolves)
    }

    /**
     * The wizard's scope ended 22 ms into the write on Android (client 0.6.17): the request never left, the once
     * guard was set, and every later look said AlreadyRan. The write goes to its answer, and the next look is free.
     */
    @Test
    fun aCallerCancelledDuringTheWriteStillSendsItAndTheNextLookMayApprove() = runBlocking<Unit> {
        val first = api(pending)
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        first.whileResolving = { entered.complete(Unit); release.await() }
        val job = launch(Dispatchers.Default) { anchor(first).run("http://n9") }
        entered.await()
        job.cancel()
        release.complete(Unit)
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(1, first.resolves.size, "the approval was sent to its answer although its caller was cancelled")
        // The next owner session on the same node and digest: still pending there, so it approves; not AlreadyRan.
        val second = api(pending, anchored)
        assertEquals(ClaimAnchorResult.Anchored("default", "3.0", digestA), anchor(second).run("http://n9"))
        assertEquals(1, second.resolves.size)
    }

    // csd-case: CSD-147 anchor_result=failed @CSD-083(mode=agent)
    @Test
    fun approvedButNeverShownAnchoredIsNotKnown() = runBlocking<Unit> {
        val api = api(pending, pending) // success:true, profile still unanchored
        assertEquals(ClaimAnchorResult.NotKnown, anchor(api).run("http://n2"))
        assertEquals(1, api.resolves.size)
    }

    // csd-case: CSD-147 anchor_result=done @CSD-083(mode=agent)
    @Test
    fun theProfileMayTakeAFewReadsToShowAnchored() = runBlocking<Unit> {
        val api = api(pending, pending, pending, anchored)
        assertEquals(ClaimAnchorResult.Anchored("default", "3.0", digestA), ClaimAnchor(api, pollMs = 1, windowMs = 50).run("http://n3"))
    }

    @Test
    fun theOnceGuardIsSharedAcrossInstancesAndPaths() = runBlocking<Unit> {
        val first = api(pending, pending)
        anchor(first).run("http://n4")
        val second = api(pending)
        assertEquals(ClaimAnchorResult.AlreadyRan, anchor(second).run("http://n4"))
        assertTrue(second.resolves.isEmpty(), "never written twice for the same node and digest")
        // another node is another claim
        val other = api(pending, anchored)
        assertEquals(ClaimAnchorResult.Anchored("default", "3.0", digestA), anchor(other).run("http://n4-other"))
    }

    @Test
    fun onlyTheBaseLinkTaskTheAgentOpenedForThisDigestIsApproved() = runBlocking<Unit> {
        val wrongTask = api(list(IdentityProfileStatus.UNANCHORED, baseLink("d1", digestA, taskId = "task_abc")))
        assertEquals(ClaimAnchorResult.None, anchor(wrongTask).run("http://n5"))
        assertTrue(wrongTask.resolves.isEmpty())
        val otherDigestTask = api(list(IdentityProfileStatus.UNANCHORED, baseLink("d1", digestA, taskId = "BASE_LINK_${digestB.take(16)}_20261205")))
        assertEquals(ClaimAnchorResult.None, anchor(otherDigestTask).run("http://n5"))
        assertTrue(otherDigestTask.resolves.isEmpty())
    }

    @Test
    fun theIdentityChangeMustBeABaseLinkOfTheSameDigest() = runBlocking<Unit> {
        for ((label, d) in listOf(
            "other digest" to baseLink("d1", digestA, changeDigest = digestB),
            "absent" to baseLink("d1", digestA, changeDigest = null),
            "other kind" to baseLink("d1", digestA, kind = "amendment"),
        )) {
            val api = api(list(IdentityProfileStatus.UNANCHORED, d))
            assertEquals(ClaimAnchorResult.None, anchor(api).run("http://n6-$label"), label)
            assertTrue(api.resolves.isEmpty(), label)
        }
    }

    @Test
    fun theProfileMustBeUnanchored() = runBlocking<Unit> {
        for (st in listOf(IdentityProfileStatus.ANCHORED, IdentityProfileStatus.MISMATCH, IdentityProfileStatus.CONTESTED, IdentityProfileStatus.UNKNOWN)) {
            val api = api(list(st, baseLink("d1", digestA)))
            assertEquals(ClaimAnchorResult.None, anchor(api).run("http://n7-$st"), "$st")
            assertTrue(api.resolves.isEmpty(), "$st")
        }
        val noProfile = api(DeferralList(listOf(baseLink("d1", digestA))))
        assertEquals(ClaimAnchorResult.None, anchor(noProfile).run("http://n7-none"))
    }

    @Test
    fun aCustomTemplateIsNeverApprovedForTheOwner() = runBlocking<Unit> {
        for (flag in listOf("false", null, "\"true\"", "1")) {
            val api = api(list(IdentityProfileStatus.UNANCHORED, baseLink("d-base", digestA, preApproved = flag)))
            assertEquals(ClaimAnchorResult.None, anchor(api).run("http://n8-$flag"), "pre_approved=$flag")
            assertTrue(api.resolves.isEmpty(), "pre_approved=$flag")
        }
    }

    @Test
    fun aDigestThatIsNotHexIsNeverSentOrGuessed() = runBlocking<Unit> {
        val api = api(list(IdentityProfileStatus.UNANCHORED, baseLink("d-base", "sha256:$digestA", taskId = "BASE_LINK_sha256:$digestA".take(30))))
        assertEquals(ClaimAnchorResult.None, anchor(api).run("http://n9"))
        assertTrue(api.resolves.isEmpty())
        assertNull(ClaimAnchor.preApprovedBaseLink(mapOf("proposed_base_link" to "{not json")))
        assertNull(ClaimAnchor.preApprovedBaseLink(null))
    }

    @Test
    fun noDeferralMeansNoCallAndNoLine() = runBlocking<Unit> {
        val api = api(list(IdentityProfileStatus.UNANCHORED))
        assertEquals(ClaimAnchorResult.None, anchor(api).run("http://n10"))
        val resolved = api(list(IdentityProfileStatus.UNANCHORED, baseLink("d-base", digestA, status = "resolved")))
        assertEquals(ClaimAnchorResult.None, anchor(resolved).run("http://n10"))
        assertTrue(api.resolves.isEmpty() && resolved.resolves.isEmpty())
    }

    @Test
    fun twoMatchingBaseLinksApproveNone() = runBlocking<Unit> {
        val api = api(list(IdentityProfileStatus.UNANCHORED, baseLink("d1", digestA), baseLink("d2", digestB)))
        assertEquals(ClaimAnchorResult.Ambiguous, anchor(api).run("http://n11"))
        assertTrue(api.resolves.isEmpty())
    }

    // csd-case: CSD-147 anchor=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 anchor_result=refused @CSD-083(mode=agent)
    @Test
    fun aRefusalIsNamedByItsReasonId() = runBlocking<Unit> {
        val api = api(pending)
        api.answer = { throw NodeRefusal("wa.base_link_digest_mismatch", null, 400, null) }
        assertEquals(ClaimAnchorResult.Refused("wa.base_link_digest_mismatch"), anchor(api).run("http://n12"))
        assertEquals(1, api.reads, "a refusal is an answer: no re-read")
    }

    // csd-case: CSD-147 anchor_result=refused:identity_amendment_unauthorized @CSD-083(mode=agent)
    // csd-case: CSD-147 anchor_result=refused:amendment_digest_mismatch @CSD-083(mode=agent)
    @Test
    fun theAgentsReasonIdsOnTheHeldLinkAreNamed() = runBlocking<Unit> {
        for ((i, id) in listOf("identity_amendment_unauthorized", "amendment_digest_mismatch").withIndex()) {
            ClaimAnchor.forgetWrittenForTests()
            val api = api(pending)
            api.answer = { throw NodeRefusal(id, null, 403, null) }
            assertEquals(ClaimAnchorResult.Refused(id), anchor(api).run("http://nr$i"))
            assertTrue(ClaimAnchor.reasonKey(id) != null, "$id has a worded line")
        }
    }

    // csd-case: CSD-147 anchor_result=refused:profile_digest_mismatch @CSD-083(mode=agent)
    // csd-case: CSD-147 anchor_result=refused:profile_contested @CSD-083(mode=agent)
    @Test
    fun aProfileThatShowsMismatchOrContestedAfterTheApprovalIsRefusedByItsId() = runBlocking<Unit> {
        for ((st, id) in listOf(IdentityProfileStatus.MISMATCH to "profile_digest_mismatch", IdentityProfileStatus.CONTESTED to "profile_contested")) {
            ClaimAnchor.forgetWrittenForTests()
            val api = api(pending, list(st))
            assertEquals(ClaimAnchorResult.Refused(id), anchor(api).run("http://np-$id"))
            assertEquals(1, api.resolves.size, "approved once, never re-sent")
            assertTrue(ClaimAnchor.reasonKey(id) != null, "$id has a worded line")
        }
    }

    // csd-case: CSD-147 anchor_result=failed @CSD-083(mode=agent)
    @Test
    fun aProfileStillUnanchoredAfterThePollIsNotKnown() = runBlocking<Unit> {
        val api = api(pending, pending)
        assertEquals(ClaimAnchorResult.NotKnown, anchor(api).run("http://nu"))
    }

    @Test
    fun anIdOutsideTheWordedSetHasNoLine() {
        assertNull(ClaimAnchor.reasonKey("wa.something_else"))
        assertNull(ClaimAnchor.reasonKey(null))
    }

    // csd-case: CSD-147 anchor_result=done @CSD-083(mode=agent)
    @Test
    fun theLineNamesTemplateVersionAndShortDigestBeforeTheWriteAndTheWriteSendsThatDigest() = runBlocking<Unit> {
        val api = api(pending, anchored)
        var drawnWhenResolved: String? = null
        var drawn: String? = null
        var drawnDigest: String? = null
        api.onResolve = { drawnWhenResolved = drawn }
        val result = anchor(api).run("http://nd") { l, d -> drawn = l; drawnDigest = d }
        assertEquals("default 3.0 (aaaaaaaa…aaaa)", drawn)
        assertEquals(drawn, drawnWhenResolved, "drawn before the approval is sent")
        assertEquals(ClaimAnchor.label("default", "3.0", digestA), drawn)
        // The full digest handed to the line is the exact one the resolve sent: 64 hex, not the short form.
        assertEquals(digestA, drawnDigest)
        assertEquals(64, drawnDigest!!.length)
        assertEquals(ResolveSubject.BaseLinkDigest(drawnDigest!!), api.resolves.single()[3])
        assertTrue(!drawn!!.contains(digestA), "the short form, never the whole digest")
        // the write names the deferral whose manifest_digest is the one drawn
        assertEquals(listOf<List<Any?>>(listOf("d-base", "approve", "", ResolveSubject.BaseLinkDigest(digestA))), api.resolves)
        assertIs<ClaimAnchorResult.Anchored>(result)
    }

    @Test
    fun nothingIsDrawnWhenNothingIsApproved() = runBlocking<Unit> {
        var drawn: String? = null
        anchor(api(list(IdentityProfileStatus.ANCHORED))).run("http://ne") { l, _ -> drawn = l }
        assertNull(drawn)
    }

    // csd-case: CSD-147 anchor=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 deferrals_seen=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 anchor_result=failed @CSD-083(mode=agent)
    @Test
    fun noAnswerReadsOnceAndNeverResends() = runBlocking<Unit> {
        // still listed after: not anchored
        val still = api(pending)
        still.answer = { throw RuntimeException("timeout") }
        assertEquals(ClaimAnchorResult.StillPending, anchor(still).run("http://n13"))
        assertEquals(2, still.reads)
        assertEquals(1, still.resolves.size, "never re-sent")

        // gone after, and the profile shows anchored: it took
        val gone = api(pending, list(IdentityProfileStatus.UNANCHORED), anchored)
        gone.answer = { throw RuntimeException("dropped") }
        assertEquals(ClaimAnchorResult.Anchored("default", "3.0", digestA), anchor(gone).run("http://n14"))
        assertEquals(1, gone.resolves.size)

        // gone after, profile never anchored (rejected or expired elsewhere): not known
        val rejected = api(pending, list(IdentityProfileStatus.UNANCHORED))
        rejected.answer = { throw NodeRefusal(null, null, 503, null) }
        assertEquals(ClaimAnchorResult.NotKnown, anchor(rejected).run("http://n15"))

        // the re-read fails too: not known
        val blind = Api(listOf({ pending }, { error("down") }))
        blind.answer = { throw RuntimeException("timeout") }
        assertEquals(ClaimAnchorResult.NotKnown, anchor(blind).run("http://n16"))
        assertEquals(1, blind.resolves.size)
    }

    @Test
    fun aCancellationIsRethrownNeverTurnedIntoAnOutcome() = runBlocking<Unit> {
        val onWrite = api(pending)
        onWrite.answer = { throw kotlinx.coroutines.CancellationException("cancelled") }
        assertFailsWith<kotlinx.coroutines.CancellationException> { anchor(onWrite).run("http://n17") }
        val onRead = Api(listOf({ throw kotlinx.coroutines.CancellationException("cancelled") }))
        assertFailsWith<kotlinx.coroutines.CancellationException> { anchor(onRead).run("http://n18") }
    }

    @Test
    fun aListThatCannotBeReadApprovesNothing() = runBlocking<Unit> {
        val api = Api(listOf({ error("401") }))
        assertEquals(ClaimAnchorResult.None, anchor(api).run("http://n19"))
        assertTrue(api.resolves.isEmpty())
        assertIs<ClaimAnchorResult.None>(ClaimAnchorResult.None)
    }

    // ── CIRISClient#410: approved with no screen, at claim if it is there, else on the next owner session ──

    private val opening get() = list(IdentityProfileStatus.UNANCHORED)

    @Test
    fun atTheClaimTheFoldKeepsLookingForADeferralTheAgentOpensLater() = runBlocking<Unit> {
        // The agent opens the deferral at boot, after the claim: two looks find nothing, the third finds it.
        val api = api(opening, opening, pending, anchored)
        val r = ClaimAnchor(api, pollMs = 1, windowMs = 5, lookPollMs = 1).run("http://late", lookForMs = 50)
        assertEquals(ClaimAnchorResult.Anchored("default", "3.0", digestA), r)
        assertEquals(1, api.resolves.size)
    }

    @Test
    fun theLookIsBoundedAndStopsAtOnceWhenThereIsNothingToWaitFor() = runBlocking<Unit> {
        val never = api(opening)
        assertEquals(ClaimAnchorResult.None, ClaimAnchor(never, pollMs = 1, windowMs = 5, lookPollMs = 1).run("http://never", lookForMs = 10))
        assertTrue(never.reads in 2..12, "looked again within the window, and stopped: ${never.reads}")
        // Anchored already, or a custom template's base link is listed: one read, no waiting.
        val done = api(anchored)
        ClaimAnchor(done, pollMs = 1, windowMs = 5, lookPollMs = 1).run("http://done", lookForMs = 10_000)
        assertEquals(1, done.reads)
        val custom = api(list(IdentityProfileStatus.UNANCHORED, baseLink("d-custom", digestB, preApproved = "false")))
        assertEquals(ClaimAnchorResult.None, ClaimAnchor(custom, pollMs = 1, windowMs = 5, lookPollMs = 1).run("http://custom", lookForMs = 10_000))
        assertEquals(1, custom.reads)
        assertTrue(custom.resolves.isEmpty(), "a custom template stays a Wise Authority review")
    }

    @Test
    fun theNextOwnerSessionApprovesItSilentlyOncePerNodeAndDigest() = runBlocking<Unit> {
        // A node already past the wizard, whose claim saw no deferral (Eric's phone and laptop).
        val api = api(pending, anchored)
        val fold = BaseLinkFold(anchor(api))
        assertEquals(ClaimAnchorResult.Anchored("default", "3.0", digestA), fold.onOwnerSession("http://phone"))
        assertEquals(ClaimAnchorResult.None, fold.onOwnerSession("http://phone"), "the next session finds it anchored")
        // A refused approval is not tried again on the next session for the same digest.
        val refused = api(pending)
        refused.answer = { throw NodeRefusal("wa.base_link_digest_mismatch", "no", 409) }
        val f2 = BaseLinkFold(anchor(refused))
        f2.onOwnerSession("http://laptop")
        assertEquals(ClaimAnchorResult.AlreadyRan, f2.onOwnerSession("http://laptop"))
        assertEquals(1, refused.resolves.size, "at most once per node and digest")
    }

    @Test
    fun thePersonsDeferralsListNeverShowsAShippedTemplatesBaseLink() {
        val shipped = baseLink("d-shipped", digestA)
        val custom = baseLink("d-custom", digestB, preApproved = "false")
        val other = baseLink("d-other", digestA, taskId = "TASK_1")
        assertEquals(listOf("d-custom", "d-other"), ClaimAnchor.shown(listOf(shipped, custom, other)).map { it.deferralId })
        // Resolved, it is history like any other row.
        assertEquals(1, ClaimAnchor.shown(listOf(baseLink("d-done", digestA, status = "resolved"))).size)
    }
}
