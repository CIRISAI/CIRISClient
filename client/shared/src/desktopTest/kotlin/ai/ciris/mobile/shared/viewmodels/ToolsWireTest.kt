package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.viewmodels.AssistantStub.Companion.BROKEN
import ai.ciris.mobile.shared.viewmodels.AssistantStub.Companion.STOPPED
import ai.ciris.mobile.shared.viewmodels.AssistantStub.Companion.awaitThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The tools page against an AI assistant on a socket: what its one read came to, and a visit (CSD-014). */
@OptIn(ExperimentalCoroutinesApi::class)
class ToolsWireTest {
    private val assistant = AssistantStub()
    private lateinit var vm: ToolsViewModel

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        assistant.says = { listing }
        vm = ToolsViewModel(assistant.client)
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(listOf(vm))
        assistant.close()
        Dispatchers.resetMain()
    }

    private val listing = 200 to """{"data":[
        {"name":"read_file","description":"Reads a file","provider":"FileService","category":"files","cost":0.0,"when_to_use":null,"parameters":null},
        {"name":"web_search","description":"Searches the web","provider":"SearchService","category":"web","cost":1.0,"when_to_use":"For what is new","parameters":null}],
        "metadata":{"providers":["FileService","SearchService"],"provider_count":2,"total_tools":2}}"""

    private fun state() = vm.state.value
    private suspend fun read() = awaitThat("the tools") { state().list != Reading.Pending }

    // csd-case: CSD-014 tools=ok
    // csd-case: CSD-014 tools.answer=listed
    @Test
    fun the_tools_are_listed_also_those_that_take_no_parameters() = runBlocking {
        assertEquals(Reading.Idle, state().list)
        vm.startPolling()
        read()
        assertEquals(listOf("read_file", "web_search"), vm.getFilteredTools().map { it.name })
        assertEquals(2 to 2, state().list.answer()!!.let { it.totalTools to it.providerCount })
        assertEquals(listOf("files", "web") to listOf("FileService", "SearchService"), vm.getCategories() to vm.getProviders())
    }

    // csd-case: CSD-014 tools.answer=refused
    // csd-case: CSD-014 tools.answer=throttled
    // csd-case: CSD-014 tools.answer=not_here
    // csd-case: CSD-014 tools=failed
    @Test
    fun each_answer_that_lists_nothing_says_why() = runBlocking {
        suspend fun failureFor(answer: Pair<Int, String>?): ReadFailure {
            assistant.says = { answer }
            vm.refresh()
            read()
            return state().list.failure()!!
        }
        vm.startPolling()
        assertEquals(ReadFailure.Refused("notice.stop.text"), failureFor(STOPPED))
        assertEquals(ReadFailure.NotOnThisNode(), failureFor(404 to ""))
        for (broken in listOf(BROKEN, null, 200 to """{"data":null}""", 200 to "<html></html>")) {
            assertNull(assertIs<ReadFailure.Failed>(failureFor(broken), "$broken").detail, "no English of an exception is kept")
        }
        // Last: the client itself slows down after this one.
        val crowded = 429 to """{"detail":"Too many requests","error":"rate_limit_exceeded","retry_after":1}"""
        assertEquals(ReadFailure.Refused("mobile.state_too_many_requests"), failureFor(crowded))
    }

    @Test
    fun an_old_list_is_gone_while_the_next_one_is_out_and_after_it_failed() = runBlocking {
        vm.startPolling()
        read()
        assistant.holds = { true }
        vm.refresh()
        assertEquals(Reading.Pending, state().list)
        assertTrue(state().tools.isEmpty() && vm.getFilteredTools().isEmpty() && vm.getCategories().isEmpty() && vm.getProviders().isEmpty())
        assistant.says = { BROKEN }
        assistant.holds = { false }
        read()
        assertTrue(state().list.failure() != null && state().tools.isEmpty())
    }

    /** The view model outlives the page: the next visit opened on the last one's list, search and filters. */
    @Test
    fun a_second_visit_starts_with_nothing_read_no_search_and_no_filter() = runBlocking {
        vm.startPolling()
        read()
        vm.updateSearchQuery("file")
        vm.filterByCategory("files")
        vm.filterByProvider("FileService")
        assertEquals(listOf("read_file"), vm.getFilteredTools().map { it.name })
        vm.stopPolling()
        assistant.holds = { true }
        vm.startPolling()
        assertEquals(ToolsScreenState(list = Reading.Pending), state())
        assistant.holds = { false }
        read()
        assertEquals(2, vm.getFilteredTools().size)
    }
}
