package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.models.AgentRead
import ai.ciris.mobile.shared.models.ConnectorDto
import ai.ciris.mobile.shared.models.ConnectorListDto
import ai.ciris.mobile.shared.models.ConnectorTestDto
import ai.ciris.mobile.shared.models.ConnectorTestOutcome
import ai.ciris.mobile.shared.models.ConnectorsList
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AdapterConnectorsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)
    // lint: test-scheduler-main -- Main is a StandardTestDispatcher: a cancelled view model's resume queues on its scheduler and never runs, so nothing leaks, and stopViewModels() would wait forever.
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private class FakeBackend(
        var connectors: MutableList<ConnectorDto> = mutableListOf(ConnectorDto("c1", "sql", "Orders")),
        var testAnswer: AgentRead<ConnectorTestDto> = AgentRead.Ok(ConnectorTestDto("c1", true, "SQL connection test successful", 3.0, "t")),
        var removeAnswer: AgentRead<Any>? = null,
    ) : ConnectorsBackend {
        val removed = mutableListOf<String>()
        var tested = 0

        /** Keeps the answer to a test back until it is completed. */
        var testHeld: CompletableDeferred<Unit>? = null
        override suspend fun list(): AgentRead<ConnectorListDto> = AgentRead.Ok(ConnectorListDto(connectors.toList(), connectors.size))
        override suspend fun test(connectorId: String): AgentRead<ConnectorTestDto> {
            tested++
            testHeld?.await()
            return testAnswer
        }
        override suspend fun remove(connectorId: String): AgentRead<Any> {
            val answer = removeAnswer ?: AgentRead.Ok(Unit)
            if (answer is AgentRead.Ok) { removed += connectorId; connectors.removeAll { it.connectorId == connectorId } }
            return answer
        }
    }

    /** The agent's "success … (tool bus unavailable, skipped)" is kept as a test that did not run. */
    @Test
    fun aSkippedTestIsRememberedAsNotRun() = runTest {
        val backend = FakeBackend(
            testAnswer = AgentRead.Ok(ConnectorTestDto("c1", true, "SQL connection test successful (tool bus unavailable, skipped)", 0.1, "t")),
        )
        val vm = AdapterConnectorsViewModel(backend)
        vm.load(); advanceUntilIdle()
        vm.test("c1"); advanceUntilIdle()
        val result = vm.tests.value["c1"]
        assertIs<AgentRead.Ok<ConnectorTestOutcome>>(result)
        assertIs<ConnectorTestOutcome.NotRun>(result.value)
    }

    @Test
    fun removingReReadsTheListFromTheAgent() = runTest {
        val backend = FakeBackend()
        val vm = AdapterConnectorsViewModel(backend)
        vm.load(); advanceUntilIdle()
        assertEquals(1, (vm.list.value as ConnectorsList.Ready).connectors.size)
        vm.remove("c1"); advanceUntilIdle()
        assertEquals(listOf("c1"), backend.removed)
        assertTrue((vm.list.value as ConnectorsList.Ready).connectors.isEmpty())
        assertTrue(vm.removeRefused.value.isEmpty())
    }

    /** A refused removal stays on screen as refused; the row does not vanish as if it worked. */
    @Test
    fun aRefusedRemovalIsSaidAndTheRowStays() = runTest {
        val backend = FakeBackend(removeAnswer = AgentRead.Failed(ReadFailure.Failed("HTTP 500: boom")))
        val vm = AdapterConnectorsViewModel(backend)
        vm.load(); advanceUntilIdle()
        vm.remove("c1"); advanceUntilIdle()
        assertIs<AgentRead.Failed>(vm.removeRefused.value["c1"])
        assertEquals(1, (vm.list.value as ConnectorsList.Ready).connectors.size)

        backend.removeAnswer = AgentRead.AdminOnly
        vm.remove("c1"); advanceUntilIdle()
        assertEquals(AgentRead.AdminOnly, vm.removeRefused.value["c1"])

        vm.remove("c2"); advanceUntilIdle()
        vm.clearRemoval("c1")
        assertEquals(setOf("c2"), vm.removeRefused.value.keys, "the question about the next removal takes its own line away")
    }

    /** What was tested and declined on the last visit stood on the next one as if it had just been pressed. */
    @Test
    fun whatAnEarlierVisitPressedIsNeitherSentAgainNorSaidOnThisOne() = runTest {
        val backend = FakeBackend(removeAnswer = AgentRead.AdminOnly).apply { testHeld = CompletableDeferred() }
        val vm = AdapterConnectorsViewModel(backend)
        vm.startVisit(); vm.loadOnce(); advanceUntilIdle()
        vm.remove("c1"); vm.test("c1"); advanceUntilIdle()
        vm.startVisit(); vm.loadOnce(); vm.test("c1"); advanceUntilIdle()
        assertTrue(vm.removeRefused.value.isEmpty())
        assertEquals(1, backend.tested, "it is still out")
        assertEquals(mapOf("c1" to null), vm.tests.value)
        backend.testHeld?.complete(Unit); advanceUntilIdle()
        assertTrue(vm.tests.value.isEmpty())
        vm.test("c1"); advanceUntilIdle()
        assertIs<AgentRead.Ok<ConnectorTestOutcome>>(vm.tests.value["c1"])
    }
}
