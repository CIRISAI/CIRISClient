package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.ContactRequestsApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.AddContactResponse
import ai.ciris.mobile.shared.models.federation.ContactRequest
import ai.ciris.mobile.shared.models.federation.ContactRequestIgnoreAnswer
import ai.ciris.mobile.shared.models.federation.ContactRequestList
import ai.ciris.mobile.shared.models.federation.ContactRequestsForAll
import ai.ciris.mobile.shared.models.federation.WhoMayAsk
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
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
 * A device that names `contacts:requests_paged`, as CIRISServer's `tests/contact_requests_flood.rs` drives the real one:
 * it keeps every request in the order it came, sends a page of them with the true numbers, puts away all up to a
 * cursor, brings those back, and takes none for now.
 */
private class ManyDevice(count: Int) : ContactRequestsApi {
    /** In the order they came: the last is the newest. The date each states is of its sender's making. */
    private var arrived = (1..count).map(::asked)
    private var awayTogether = emptySet<String>()
    private var awayAlone = emptySet<String>()
    var who = WhoMayAsk.ANYONE
    val calls = mutableListOf<String>()
    var fail: Exception? = null

    private fun asked(n: Int) = ContactRequest(
        grantAttestationId = "g$n", requesterKeyId = "k$n", cursor = n.toString(),
        requestedAt = "2026-12-${(n * 7 % 28 + 1).toString().padStart(2, '0')}T10:00:00Z",
    )

    fun arrives() { arrived = arrived + asked(arrived.size + 1) }

    private fun away(r: ContactRequest) = r.grantAttestationId in awayTogether || r.grantAttestationId in awayAlone
    private val waiting get() = if (who == WhoMayAsk.NOBODY) emptyList() else arrived.filterNot(::away).reversed()
    private val ignored get() = arrived.filter(::away).reversed()

    override suspend fun list(nodeUrl: String): ContactRequestList = error("a device with pages is asked for a page")

    override suspend fun page(nodeUrl: String, limit: Int, ignored: Boolean): ContactRequestList {
        calls += "page limit=$limit" + if (ignored) " ignored" else ""
        fail?.let { throw it }
        val of = if (ignored) this.ignored else waiting
        val sent = of.take(limit)
        return ContactRequestList(
            requests = if (ignored) emptyList() else sent, total = waiting.size,
            ignored = if (ignored) sent else emptyList(), ignoredTotal = this.ignored.size,
            next = sent.lastOrNull()?.cursor?.takeIf { of.size > limit },
        )
    }

    override suspend fun ignoreAll(nodeUrl: String, upTo: String): ContactRequestsForAll {
        calls += "ignore-all up_to=$upTo"
        fail?.let { throw it }
        val now = waiting.filter { it.cursor!!.toInt() <= upTo.toInt() }.map { it.grantAttestationId }
        awayTogether = awayTogether + now
        return ContactRequestsForAll(ignored = now.size, total = waiting.size, ignoredTotal = ignored.size)
    }

    override suspend fun unignoreAll(nodeUrl: String): ContactRequestsForAll {
        calls += "bring-back"
        fail?.let { throw it }
        val back = awayTogether.size
        awayTogether = emptySet()
        return ContactRequestsForAll(unignored = back, total = waiting.size, ignoredTotal = ignored.size)
    }

    var whoFail: Exception? = null
    override suspend fun whoMayAsk(nodeUrl: String): WhoMayAsk { whoFail?.let { throw it }; return who }

    override suspend fun setWhoMayAsk(nodeUrl: String, who: WhoMayAsk): WhoMayAsk {
        calls += "who=${who.wire}"
        fail?.let { throw it }
        this.who = who
        return who
    }

    override suspend fun accept(nodeUrl: String, request: ContactRequest): AddContactResponse = error("not in these tests")

    override suspend fun ignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer {
        calls += "ignore $grantAttestationId"
        awayAlone = awayAlone + grantAttestationId
        return ContactRequestIgnoreAnswer("ignored", grantAttestationId, ignoreId = grantAttestationId)
    }

    override suspend fun unignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer = error("not in these tests")
}

