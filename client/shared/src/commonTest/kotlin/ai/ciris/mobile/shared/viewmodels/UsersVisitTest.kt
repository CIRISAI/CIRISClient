package ai.ciris.mobile.shared.viewmodels

import ai.ciris.api.models.APIRole
import ai.ciris.mobile.shared.api.AgentRateGovernor
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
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
 * **The accounts drawn are the answer to the question on the page** (CSD-043, CIRISClient#710, #699, #701): nothing of
 * an earlier answer stands under a new question, a no keeps its reason, and a visit starts with nothing read.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UsersVisitTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest fun setup() {
        Dispatchers.setMain(dispatcher)
        kotlinx.coroutines.runBlocking { AgentRateGovernor.resetForTests() }
    }

    // lint: test-scheduler-main -- Main is a StandardTestDispatcher: a cancelled view model's resume queues on its scheduler and never runs, so nothing leaks, and stopViewModels() would wait forever.
    @AfterTest fun tearDown() {
        Dispatchers.resetMain()
        kotlinx.coroutines.runBlocking { AgentRateGovernor.resetForTests() }
    }

    private fun account(id: String) =
        """{"user_id":"$id","username":"$id","auth_type":"password","api_role":"ADMIN","created_at":"2026-09-24T19:03:00Z","permissions":["users.read"]}"""

    private fun listed(vararg ids: String, page: Int = 1, pages: Int = 1, total: Int = ids.size) =
        200 to """{"items":[${ids.joinToString { account(it) }}],"total":$total,"page":$page,"page_size":20,"pages":$pages}"""

    private val server = AskedServer(dispatcher) { listed("ada") }
    private val vm = UsersViewModel(server.client)
    private val now get() = vm.state.value
    private fun rows() = now.users.map { it.userId }

    /** Assistant 3.1.3 sends rows without an address, a linked account's name and a picture, and a row can have no name. */
    @Test
    fun aRowWithoutANameIsARow() = runTest(dispatcher) {
        server.answer = { 200 to """{"items":[{"user_id":"x","auth_type":"oauth","api_role":"ADMIN","created_at":"2026-09-24T19:03:00Z"},
            {"user_id":"y","username":null,"auth_type":"oauth","api_role":"ADMIN","created_at":"2026-09-24T19:03:00Z"}],"total":2,"page":1,"page_size":20,"pages":1}""" }
        vm.enter(); runCurrent()
        assertNull(now.failure)
        assertEquals(listOf("x", "y"), rows())
    }

    // csd-case: CSD-043 roster=ok
    // csd-case: CSD-043 roster.answer=listed
    @Test
    fun eachQuestionLetsGoOfTheAnswerBeforeItAndALateOneIsNotDrawn() = runTest(dispatcher) {
        vm.enter(); runCurrent()
        assertEquals(listOf("ada"), rows())

        val questions: List<Pair<String, () -> Unit>> = listOf(
            "refresh" to { vm.refresh() },
            "a filter" to { vm.updateFilter(now.filter.copy(apiRole = APIRole.ADMIN)) },
            "a search" to { vm.updateSearch("bo") },
        )
        for ((name, ask) in questions) {
            val first = CompletableDeferred<Pair<Int, String>>()
            val second = CompletableDeferred<Pair<Int, String>>()
            server.answer = { first.await() }
            ask(); runCurrent()
            assertEquals(emptyList(), rows(), "$name: no row of the answer before it")
            assertEquals(0, now.pagination.totalItems, "$name: nor its count")
            assertTrue(now.isLoading, name)

            server.answer = { second.await() }
            vm.updateFilter(now.filter.copy(isActive = true)); runCurrent()
            second.complete(listed("bob")); runCurrent()
            first.complete(listed("late", "too")); runCurrent()
            assertEquals(listOf("bob"), rows(), "$name: the answer to the question on the page stays")
            assertFalse(now.isLoading)
            vm.updateFilter(UsersFilter()); runCurrent()
        }
    }

    // csd-case: CSD-043 roster=failed
    // csd-case: CSD-043 roster.answer=refused
    // csd-case: CSD-043 roster.answer=declined
    // csd-case: CSD-043 roster.answer=limited
    // csd-case: CSD-043 roster.answer=not_here
    @Test
    fun aListThatWasNotReadDrawsNoRowAndKeepsItsReason() = runTest(dispatcher) {
        vm.enter(); runCurrent()
        val refused = { key: String -> { f: ReadFailure? -> assertEquals(key, assertIs<ReadFailure.Refused>(f).textKey) } }
        for ((answer, why) in listOf<Pair<Pair<Int, String>, (ReadFailure?) -> Unit>>(
            (503 to """{"detail":"The node owner's record could not be read"}""") to { assertIs<ReadFailure.Failed>(it) },
            (404 to """{"detail":"Not Found"}""") to { assertIs<ReadFailure.NotOnThisNode>(it) },
            (423 to """{"detail":{"kind":"stopped_by_owner","message":"stopped","since":"2026-12-24T10:00:00Z"}}""") to refused(RefusedText.STOPPED),
            (403 to """{"detail":"Missing required permissions: users.read"}""") to refused("mobile.users_not_allowed"),
            (429 to """{"detail":"Too many requests","error":"rate_limit_exceeded","retry_after":1}""") to refused(RefusedText.TOO_MANY_REQUESTS),
        )) {
            AgentRateGovernor.resetForTests() // a 429 holds back every read after it, in the whole app
            server.answer = { answer }
            vm.refresh(); runCurrent()
            assertFalse(now.isLoading, "$answer")
            assertEquals(emptyList(), rows(), "$answer")
            why(now.failure)
        }
        AgentRateGovernor.resetForTests()
        server.answer = { listed("ada") }
        vm.refresh(); runCurrent()
        assertNull(now.failure)
        assertEquals(listOf("ada"), rows())
    }

    @Test
    fun editedTextLetsGoOfTheListAndAFilterAsksOverTheTextInTheBox() = runTest(dispatcher) {
        vm.enter(); runCurrent()
        vm.editSearch("bo"); runCurrent()
        assertFalse(now.asked, "nothing was asked about this text")
        assertEquals(emptyList(), rows())
        assertEquals(1, server.asks.size)

        vm.updateFilter(now.filter.copy(authType = "oauth")); runCurrent()
        assertEquals("bo", server.asks.last().query["search"])
        assertEquals("oauth", server.asks.last().query["auth_type"])
        assertEquals("1", server.asks.last().query["page"])

        // An edit while a read is out: the answer is about the text before it.
        val gate = CompletableDeferred<Pair<Int, String>>()
        server.answer = { gate.await() }
        vm.refresh(); runCurrent()
        vm.editSearch("bob"); runCurrent()
        gate.complete(listed("ada")); runCurrent()
        assertEquals(emptyList(), rows())
        assertFalse(now.isLoading)
    }

    @Test
    fun aPageIsAskedOnceAndRefreshGoesBackToTheFirst() = runTest(dispatcher) {
        server.answer = { ask -> listed("ada", page = ask.query["page"]!!.toInt(), pages = 3, total = 41) }
        vm.enter(); runCurrent()
        vm.previousPage(); runCurrent()
        assertEquals(1, server.asks.size, "there is none before the first")
        vm.nextPage(); vm.nextPage(); runCurrent()
        assertEquals(listOf("1", "2"), server.asks.map { it.query["page"] }, "the second press found the first still out")
        assertEquals(2, now.pagination.page)
        vm.refresh(); runCurrent()
        assertEquals("1", server.asks.last().query["page"])
    }

    // csd-case: CSD-043 detail=ok
    // csd-case: CSD-043 detail=failed
    // csd-case: CSD-043 detail.answer=found
    // csd-case: CSD-043 detail.answer=refused
    // csd-case: CSD-043 detail.answer=declined
    // csd-case: CSD-043 detail.answer=limited
    // csd-case: CSD-043 detail.answer=gone
    @Test
    fun anAccountsSheetSaysWhatItsReadCameToAndLeavesTheListAlone() = runTest(dispatcher) {
        vm.enter(); runCurrent()
        val gate = CompletableDeferred<Pair<Int, String>>()
        server.answer = { gate.await() }
        vm.selectUser("ada"); runCurrent()
        assertEquals("ada", now.openedId, "open at once")
        assertNull(now.selectedUser)
        vm.clearSelection(); runCurrent()
        gate.complete(200 to account("ada")); runCurrent()
        assertNull(now.openedId, "a closed sheet does not come back")
        assertNull(now.selectedUser)

        for ((answer, why) in listOf<Pair<Pair<Int, String>, (ReadFailure?) -> Unit>>(
            (200 to account("ada")) to { assertNull(it) },
            (404 to """{"detail":"User not found"}""") to { assertIs<ReadFailure.NotOnThisNode>(it) },
            (403 to """{"detail":"Missing required permissions: users.read"}""") to { assertEquals("mobile.users_not_allowed", assertIs<ReadFailure.Refused>(it).textKey) },
            (423 to """{"detail":{"kind":"stopped_by_owner","message":"stopped","since":"2026-12-24T10:00:00Z"}}""") to { assertEquals(RefusedText.STOPPED, assertIs<ReadFailure.Refused>(it).textKey) },
            (429 to """{"detail":"Too many requests","error":"rate_limit_exceeded","retry_after":1}""") to { assertEquals(RefusedText.TOO_MANY_REQUESTS, assertIs<ReadFailure.Refused>(it).textKey) },
            (500 to """{"detail":"boom"}""") to { assertIs<ReadFailure.Failed>(it) },
        )) {
            AgentRateGovernor.resetForTests()
            server.answer = { answer }
            vm.selectUser("ada"); runCurrent()
            why(now.detailFailure)
            assertEquals(if (answer.first == 200) "ada" else null, now.selectedUser?.userId)
            assertEquals("ada", now.openedId)
            assertNull(now.failure, "$answer: the list has its own answer")
            assertEquals(listOf("ada"), rows())
        }
    }

    @Test
    fun aSecondVisitStartsWithNothingReadAndNoFilter() = runTest(dispatcher) {
        vm.enter(); runCurrent()
        vm.updateFilter(UsersFilter(apiRole = APIRole.ADMIN)); runCurrent()
        vm.updateSearch("ada"); runCurrent()
        vm.selectUser("ada"); runCurrent()

        // Left while two reads were out: neither answers into the next visit.
        val list = CompletableDeferred<Pair<Int, String>>()
        val one = CompletableDeferred<Pair<Int, String>>()
        server.answer = { if (it.path.endsWith("/users")) list.await() else one.await() }
        vm.refresh(); vm.selectUser("ada"); runCurrent()

        val again = CompletableDeferred<Pair<Int, String>>()
        server.answer = { again.await() }
        vm.enter()
        assertEquals(UsersScreenState(isLoading = true, asked = true), now)
        runCurrent()
        assertNull(server.asks.last().query["search"])
        assertNull(server.asks.last().query["api_role"])
        list.complete(listed("late")); one.complete(200 to account("late")); runCurrent()
        assertEquals(UsersScreenState(isLoading = true, asked = true), now)
        again.complete(listed("ada", "bob")); runCurrent()
        assertEquals(listOf("ada", "bob"), rows())
    }
}
