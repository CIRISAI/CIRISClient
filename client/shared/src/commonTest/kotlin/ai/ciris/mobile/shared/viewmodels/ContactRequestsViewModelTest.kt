package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.ContactRequestsApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.acceptKeyOf
import ai.ciris.mobile.shared.models.federation.AddContactResponse
import ai.ciris.mobile.shared.models.federation.ContactRequest
import ai.ciris.mobile.shared.models.federation.ContactRequestIgnoreAnswer
import ai.ciris.mobile.shared.models.federation.ContactRequestList
import ai.ciris.mobile.shared.models.federation.RequestRoute
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun req(id: String, by: String = "ada-1234", at: String = "2026-10-25T10:00:00Z", label: String? = null) =
    ContactRequest(
        grantAttestationId = id, requesterKeyId = by, requesterLabel = label, requestedAt = at,
        accept = RequestRoute("POST", "/v1/contacts", buildJsonObject { put("key_id", JsonPrimitive(by)) }),
        ignore = RequestRoute("POST", "/v1/contacts/requests/$id/ignore"),
    )

/** The owner's node: answers what it is told to and records every call, with the node it went to. */
private class FakeRequests(
    var requests: List<ContactRequest> = listOf(req("g1")),
    var ignored: List<ContactRequest> = emptyList(),
    var readError: Exception? = null,
    var answerError: NodeRefusal? = null,
    var acceptReason: String? = null,
    /** How many the device says wait, where that is more than it sends. */
    var total: Int? = null,
) : ContactRequestsApi {
    val calls = mutableListOf<String>()
    var reads = 0
    var unproven: List<ai.ciris.mobile.shared.models.federation.InboxInvite> = emptyList()
    /** When set, the invitations are out until this completes. */
    var invitationsGate: CompletableDeferred<Unit>? = null
    override suspend fun unproven(nodeUrl: String): List<ai.ciris.mobile.shared.models.federation.InboxInvite> { invitationsGate?.await(); return unproven }
    /** When set, a read is out until this completes, and answers what was listed when it was asked. */
    var readGate: CompletableDeferred<Unit>? = null
    /** When set, an Ignore is out until this completes. */
    var ignoreGate: CompletableDeferred<Unit>? = null
    override suspend fun list(nodeUrl: String): ContactRequestList {
        reads++
        readError?.let { throw it }
        val listed = ContactRequestList(requests, total ?: requests.size, ignored)
        readGate?.await()
        return listed
    }
    override suspend fun accept(nodeUrl: String, request: ContactRequest): AddContactResponse {
        calls += "accept ${acceptKeyOf(request)} @$nodeUrl"
        answerError?.let { throw it }
        if (acceptReason == null) requests = requests.filterNot { it.grantAttestationId == request.grantAttestationId }
        return AddContactResponse(keyId = request.requesterKeyId, reasonId = acceptReason)
    }
    override suspend fun ignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer {
        calls += "ignore $grantAttestationId @$nodeUrl"
        ignoreGate?.await()
        answerError?.let { throw it }
        val r = requests.first { it.grantAttestationId == grantAttestationId }
        requests = requests - r; ignored = ignored + r.copy(ignoreId = "ig-$grantAttestationId")
        return ContactRequestIgnoreAnswer("ignored", grantAttestationId, ignoreId = "ig-$grantAttestationId")
    }
    override suspend fun unignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer {
        calls += "unignore $grantAttestationId @$nodeUrl"
        answerError?.let { throw it }
        val r = ignored.first { it.grantAttestationId == grantAttestationId }
        ignored = ignored - r; requests = requests + r.copy(ignoreId = null)
        return ContactRequestIgnoreAnswer("pending", grantAttestationId, withdrawalId = "w-$grantAttestationId")
    }
}

class ContactRequestsViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private val node = "http://node.test:4243"
    private var accepted = 0
    private val ticks = Channel<Unit>(Channel.UNLIMITED)

    private fun vm(api: FakeRequests) = ContactRequestsViewModel(
        api, nodeUrl = { node }, onAccepted = { accepted++ }, wait = { ticks.receive() },
    ).also { made += it }

    private fun loaded(api: FakeRequests) = vm(api).also { it.load() }

    // ── the read ─────────────────────────────────────────────────────────────

    @Test
    // csd-case: CSD-109 requests=ok
    // csd-case: CSD-109 requests.kind=listed
    fun requests_are_read_newest_first() {
        val api = FakeRequests(listOf(req("old", at = "2026-10-20T00:00:00Z"), req("new", at = "2026-10-25T00:00:00Z")))
        val read = assertIs<ContactRequestsRead.Loaded>(loaded(api).read.value)
        assertEquals(listOf("new", "old"), read.requests.map { it.grantAttestationId })
    }

    /** Eric, 2026-12-30: "no freezing just a number and some options to address". */
    @Test
    fun manyAreANumberAndAFewRowsHoweverManyWait() {
        fun day(n: Int) = "2026-12-${(n % 28 + 1).toString().padStart(2, '0')}T10:00:${(n % 60).toString().padStart(2, '0')}Z"
        val all = (0 until 1_000).map { req("g$it", by = "k$it", at = day(it)) }
        val api = FakeRequests(requests = all, ignored = (0 until 500).map { req("i$it", by = "j$it", at = day(it)) }, total = 250_000)
        var counted = -1
        val vm = ContactRequestsViewModel(api, nodeUrl = { node }, wait = { ticks.receive() }, onListed = { _, _, n -> counted = n }).also { made += it }
        vm.startPolling()
        val read = assertIs<ContactRequestsRead.Loaded>(vm.read.value)
        assertEquals(250_000, read.total, "the device's number, not the length of what it sent")
        assertEquals(250_000, counted)
        assertEquals(ContactRequestsViewModel.KEEP, read.requests.size, "what the page keeps has an upper bound")
        assertEquals(all.maxOf { it.requestedAt!! }, read.requests.first().requestedAt, "and it is the newest")
        assertEquals(500, read.ignoredTotal); assertEquals(ContactRequestsViewModel.KEEP, read.ignored.size)
        assertEquals(ContactRequestsViewModel.SHOWN, vm.shown.value)
        vm.showMore()
        assertEquals(ContactRequestsViewModel.SHOWN + ContactRequestsViewModel.MORE, vm.shown.value)
        repeat(100) { vm.showMore(); vm.showMoreIgnored() }
        assertEquals(ContactRequestsViewModel.KEEP, vm.shown.value, "never more rows than are kept")
        assertEquals(ContactRequestsViewModel.KEEP, vm.ignoredShown.value)
        vm.stopPolling(); vm.startPolling()
        assertEquals(ContactRequestsViewModel.SHOWN, vm.shown.value, "another visit begins with the few")
    }

    @Test
    fun aDeviceThatSaysNoNumberIsCountedByWhatItSent() {
        val api = FakeRequests(requests = listOf(req("a"), req("b")), total = 0)
        assertEquals(2, assertIs<ContactRequestsRead.Loaded>(loaded(api).read.value).total)
    }

    @Test
    fun whoAsksToConnectDoesNotWaitForTheInvitations() {
        val out = CompletableDeferred<Unit>()
        val api = FakeRequests().apply {
            invitationsGate = out
            unproven = listOf(ai.ciris.mobile.shared.models.federation.InboxInvite(proposalId = "p1", isPairRoom = true))
        }
        val told = mutableListOf<Pair<Int, Int>>()
        val vm = ContactRequestsViewModel(api, nodeUrl = { node }, wait = { ticks.receive() }, onListed = { r, i, _ -> told += r.size to i.size }).also { made += it }
        vm.startPolling()
        assertEquals(1, assertIs<ContactRequestsRead.Loaded>(vm.read.value).requests.size)
        assertTrue(told.isEmpty(), "what is not known yet is not told as none: $told")
        out.complete(Unit)
        assertEquals(1, vm.unproven.value.size)
        assertEquals(listOf(1 to 1), told)
    }

    /** The request came to the device after the page had asked: the next read brings it, with nobody pressing anything. */
    @Test
    fun aFirstAnswerWithNobodyInItIsAskedAgain() {
        val api = FakeRequests(requests = emptyList())
        val vm = vm(api).also { it.startPolling() }
        assertEquals(emptyList(), assertIs<ContactRequestsRead.Loaded>(vm.read.value).requests)
        api.requests = listOf(req("g1"))
        ticks.trySend(Unit)
        assertEquals(listOf("g1"), assertIs<ContactRequestsRead.Loaded>(vm.read.value).requests.map { it.grantAttestationId })
    }

    @Test
    // csd-case: CSD-109 requests.kind=not_served
    fun a_bare_404_is_a_node_without_requests_never_none() {
        val vm = loaded(FakeRequests(readError = NodeRefusal(null, "Not Found", 404)))
        assertEquals(ContactRequestsRead.NotOnThisNode, vm.read.value)
    }

    @Test
    fun a_06_node_that_does_not_serve_requests_draws_nothing() {
        // CIRISServer 0.6, persist 62: the consent read is not there yet.
        val body = """{"error":"contacts.awaits_persist: the 0.5 consent-grant read (PersistLens) is not in persist 62","reason_id":"contacts.store_unavailable"}"""
        val vm = loaded(FakeRequests(readError = NodeRefusal.fromBody(503, body)))
        assertEquals(ContactRequestsRead.NotOnThisNode, vm.read.value)
    }

    @Test
    fun a_store_fault_without_the_token_is_still_a_failure() {
        val body = """{"error":"The node could not read its contact records.","reason_id":"contacts.store_unavailable"}"""
        val vm = loaded(FakeRequests(readError = NodeRefusal.fromBody(503, body)))
        assertIs<ContactRequestsRead.Failed>(vm.read.value)
    }

    @Test
    // csd-case: CSD-109 requests.kind=refused
    fun a_refusal_with_an_id_is_a_failure_not_an_old_node() {
        val vm = loaded(FakeRequests(readError = NodeRefusal("auth.owner_session_required", "owner only", 403)))
        val failed = assertIs<ContactRequestsRead.Failed>(vm.read.value)
        assertEquals("auth.owner_session_required", failed.refusal?.reasonId)
    }

    @Test
    // csd-case: CSD-109 requests=failed
    fun a_first_read_without_an_answer_is_a_failed_read_and_keeps_nothing_that_was_thrown() {
        val vm = loaded(FakeRequests(readError = IllegalStateException("connection reset")))
        assertEquals(ContactRequestsRead.Failed(null, null), vm.read.value)
    }

    @Test
    fun a_failed_poll_keeps_the_rows_it_has() {
        val api = FakeRequests()
        val vm = loaded(api)
        api.readError = NodeRefusal(null, "socket closed", 0)
        vm.load()
        val read = assertIs<ContactRequestsRead.Loaded>(vm.read.value)
        assertEquals(listOf("g1"), read.requests.map { it.grantAttestationId })
    }

    // ── accept ───────────────────────────────────────────────────────────────

    @Test
    fun accept_sends_nothing_until_the_confirm() {
        val api = FakeRequests()
        val vm = loaded(api)
        vm.requestAccept(req("g1"))
        assertTrue(api.calls.isEmpty(), "an accept was sent before its confirm: ${api.calls}")
        vm.cancelConfirm()
        assertTrue(api.calls.isEmpty())
        assertNull(vm.confirming.value)
    }

    @Test
    // csd-case: CSD-109 accept=done:added
    // csd-case: CSD-109 result=accepted
    fun a_confirmed_accept_adds_the_requester_at_the_node_and_rereads() {
        val api = FakeRequests()
        val vm = loaded(api)
        vm.requestAccept(req("g1"))
        vm.confirmAccept()
        assertEquals(listOf("accept ada-1234 @$node"), api.calls)
        assertEquals(ContactRequestNotice.ACCEPTED, vm.notice.value)
        assertEquals(1, accepted, "People's own list must re-read after an accept")
        assertTrue(assertIs<ContactRequestsRead.Loaded>(vm.read.value).requests.isEmpty())
    }

    @Test
    // csd-case: CSD-109 accept=done:held
    // csd-case: CSD-109 result=held
    fun an_accept_answered_with_a_reason_id_is_pending_not_contacts() {
        val api = FakeRequests(acceptReason = "contacts.awaiting_key_body")
        val vm = loaded(api)
        vm.requestAccept(req("g1"))
        vm.confirmAccept()
        assertEquals(ContactRequestNotice.ACCEPT_PENDING, vm.notice.value)
        assertEquals(0, accepted)
    }

    // ── ignore / un-ignore ───────────────────────────────────────────────────

    @Test
    // csd-case: CSD-109 ignore=done
    // csd-case: CSD-109 result=ignored
    fun ignore_is_one_tap_and_moves_the_row_to_ignored() {
        val api = FakeRequests()
        val vm = loaded(api)
        vm.ignore(req("g1"))
        assertEquals(listOf("ignore g1 @$node"), api.calls)
        assertEquals(ContactRequestNotice.IGNORED, vm.notice.value)
        val read = assertIs<ContactRequestsRead.Loaded>(vm.read.value)
        assertTrue(read.requests.isEmpty())
        assertEquals(listOf("g1"), read.ignored.map { it.grantAttestationId })
    }

    @Test
    // csd-case: CSD-109 unignore=done
    // csd-case: CSD-109 result=unignored
    fun unignore_puts_it_back() {
        val api = FakeRequests(requests = emptyList(), ignored = listOf(req("g1").copy(ignoreId = "ig-g1")))
        val vm = loaded(api)
        vm.unignore(req("g1"))
        assertEquals(ContactRequestNotice.UNIGNORED, vm.notice.value)
        assertEquals(listOf("g1"), assertIs<ContactRequestsRead.Loaded>(vm.read.value).requests.map { it.grantAttestationId })
    }

    @Test
    // csd-case: CSD-109 ignore=refused
    // csd-case: CSD-109 result=ignore_refused
    fun a_refused_answer_is_shown_by_id_and_rereads() {
        val api = FakeRequests(answerError = NodeRefusal("contacts.request_not_found", "not a pending request", 404))
        val vm = loaded(api)
        val before = api.reads
        vm.ignore(req("g1"))
        assertEquals("contacts.request_not_found", vm.refusal.value?.reasonId)
        assertTrue(api.reads > before, "a refused answer must re-read the list")
    }

    @Test
    // csd-case: CSD-109 accept=refused
    // csd-case: CSD-109 result=accept_refused
    fun a_refused_accept_makes_nobody_a_contact() {
        val api = FakeRequests(answerError = NodeRefusal("contacts.request_not_found", "not a pending request", 404))
        val vm = loaded(api)
        val before = api.reads
        vm.requestAccept(req("g1"))
        vm.confirmAccept()
        assertEquals("contacts.request_not_found", vm.refusal.value?.reasonId)
        assertNull(vm.notice.value)
        assertEquals(0, accepted)
        assertTrue(api.reads > before, "a refused answer must re-read the list")
    }

    @Test
    // csd-case: CSD-109 unignore=refused
    // csd-case: CSD-109 result=unignore_refused
    fun a_refused_unignore_leaves_the_request_with_the_ignored_ones() {
        val api = FakeRequests(
            requests = emptyList(), ignored = listOf(req("g1").copy(ignoreId = "ig-g1")),
            answerError = NodeRefusal("contacts.request_not_ignored", "not ignored", 409),
        )
        val vm = loaded(api)
        vm.unignore(req("g1"))
        assertEquals("contacts.request_not_ignored", vm.refusal.value?.reasonId)
        assertNull(vm.notice.value)
        assertEquals(listOf("g1"), assertIs<ContactRequestsRead.Loaded>(vm.read.value).ignored.map { it.grantAttestationId })
    }

    @Test
    fun a_delegate_refusal_keeps_the_row() {
        val api = FakeRequests(answerError = NodeRefusal("contacts.delegate_may_not_answer", "delegate", 403))
        val vm = loaded(api)
        vm.ignore(req("g1"))
        assertEquals("contacts.delegate_may_not_answer", vm.refusal.value?.reasonId)
        assertEquals(listOf("g1"), assertIs<ContactRequestsRead.Loaded>(vm.read.value).requests.map { it.grantAttestationId })
    }

    // ── polling ──────────────────────────────────────────────────────────────

    @Test
    fun polling_reads_on_each_tick_and_stops_when_the_screen_leaves() = runTest {
        val api = FakeRequests()
        val vm = vm(api)
        vm.startPolling()
        assertEquals(1, api.reads, "polling reads at once")
        ticks.send(Unit); ticks.send(Unit)
        assertEquals(3, api.reads)
        vm.startPolling()
        assertEquals(3, api.reads, "a second start must not run a second loop")
        vm.stopPolling()
        ticks.send(Unit)
        assertEquals(3, api.reads, "a stopped poll read again")
    }

    @Test
    fun the_session_ending_stops_polling_and_forgets_the_rows() = runTest {
        val api = FakeRequests()
        val vm = vm(api)
        vm.startPolling()
        vm.clearSessionState()
        ticks.send(Unit)
        assertEquals(1, api.reads)
        assertEquals(ContactRequestsRead.NotAsked, vm.read.value)
    }

    @Test
    fun a_node_change_keeps_a_shown_screen_polling() = runTest {
        val api = FakeRequests()
        val vm = vm(api)
        vm.startPolling()
        vm.nodeChanged()
        assertEquals(2, api.reads, "the new node is read at once")
        assertIs<ContactRequestsRead.Loaded>(vm.read.value)
    }

    // ── People opened again is a visit of its own (CIRISClient#701) ──────────

    @Test
    fun nothing_of_the_last_visit_is_drawn_when_people_opens_again() = runTest {
        val api = FakeRequests()
        val vm = vm(api)
        vm.startPolling()
        api.answerError = NodeRefusal("contacts.request_not_found", "gone", 404)
        vm.ignore(req("g1"))
        assertEquals("contacts.request_not_found", vm.refusal.value?.reasonId)
        vm.stopPolling()
        api.readGate = CompletableDeferred()
        vm.startPolling()
        assertNull(vm.refusal.value, "what the last visit was told")
        assertEquals(ContactRequestsRead.Loading, vm.read.value, "its rows, before the device has answered this one")
        api.readGate!!.complete(Unit)
        assertIs<ContactRequestsRead.Loaded>(vm.read.value)

        vm.requestAccept(req("g1"))
        vm.stopPolling()
        vm.startPolling()
        assertNull(vm.confirming.value, "nor its open question")
    }

    @Test
    fun an_answer_that_lands_in_a_later_visit_is_not_said_there_and_the_list_shows_it() = runTest {
        val api = FakeRequests()
        val vm = vm(api)
        vm.startPolling()
        val out = CompletableDeferred<Unit>()
        api.ignoreGate = out
        vm.ignore(req("g1"))
        vm.stopPolling()
        vm.startPolling()
        assertTrue(vm.busy.value, "it is still out, so no other answer is taken meanwhile")
        out.complete(Unit)
        assertNull(vm.notice.value, "it is about a press of the visit before")
        assertEquals(listOf("g1"), assertIs<ContactRequestsRead.Loaded>(vm.read.value).ignored.map { it.grantAttestationId })
        assertEquals(1, api.calls.size, "and it was sent once: ${api.calls}")
        assertFalse(vm.busy.value)
    }

    @Test
    fun an_older_read_never_lands_over_a_newer_one() {
        val api = FakeRequests()
        val vm = loaded(api)
        val slow = CompletableDeferred<Unit>()
        api.readGate = slow
        vm.load()
        api.readGate = null
        vm.ignore(req("g1"))
        slow.complete(Unit)
        assertTrue(assertIs<ContactRequestsRead.Loaded>(vm.read.value).requests.isEmpty(), "what was listed before the Ignore is not drawn over what is listed after it")
    }

    // ── the accept route ─────────────────────────────────────────────────────

    @Test
    fun only_post_v1_contacts_is_an_accept_route() {
        assertEquals("ada-1234", acceptKeyOf(req("g1")))
        val elsewhere = req("g1").copy(accept = RequestRoute("POST", "/v1/federation/peering", null))
        assertNull(acceptKeyOf(elsewhere), "an accept naming another route must not be sent")
        val wrongVerb = req("g1").copy(accept = RequestRoute("DELETE", "/v1/contacts", null))
        assertNull(acceptKeyOf(wrongVerb))
        val noBody = req("g1").copy(accept = RequestRoute("POST", "/v1/contacts", null))
        assertEquals("ada-1234", acceptKeyOf(noBody), "without a body, the requester is the key")
    }
}
