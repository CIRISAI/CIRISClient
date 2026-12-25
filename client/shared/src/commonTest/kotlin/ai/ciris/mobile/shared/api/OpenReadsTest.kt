package ai.ciris.mobile.shared.api

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** One open request for one list (CIRISClient#647): the helper alone, then the client's two lists over a slow node. */
class OpenReadsTest {

    // ── the helper ───────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun callersThatAskWhileItIsOpenGetTheSameAnswerAndNothingIsKeptAfterIt() = runTest {
        val reads = OpenReads()
        var opened = 0
        val gate = CompletableDeferred<Unit>()
        suspend fun ask() = reads.join("list", "node", "s") { val n = ++opened; gate.await(); n }
        val three = List(3) { async { ask() } }
        runCurrent()
        assertEquals(1, opened)
        gate.complete(Unit)
        assertEquals(listOf(1, 1, 1), three.awaitAll())
        assertEquals(0, reads.openCount(), "nothing is held once the answer is given")
        assertEquals(2, ask(), "whoever asks after the answer asks the node: this is not a cache")
    }

    @Test
    fun anErrorReachesEveryCallerAndTheNextAskIsANewRequest() = runTest {
        val reads = OpenReads()
        val gate = CompletableDeferred<Unit>()
        val two = List(2) { async { runCatching { reads.join<Int>("list", "node", "s") { gate.await(); throw NodeRefusal("contacts.store_unavailable", "busy", 503) } } } }
        runCurrent()
        gate.complete(Unit)
        two.awaitAll().forEach { assertEquals(503, assertIs<NodeRefusal>(it.exceptionOrNull()).statusCode) }
        assertEquals(7, reads.join("list", "node", "s") { 7 })
    }

    @Test
    fun oneCallerLeavingLeavesTheRequestAndTheLastOneEndsIt() = runTest {
        val reads = OpenReads()
        var ended = false
        var opened = 0
        suspend fun ask() = reads.join("list", "node", "s") { opened++; try { CompletableDeferred<Int>().await() } finally { ended = true } }
        val first = launch { ask() }
        val second = launch { ask() }
        runCurrent()
        first.cancelAndJoin()
        runCurrent()
        assertTrue(!ended && second.isActive, "the one who opened it left; the other still waits")
        second.cancelAndJoin()
        runCurrent()
        assertTrue(ended, "nobody waits: the request is cancelled")
        assertEquals(0, reads.openCount())
        assertEquals(1, opened)
    }

    @Test
    fun aRequestStoppedUnderAWaitingCallerIsAnErrorAndNotSilence() = runTest {
        val reads = OpenReads()
        assertFailsWith<IllegalStateException> {
            reads.join<Int>("list", "node", "s") { throw kotlinx.coroutines.CancellationException("the socket went") }
        }
    }

    // ── GET /v1/contacts and GET /v1/communities ─────────────────────────────────────────────────────────────

    @Test
    fun theTwoListsAreEachOneRequestForWhoeverAsksMeanwhile() = runTest {
        val slow = SlowNode(this, 5_000)
        val client = slow.client()
        val contacts = List(4) { async { client.listContacts(slow.node.url) } }
        val rooms = List(3) { async { client.listCommunities(slow.node.url) } }
        assertEquals(1, contacts.awaitAll().distinct().size)
        assertEquals(1, rooms.awaitAll().distinct().size)
        assertEquals(listOf(1, 1), listOf(slow.gets("/v1/contacts").size, slow.gets("/v1/communities").size))
        client.listContacts(slow.node.url)
        assertEquals(2, slow.gets("/v1/contacts").size)
    }

    @Test
    fun aReadAskedAfterAWriteNeverJoinsOneFromBeforeIt() = runTest {
        val slow = SlowNode(this, 20_000)
        val client = slow.client()
        val before = async { client.listContacts(slow.node.url).contacts.map { it.keyId } }
        advanceTimeBy(1_000)
        client.removeContact("k-ann", slow.node.url)
        val after = async { client.listContacts(slow.node.url).contacts.map { it.keyId } }
        advanceTimeBy(1_000)
        assertEquals(2, slow.openNow("/v1/contacts"), "the person changed the list: this read is its own request")
        assertEquals(listOf("k-sam"), after.await())
        assertEquals(listOf("k-sam", "k-ann"), before.await(), "whoever was waiting before keeps the answer they asked for")
    }

    @Test
    fun aReadAskedWhileAWriteIsOutDoesNotServeOneAskedAfterIt() = runTest {
        val slow = SlowNode(this, 20_000)
        val client = slow.client()
        val write = async { client.putContactName("k-sam", "Sam", slow.node.url) }
        advanceTimeBy(50)
        val during = async { client.listContacts(slow.node.url) }
        write.await()
        val after = async { client.listContacts(slow.node.url) }
        advanceTimeBy(1_000)
        assertEquals(2, slow.openNow("/v1/contacts"))
        during.await(); after.await()
    }

    /** A file held, shown again, added or taken away: the read asked after it is its own, and says so. */
    @Test
    fun aRoomsFilesAreNeverReadFromBeforeAHoldARevealAnUploadOrARemoval() = runTest {
        val slow = SlowNode(this, 20_000)
        val client = slow.client()
        val url = slow.node.url
        val asks = mutableListOf<kotlinx.coroutines.Deferred<List<String>>>()
        suspend fun ask(opens: Int, what: String) {
            asks += async { client.listRoomFilesV62(SlowNode.ROOM, url).files.map { it.attestationId + if (it.unopenedReason != null) " held" else "" } }
            advanceTimeBy(100)
            assertEquals(opens, slow.gets(SlowNode.FILES).size, what)
        }
        ask(1, "the first")
        ask(1, "with nothing changed, the open one is joined")
        client.moderateRoomItem(SlowNode.ROOM, "f-1", "reported", url)
        ask(2, "held")
        client.revealRoomItem(SlowNode.ROOM, "f-1", url)
        ask(3, "revealed")
        client.writeRoomFileV62(SlowNode.ROOM, "b.txt", "text/plain", "aGk=", url)
        ask(4, "added")
        client.withdrawFile("f-1", "community", SlowNode.ROOM, url)
        ask(5, "removed")
        assertEquals(
            listOf(listOf("f-1"), listOf("f-1"), listOf("f-1 held"), listOf("f-1"), listOf("f-1", "f-2"), listOf("f-2")),
            asks.awaitAll(),
        )
    }

    /** Ten screens share this read, and a claim, a Start over and a sign-in are exactly what its answer turns on. */
    @Test
    fun whoOwnsThisDeviceIsNeverSharedAcrossAClaimAStartOverOrASignIn() = runTest {
        val slow = SlowNode(this, 20_000)
        val client = slow.client(null)
        val url = slow.node.url
        val asks = mutableListOf<kotlinx.coroutines.Deferred<String?>>()
        suspend fun ask(opens: Int, what: String) {
            asks += async { client.getOwnedNodes(url).owner }
            advanceTimeBy(100)
            assertEquals(opens, slow.gets(SlowNode.OWNED).size, what)
        }
        ask(1, "the first")
        ask(1, "with nothing changed, the open one is joined")
        val claim = async { runCatching { client.claimRemote("code", "pin", "self", localNodeUrl = url) } }
        advanceTimeBy(50)
        ask(2, "asked while the claim is out")
        claim.await()
        ask(3, "claimed: neither the one from before it nor the one from during it")
        client.setAccessToken("owner-session", from = client.baseUrl)
        ask(4, "signed in")
        client.resetAccount()
        ask(5, "started over")
        client.clearAccessToken()
        ask(6, "and signed out")
        assertEquals(listOf(null, null, "me", "me", "me", null, null), asks.awaitAll())
    }

    @Test
    fun nothingIsSharedAcrossASignInASignOutOrANode() = runTest {
        val slow = SlowNode(this, 20_000)
        val client = slow.client("session-a")
        val waiting = mutableListOf(async { client.listContacts(slow.node.url) })
        suspend fun ask(what: String, url: String = slow.node.url) {
            val before = slow.gets("/v1/contacts").size
            waiting += async { client.listContacts(url) }
            advanceTimeBy(100)
            assertEquals(before + 1, slow.gets("/v1/contacts").size, what)
        }
        advanceTimeBy(100)
        client.setAccessToken("session-b", from = client.baseUrl)
        ask("another person signed in")
        assertEquals("session-b", slow.gets("/v1/contacts").last().bearer)
        client.clearAccessToken()
        ask("signed out")
        client.setAccessToken("session-b", from = client.baseUrl)
        ask("signed in again, with the same session")
        ask("another node", "https://other-node.test:4243")
        client.updateBaseUrl("https://other-node.test:4243")
        ask("the client moved to another node")
        val opened = slow.gets("/v1/contacts").size
        waiting += async { client.listContacts(slow.node.url) }
        advanceTimeBy(100)
        assertEquals(opened, slow.gets("/v1/contacts").size, "and with nothing changed, the open one is joined")
        waiting.awaitAll()
    }

    @Test
    fun theRequestIsLetGoOnlyWhenTheLastCallerLeaves() = runTest {
        val slow = SlowNode(this, 20_000)
        val client = slow.client()
        val first = launch { client.listContacts(slow.node.url) }
        val second = async { client.listContacts(slow.node.url) }
        advanceTimeBy(1_000)
        first.cancelAndJoin()
        assertEquals(2, second.await().contacts.size)
        assertEquals(0, slow.dropped.size)
        val alone = launch { client.listContacts(slow.node.url) }
        advanceTimeBy(1_000)
        alone.cancelAndJoin()
        runCurrent()
        assertEquals(1, slow.dropped.size, "nobody waits for it: the node is not left answering it")
    }

    @Test
    fun aRefusalReachesEveryoneWhoWaited() = runTest {
        val slow = SlowNode(this, 5_000).apply { failsWith = 503 }
        val client = slow.client()
        val two = List(2) { async { runCatching { client.listContacts(slow.node.url) }.exceptionOrNull() } }
        two.awaitAll().forEach { assertEquals("contacts.store_unavailable", assertIs<NodeRefusal>(it).reasonId) }
        assertEquals(1, slow.gets("/v1/contacts").size)
    }
}
