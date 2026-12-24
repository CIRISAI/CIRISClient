package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.viewmodels.DiscoveredLlmServer
import ai.ciris.mobile.shared.viewmodels.LlmRead
import ai.ciris.mobile.shared.viewmodels.stateWord
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** CSD-021 `discovery`: "no servers" is what a search answered, never what is there before one or after one that broke. */
@OptIn(ExperimentalCoroutinesApi::class)
class LocalLlmDiscoveryStateTest {
    private val server = DiscoveredLlmServer("a", "Ollama", "http://10.0.0.2:11434/v1", "ollama", 2, listOf("x", "y"))

    @Test
    fun aSearchIsIdleThenOutThenWhatItCameTo() = runTest(UnconfinedTestDispatcher()) {
        val state = LocalLlmDiscoveryState(this)
        assertEquals("idle", state.search.stateWord())

        val answer = CompletableDeferred<List<DiscoveredLlmServer>>()
        var asked = 0
        state.discover { asked++; answer.await() }
        state.discover { asked++; emptyList() }
        assertEquals(1, asked, "one search at a time")
        assertEquals("loading", state.search.stateWord())
        answer.complete(listOf(server))
        assertEquals("populated", state.search.stateWord())
        assertEquals(listOf(server), state.discoveredServers)

        state.discover { emptyList() }
        assertEquals("empty", state.search.stateWord())
        state.discover { throw RuntimeException("The search failed: [Errno 101] Network is unreachable") }
        assertEquals("error", state.search.stateWord())
        assertTrue(state.discoveredServers.isEmpty())
    }

    @Test
    fun whatWasFoundAndMarkedGoesWithTheNextSearch() = runTest(UnconfinedTestDispatcher()) {
        val state = LocalLlmDiscoveryState(this)
        state.discover { listOf(server) }
        state.selectedServer = server
        state.openPicker(server)
        assertEquals("x", state.selectedModelForAdd)
        val answer = CompletableDeferred<List<DiscoveredLlmServer>>()
        state.discover { answer.await() }
        assertEquals(LlmRead.Loading, state.search)
        assertNull(state.selectedServer)
        assertNull(state.pendingAddServer, "a picker of a server that may be gone")
        assertNull(state.selectedModelForAdd)
        answer.complete(emptyList())
    }
}