/** Eric, 2026-12-30: "make sure the client handles thousands or millions organically, no freezing just a number and some options to address". */
class ContactRequestsManyTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private val ticks = Channel<Unit>(Channel.UNLIMITED)
    private var counted = -1

    private fun page(device: ManyDevice) = ContactRequestsViewModel(
        device, nodeUrl = { "http://node.test" }, wait = { ticks.receive() }, onListed = { _, _, n -> counted = n }, paged = { true },
    ).also { made += it; it.startPolling() }

    private fun ContactRequestsViewModel.loaded() = assertIs<ContactRequestsRead.Loaded>(read.value)

    @Test fun aMillionWaitingAreANumberAndThePageReadsOnlyWhatItDraws() {
        val device = ManyDevice(1_000_000)
        val vm = page(device)
        val read = vm.loaded()
        assertEquals(1_000_000, read.total); assertEquals(1_000_000, counted)
        assertEquals(ContactRequestsViewModel.SHOWN + ContactRequestsViewModel.MORE, read.requests.size, "the rows drawn and the ten after them, and no more")
        assertEquals(listOf("page limit=13"), device.calls, "the ignored ones are not asked for while they are closed")
        assertEquals("g1000000", read.requests.first().grantAttestationId, "the last to arrive is first, whatever date it states")
        assertEquals("g999999", read.requests[1].grantAttestationId)
        assertTrue(read.answersForAll)
    }

    @Test fun showMoreAsksTheDeviceForTenMoreAndNeverForMoreThanThePageKeeps() {
        val device = ManyDevice(5_000)
        val vm = page(device)
        vm.showMore()
        assertEquals("page limit=23", device.calls.last())
        assertEquals(23, vm.loaded().requests.size)
        repeat(40) { vm.showMore() }
        assertEquals("page limit=${ContactRequestsViewModel.KEEP}", device.calls.last())
        assertEquals(ContactRequestsViewModel.KEEP, vm.loaded().requests.size)
        assertEquals(5_000, vm.loaded().total)
    }

    // csd-case: CSD-109 ignore_all=done
    // csd-case: CSD-109 result=ignored_all
    @Test fun ignoreAllPutsAwayEveryoneUpToTheNewestThePageHoldsAndSaysHowMany() {
        val device = ManyDevice(700)
        val vm = page(device)
        // One arrives after the page was read: nobody has seen it.
        device.arrives()
        vm.ignoreAll()
        assertTrue("ignore-all up_to=700" in device.calls, "${device.calls}")
        assertEquals(ContactRequestNotice.IGNORED_ALL, vm.notice.value)
        assertEquals(700, vm.forAll.value)
        val read = vm.loaded()
        assertEquals(1, read.total, "the one that came meanwhile is not ignored unseen")
        assertEquals(listOf("g701"), read.requests.map { it.grantAttestationId })
        assertEquals(700, read.ignoredTotal)
        assertEquals(emptyList(), read.ignored, "and 700 ignored are a number until their section is opened")
        assertFalse(vm.busy.value)
    }

    @Test fun theIgnoredAreAskedForOnlyWhileTheyAreOpenTenAtATime() {
        val device = ManyDevice(700)
        val vm = page(device)
        vm.ignoreAll()
        assertFalse(device.calls.any { it.endsWith(" ignored") })
        vm.openIgnored(true)
        assertEquals("page limit=20 ignored", device.calls.last { it.endsWith(" ignored") })
        assertEquals(20, vm.loaded().ignored.size); assertEquals(700, vm.loaded().ignoredTotal)
        vm.showMoreIgnored()
        assertEquals("page limit=30 ignored", device.calls.last { it.endsWith(" ignored") })
        vm.openIgnored(false)
        device.calls.clear(); vm.load()
        assertEquals(listOf("page limit=13"), device.calls)
    }

    // csd-case: CSD-109 bring_back=done
    // csd-case: CSD-109 result=brought_back
    @Test fun bringThemBackUndoesIgnoreAllAndLeavesWhoWasIgnoredAlone() {
        val device = ManyDevice(50)
        val vm = page(device)
        vm.ignore(vm.loaded().requests.first())
        vm.ignoreAll()
        assertEquals(49, vm.forAll.value)
        vm.bringBack()
        assertEquals(ContactRequestNotice.BROUGHT_BACK, vm.notice.value)
        assertEquals(49, vm.forAll.value)
        assertEquals(49, vm.loaded().total); assertEquals(1, vm.loaded().ignoredTotal)
    }

    // csd-case: CSD-109 who_set=done
    // csd-case: CSD-109 who=ok
    @Test fun nobodyForNowIsSaidByTheDeviceAndTheWayBackBringsWhatCameMeanwhile() {
        val device = ManyDevice(12)
        val vm = page(device)
        assertEquals(WhoMayAsk.ANYONE, vm.who.value)
        vm.setWhoMayAsk(WhoMayAsk.NOBODY)
        assertEquals(WhoMayAsk.NOBODY, vm.who.value)
        assertEquals(0, vm.loaded().total, "none is shown"); assertEquals(0, counted, "and none is told")
        assertNull(vm.notice.value, "the page's own line says it")
        device.arrives()
        vm.setWhoMayAsk(WhoMayAsk.ANYONE)
        assertEquals(13, vm.loaded().total)
        assertEquals(listOf("who=nobody", "who=anyone"), device.calls.filter { it.startsWith("who=") })
        // Setting what is already set sends nothing.
        vm.setWhoMayAsk(WhoMayAsk.ANYONE)
        assertEquals(2, device.calls.count { it.startsWith("who=") })
    }

    // csd-case: CSD-109 ignore_all=refused
    // csd-case: CSD-109 bring_back=refused
    // csd-case: CSD-109 who_set=refused
    // csd-case: CSD-109 result=all_refused
    @Test fun aRefusedAnswerForAllIsSaidAndNothingIsDrawnThatTheDeviceDidNotDo() {
        val device = ManyDevice(30)
        val vm = page(device)
        device.fail = NodeRefusal("contacts.delegate_may_not_answer", "Only the owner answers requests.", 403)
        vm.ignoreAll()
        assertEquals("contacts.delegate_may_not_answer", vm.refusal.value?.reasonId)
        assertNull(vm.notice.value)
        device.fail = null; vm.load()
        assertEquals(30, vm.loaded().total)
        device.fail = NodeRefusal("contacts.delegate_may_not_answer", null, 403)
        vm.setWhoMayAsk(WhoMayAsk.NOBODY)
        assertEquals(WhoMayAsk.ANYONE, vm.who.value)
        assertEquals("contacts.delegate_may_not_answer", vm.refusal.value?.reasonId)
        vm.clearMessages(); vm.openIgnored(true)
        vm.bringBack()
        assertEquals("contacts.delegate_may_not_answer", vm.refusal.value?.reasonId)
        assertNull(vm.notice.value)
    }

    // csd-case: CSD-109 ignore_all=failed
    // csd-case: CSD-109 bring_back=failed
    // csd-case: CSD-109 who_set=failed
    // csd-case: CSD-109 result=all_failed
    @Test fun noAnswerToAnAnswerForAllIsNotKnownAndNeverARefusalAndTheListIsReadAgain() {
        val device = ManyDevice(30)
        val vm = page(device)
        device.fail = RuntimeException("connection reset")
        for (press in listOf<() -> Unit>({ vm.ignoreAll() }, { vm.bringBack() }, { vm.setWhoMayAsk(WhoMayAsk.NOBODY) })) {
            vm.clearMessages()
            press()
            assertTrue(vm.notKnown.value, "no answer is said as not known")
            assertNull(vm.refusal.value); assertNull(vm.notice.value)
            assertFalse(vm.busy.value)
        }
        // The read after it failed too, so the page keeps the rows it had; then it says what the device holds.
        assertEquals(30, vm.loaded().total)
        device.fail = null; vm.load()
        assertEquals(30, vm.loaded().total); assertEquals(WhoMayAsk.ANYONE, vm.who.value)
    }

    // csd-case: CSD-109 who=failed
    @Test fun aSettingThatCannotBeReadSaysNothingAndTheRequestsAreStillDrawn() {
        val device = ManyDevice(5).apply { whoFail = NodeRefusal("contacts.store_unavailable", null, 503) }
        val vm = page(device)
        assertNull(vm.who.value, "neither press is offered")
        assertEquals(5, vm.loaded().total)
        vm.setWhoMayAsk(WhoMayAsk.NOBODY)
        assertFalse(device.calls.any { it.startsWith("who=") }, "and nothing is sent about a setting the page has not read")
    }

    @Test fun aDeviceWithoutTheWordIsReadWholeAndOffersNoAnswerForAll() {
        // The fake's `list` is the old read; `page` falls back to it, and nothing of the new routes is sent.
        val old = object : ContactRequestsApi {
            val calls = mutableListOf<String>()
            override suspend fun list(nodeUrl: String) = ContactRequestList((1..5).map { ContactRequest("g$it", requestedAt = "2026-12-0${it}T00:00:00Z") }, 5).also { calls += "list" }
            override suspend fun accept(nodeUrl: String, request: ContactRequest): AddContactResponse = error("no")
            override suspend fun ignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer = error("no")
            override suspend fun unignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer = error("no")
            override suspend fun whoMayAsk(nodeUrl: String): WhoMayAsk? { calls += "who"; return null }
        }
        val vm = ContactRequestsViewModel(old, nodeUrl = { "http://node.test" }, wait = { ticks.receive() }).also { made += it; it.startPolling() }
        assertFalse(vm.loaded().answersForAll)
        assertNull(vm.who.value)
        vm.ignoreAll(); vm.bringBack(); vm.setWhoMayAsk(WhoMayAsk.NOBODY); vm.showMore(); vm.openIgnored(true)
        assertEquals(listOf("list"), old.calls)
        assertNull(vm.notice.value); assertNull(vm.refusal.value)
    }
}
