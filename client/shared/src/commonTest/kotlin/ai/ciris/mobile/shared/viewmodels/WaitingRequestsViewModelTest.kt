package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.ContactRequestsApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.approvals.ApprovalNotificationSink
import ai.ciris.mobile.shared.approvals.ApprovalNotifier
import ai.ciris.mobile.shared.approvals.InMemoryNotifiedApprovalStore
import ai.ciris.mobile.shared.models.federation.ContactRequest
import ai.ciris.mobile.shared.models.federation.ContactRequestIgnoreAnswer
import ai.ciris.mobile.shared.models.federation.ContactRequestList
import ai.ciris.mobile.shared.models.federation.InboxInvite
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Who wants to connect is known on every page, and told once (CSD-109 section 2.2). */
class WaitingRequestsViewModelTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private fun asks(id: String, at: String = "2026-12-26T10:00:00Z", label: String? = null) = ContactRequest(grantAttestationId = id, requesterKeyId = "k-$id", requesterLabel = label, requestedAt = at)

    private class Node(var requests: List<ContactRequest> = emptyList(), var ignored: List<ContactRequest> = emptyList(), var unproven: List<InboxInvite> = emptyList(), var total: Int? = null) : ContactRequestsApi {
        var no: Exception? = null
        var gate: CompletableDeferred<Unit>? = null
        var reads = 0
        override suspend fun list(nodeUrl: String): ContactRequestList {
            reads++; no?.let { throw it }
            val listed = ContactRequestList(requests, total ?: requests.size, ignored)
            gate?.await()
            return listed
        }
        var invitationsGate: CompletableDeferred<Unit>? = null
        override suspend fun unproven(nodeUrl: String): List<InboxInvite> { invitationsGate?.await(); return unproven }
        override suspend fun accept(nodeUrl: String, request: ContactRequest) = throw UnsupportedOperationException()
        override suspend fun ignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer = throw UnsupportedOperationException()
        override suspend fun unignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer = throw UnsupportedOperationException()
    }

    /** What the device keeps, over any number of starts of the app. */
    private class Device {
        val told = InMemoryNotifiedApprovalStore()
        val away = InMemoryNotifiedApprovalStore()
        val shown = mutableListOf<String>()
        var takenBack = 0
        var front = false
        var allowed = true
        /** The person's setting for requests, which the device keeps (CSD-155): "Off" is false. */
        var requestsShown = true
        val sink = object : ApprovalNotificationSink {
            override fun hasPermission() = allowed
            override suspend fun requestPermission() = error("nobody is asked")
            override fun show(id: String, title: String, body: String) { shown += "$id | $title | $body" }
        }
    }

    private val ticks = Channel<Unit>(Channel.UNLIMITED)
    private fun app(node: Node, on: Device = Device()) = WaitingRequestsViewModel(
        node, { "http://node.test" }, PutAway(on.away), ApprovalNotifier(on.sink, on.told, burstThreshold = 0, summaryId = WaitingRequestsViewModel.NOTIFICATION_ID),
        inFront = { on.front }, takeBack = { on.takenBack++ }, shows = { on.requestsShown }, wait = { ticks.receive() },
    ).also { made += it }

    /** What the line would say: those not put away. */
    private fun WaitingRequestsViewModel.toSay() = waiting.value.filter { it.id !in putAway.ids.value!! }.map { it.id }

    @Test
    fun eachIsToldOnceAlsoAfterARestartAndNeverByName() = runTest {
        val node = Node(listOf(asks("a", label = "Cleo"))); val on = Device()
        val first = app(node, on); first.start()
        assertEquals(1, on.shown.size, "${on.shown}")
        repeat(3) { ticks.send(Unit) }
        assertEquals(4, node.reads); assertEquals(1, on.shown.size, "read again, and not told again")
        first.stop()
        app(node, on).start()
        assertEquals(1, on.shown.size, "a restart tells nothing again")
        node.requests += asks("b", at = "2026-12-26T11:00:00Z")
        ticks.send(Unit)
        assertEquals(2, on.shown.size)
        assertTrue(on.shown.all { it.startsWith(WaitingRequestsViewModel.NOTIFICATION_ID) }, "one place for all of them")
        assertTrue(on.shown.none { "Cleo" in it }, "a stranger's name on a locked screen: ${on.shown}")
    }

    /** CSD-155: requests set to "Off" are counted in the app and shown nowhere else, and are not told later when that is changed. */
    @Test
    fun whereRequestsAreOffTheyCountAndAreNotToldNorLater() = runTest {
        val node = Node(listOf(asks("a"))); val on = Device().apply { requestsShown = false }
        val vm = app(node, on); vm.start()
        assertEquals(1, vm.count.value)
        assertTrue(on.shown.isEmpty(), "${on.shown}")
        on.requestsShown = true
        ticks.send(Unit)
        assertTrue(on.shown.isEmpty(), "what came while it was off is old")
        node.requests += asks("b", at = "2026-12-26T11:00:00Z")
        ticks.send(Unit)
        assertEquals(1, on.shown.size)
    }

    /** CSD-155: the device said somebody asks, so the list is read at once and not at the next turn. */
    @Test
    fun toldByTheDeviceThatSomebodyAsksItReadsAtOnce() = runTest {
        val node = Node(); val on = Device()
        val vm = app(node, on)
        vm.readNow()
        assertEquals(0, node.reads, "nobody is signed in: nothing is read")
        vm.start()
        assertEquals(1, node.reads)
        node.requests += asks("a")
        vm.readNow()
        assertEquals(2, node.reads); assertEquals(1, vm.count.value); assertEquals(1, on.shown.size)
    }

    /** Eric, 2026-12-30: requests are "the one surface for spam", so "no freezing just a number". */
    @Test
    fun aFloodIsOneNumberAndOneNotificationUntilThePersonHasLooked() = runTest {
        fun flood(from: Int, n: Int) = (from until from + n).map { asks("s$it", at = "2026-12-27T10:${(it / 60 % 60).toString().padStart(2, '0')}:${(it % 60).toString().padStart(2, '0')}Z") }
        val node = Node(flood(0, 1_000), total = 400_000); val on = Device()
        val vm = app(node, on); vm.start()
        assertEquals(400_000, vm.count.value, "the device's number")
        assertEquals(ContactRequestsViewModel.KEEP, vm.waiting.value.size, "what is kept has an upper bound")
        assertEquals(1, on.shown.size, "${on.shown}")
        repeat(5) { round -> node.requests = flood(1_000 * (round + 1), 1_000); node.total = 400_000 + 1_000 * (round + 1); ticks.send(Unit) }
        assertEquals(405_000, vm.count.value)
        assertEquals(1, on.shown.size, "more of them while the notification stands: not sent again")
        assertTrue(on.told.load().size <= 300 + ContactRequestsViewModel.KEEP, "what is remembered as told has an upper bound: ${on.told.load().size}")
        on.front = true; ticks.send(Unit)
        on.front = false; node.requests = flood(9_000, 10); ticks.send(Unit)
        assertEquals(2, on.shown.size, "the person has looked since, so what comes after that is told once more")
    }

    @Test
    fun oneThenSeveralIsSaidOnceMoreAndThenNoMore() = runTest {
        val node = Node(listOf(asks("a"))); val on = Device()
        app(node, on).start()
        node.requests += asks("b", at = "2026-12-26T11:00:00Z"); ticks.send(Unit)
        assertEquals(2, on.shown.size, "it said one, and now says several: ${on.shown}")
        node.requests += asks("c", at = "2026-12-26T12:00:00Z"); ticks.send(Unit)
        node.requests += asks("d", at = "2026-12-26T13:00:00Z"); ticks.send(Unit)
        assertEquals(2, on.shown.size, "several is several: ${on.shown}")
    }

    @Test
    fun whoIsLookingAtTheAppIsToldByTheAppAndNotLaterByTheSystem() = runTest {
        val node = Node(listOf(asks("a"))); val on = Device().apply { front = true }
        val vm = app(node, on); vm.start()
        assertEquals(listOf("a"), vm.toSay()); assertEquals(1, vm.waiting.value.size)
        on.front = false; ticks.send(Unit)
        assertEquals(emptyList(), on.shown)
    }

    @Test
    fun whereNotificationsAreNotAllowedItIsToldOnceTheyAre() = runTest {
        val node = Node(listOf(asks("a"))); val on = Device().apply { allowed = false }
        app(node, on).start()
        assertEquals(emptyList(), on.shown)
        on.allowed = true; ticks.send(Unit)
        assertEquals(1, on.shown.size)
    }

    @Test
    fun putAwayItStaysAwayAndStillCounts() = runTest {
        val node = Node(listOf(asks("a"), asks("b", at = "2026-12-26T09:00:00Z"))); val on = Device().apply { front = true }
        val vm = app(node, on); vm.start()
        assertEquals(listOf("a", "b"), vm.toSay(), "the newest first")
        vm.seen(vm.waiting.value)
        assertEquals(emptyList(), vm.toSay()); assertEquals(2, vm.waiting.value.size)
        val again = app(node, on); again.start()
        assertEquals(emptyList(), again.toSay(), "a restart brings no line back"); assertEquals(2, again.waiting.value.size)
        node.requests += asks("c"); ticks.send(Unit); ticks.send(Unit)
        assertEquals(listOf("c"), again.toSay(), "another one is said")
    }

    @Test
    fun whomThePersonIgnoredIsNeitherCountedNorTold() = runTest {
        val node = Node(ignored = listOf(asks("a"))); val on = Device()
        val vm = app(node, on); vm.start()
        assertEquals(emptyList(), vm.waiting.value); assertEquals(emptyList(), on.shown)
    }

    /** The device leaves out whoever is blocked, and lists the same request again after an unblock. */
    @Test
    fun whoeverIsUnblockedIsCountedAgainAndNotToldAgain() = runTest {
        val node = Node(listOf(asks("a"))); val on = Device()
        val vm = app(node, on); vm.start(); vm.seen(vm.waiting.value)
        node.requests = emptyList(); ticks.send(Unit)
        assertEquals(emptyList(), vm.waiting.value); assertEquals(1, on.takenBack, "nobody waits: the notification is taken back")
        node.requests = listOf(asks("a")); ticks.send(Unit)
        assertEquals(1, vm.waiting.value.size); assertEquals(emptyList(), vm.toSay()); assertEquals(1, on.shown.size)
    }

    @Test
    fun aReadThatFailsKeepsWhatWasKnownAndADeviceWithoutTheRouteHasNone() = runTest {
        val node = Node(listOf(asks("a"))); val vm = app(node); vm.start()
        for (no in listOf(IllegalStateException("reset"), NodeRefusal("contacts.store_unavailable", null, 503))) {
            node.no = no; ticks.send(Unit)
            assertEquals(1, vm.waiting.value.size, "$no")
        }
        node.no = NodeRefusal(null, null, 404); ticks.send(Unit)
        assertEquals(0, vm.waiting.value.size)
    }

    @Test
    fun whoAsksIsCountedBeforeTheInvitationsAreAnsweredAndToldOnce() = runTest {
        val node = Node(listOf(asks("a")), unproven = listOf(InboxInvite(proposalId = "room", isPairRoom = true, claimsToBe = "k-anna")))
        val on = Device(); node.invitationsGate = CompletableDeferred()
        val vm = app(node, on); vm.start()
        assertEquals(1, vm.waiting.value.size); assertEquals(0, on.shown.size)
        node.invitationsGate!!.complete(Unit)
        assertEquals(2, vm.waiting.value.size); assertEquals(1, on.shown.size, "${on.shown}")
    }

    /** People reads for itself: what it was told is newer than an answer still on its way here. */
    @Test
    fun whatIsAnsweredOnPeopleIsGoneHereAtOnce() = runTest {
        val node = Node(listOf(asks("a"), asks("b"))); val vm = app(node); vm.start()
        node.gate = CompletableDeferred(); ticks.send(Unit)
        vm.observed(listOf(asks("b")), emptyList())
        assertEquals(listOf("b"), vm.waiting.value.map { it.id })
        node.gate!!.complete(Unit)
        assertEquals(listOf("b"), vm.waiting.value.map { it.id }, "the older answer brought it back")
    }

    @Test
    fun anUnprovenInvitationWaitsTooAndANewOneIntoTheSameRoomIsAnother() = runTest {
        fun invited(at: String) = InboxInvite(proposalId = "room", isPairRoom = true, inviterProven = null, claimsToBe = "k-anna", proposedAt = at)
        val node = Node(unproven = listOf(invited("2026-12-26T10:00:00Z"))); val vm = app(node); vm.start()
        assertEquals(listOf<String?>(null), vm.waiting.value.map { it.claimed }, "whom it names is not said")
        vm.seen(vm.waiting.value); assertEquals(0, vm.toSay().size)
        node.unproven = listOf(invited("2026-12-26T12:00:00Z")); ticks.send(Unit)
        assertEquals(1, vm.toSay().size)
    }

    @Test
    fun signedOutNothingStays() = runTest {
        val node = Node(listOf(asks("a"))); val vm = app(node); vm.start(); val reads = node.reads
        vm.stop(); ticks.send(Unit)
        assertEquals(emptyList(), vm.waiting.value); assertEquals(reads, node.reads)
        vm.start(); assertEquals(1, vm.waiting.value.size)
        node.requests = emptyList(); vm.nodeChanged()
        assertEquals(emptyList(), vm.waiting.value, "another device has its own")
    }
}
