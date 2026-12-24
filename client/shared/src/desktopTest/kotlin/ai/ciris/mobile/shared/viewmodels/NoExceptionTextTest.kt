package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.ContactRequestsApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.ContactRequest
import ai.ciris.mobile.shared.models.federation.ContactRequestIgnoreAnswer
import ai.ciris.mobile.shared.models.federation.ContactRequestList
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.File
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * AN EXCEPTION'S TEXT IS FOR THE LOG. A person who pressed Ignore on a slow device read "Failed to parse HTTP response: the
 * server prematurely closed the connection". On People, its requests, Chats and an open chat a request with no usable answer
 * is said in the bundle's words.
 */
class NoExceptionTextTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private val asks = ContactRequest(grantAttestationId = "g1", requesterKeyId = "k-ann")
    private val transport = "Failed to parse HTTP response: the server prematurely closed the connection"

    private class Node(val row: ContactRequest, var throws: Exception) : ContactRequestsApi {
        var reads = 0
        override suspend fun list(nodeUrl: String): ContactRequestList { reads++; return ContactRequestList(listOf(row), 1, listOf(row)) }
        override suspend fun accept(nodeUrl: String, request: ContactRequest) = throw throws
        override suspend fun ignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer = throw throws
        override suspend fun unignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer = throw throws
    }

    @Test
    fun anIgnoreWithNoUsableAnswerIsNotKnownAndTheRowStays() {
        // csd-case: CSD-109 ignore=failed
        // csd-case: CSD-109 accept=failed
        // csd-case: CSD-109 unignore=failed
        // csd-case: CSD-109 result=ignore_failed
        // csd-case: CSD-109 result=accept_failed
        // csd-case: CSD-109 result=unignore_failed
        for (noAnswer in listOf(IOException(transport), NodeRefusal(null, null, 503))) {
            val node = Node(asks, noAnswer)
            val vm = ContactRequestsViewModel(node, { "http://node.invalid" }).also { made += it }
            vm.load()
            for (press in listOf({ vm.ignore(asks) }, { vm.unignore(asks) }, { vm.requestAccept(asks); vm.confirmAccept() })) {
                val reads = node.reads
                press()
                assertTrue(vm.notKnown.value, "no answer is not known")
                assertNull(vm.refusal.value, "and never the node's refusal")
                assertNull(vm.notice.value)
                assertEquals(reads + 1, node.reads, "the list is read again")
                assertEquals(listOf(asks), (vm.read.value as ContactRequestsRead.Loaded).requests, "the row stays")
            }
        }
    }

    @Test
    fun aReasonStaysAReasonAndTheNextPressTakesTheOldLineAway() {
        val node = Node(asks, IOException(transport))
        val vm = ContactRequestsViewModel(node, { "http://node.invalid" }).also { made += it }
        vm.load()
        vm.ignore(asks)
        // What server 0.7.6 answers every Ignore with.
        node.throws = NodeRefusal("contacts.store_unavailable", "Try again shortly", 503)
        vm.ignore(asks)
        assertEquals("contacts.store_unavailable", vm.refusal.value?.reasonId)
        assertEquals(false, vm.notKnown.value)
    }

    /**
     * The standing half: in these view models an exception's message or class name appears in a log call and nowhere else.
     * A new `Failed(e.message)` on one of these screens fails here.
     */
    @Test
    fun noExceptionTextReachesTheStateOfTheseScreens() {
        val root = File("src/commonMain/kotlin/ai/ciris/mobile/shared/viewmodels")
        val held = listOf(
            "ContactsViewModel", "ContactRequestsViewModel", "ContactOpens", "ChatsViewModel", "UserChatViewModel",
            "InvitationsViewModel", "CommunitiesViewModel",
        )
        val wrong = held.flatMap { name -> exceptionText(File(root, "$name.kt").readText()).map { "$name.kt:$it" } }
        assertEquals(emptyList(), wrong, "an exception's text outside a log call")
        // The scan is shown to see: the lines it was written for, and the log calls it lets through.
        assertEquals(1, exceptionText("_read.value = Failed(null, x.message ?: x::class.simpleName)").size)
        assertEquals(1, exceptionText("_refusal.value = NodeRefusal(null, e.message, 0)").size)
        assertEquals(0, exceptionText("PlatformLogger.w(TAG, x.message)\n logRequest(id, e::class.simpleName)").size)
    }

    private fun exceptionText(source: String): List<String> {
        val kept = StringBuilder(source)
        for (m in Regex("""(?:PlatformLogger\.[a-z]+|logRequest)\(""").findAll(source)) {
            var depth = 1
            var j = m.range.last + 1
            while (j < source.length && depth > 0) { when (source[j]) { '(' -> depth++; ')' -> depth-- }; j++ }
            for (k in m.range.first until j) if (kept[k] != '\n') kept[k] = ' '
        }
        return kept.lines().mapIndexedNotNull { i, line ->
            if (!line.trimStart().startsWith("*") && Regex("""\b(?:e|x|t|it|ex|cause)(?:\.message\b|::class\.simpleName)""").containsMatchIn(line)) "${i + 1}: ${line.trim()}" else null
        }
    }
}
