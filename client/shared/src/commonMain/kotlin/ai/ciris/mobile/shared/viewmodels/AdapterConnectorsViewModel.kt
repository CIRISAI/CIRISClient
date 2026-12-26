package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.AgentRead
import ai.ciris.mobile.shared.models.ConnectorListDto
import ai.ciris.mobile.shared.models.ConnectorTestDto
import ai.ciris.mobile.shared.models.ConnectorTestOutcome
import ai.ciris.mobile.shared.models.ConnectorsList
import ai.ciris.mobile.shared.models.connectorTestOutcome
import ai.ciris.mobile.shared.models.connectorsListOf
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.answerForLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The three connector routes the Adapters card calls — an interface so the view model is testable. */
interface ConnectorsBackend {
    suspend fun list(): AgentRead<ConnectorListDto>
    suspend fun test(connectorId: String): AgentRead<ConnectorTestDto>
    suspend fun remove(connectorId: String): AgentRead<Any>
}

fun connectorsBackendOf(api: CIRISApiClient): ConnectorsBackend = object : ConnectorsBackend {
    override suspend fun list() = api.listConnectors()
    override suspend fun test(connectorId: String) = api.testConnector(connectorId)
    override suspend fun remove(connectorId: String): AgentRead<Any> = api.deleteConnector(connectorId)
}

/**
 * Drives the connectors section of the Adapters card (CSD-020 §7).
 *
 * Two acts, and what each one does NOT do is part of the contract:
 *  * **Test** asks the agent to run `SELECT 1` through the connector. A
 *    "success" the agent reports without running anything is kept as
 *    [ConnectorTestOutcome.NotRun], never as a pass.
 *  * **Remove** deletes the route's record. The agent's SQL tools keep their
 *    own copy until the agent restarts (`connectors.py:582-584`), so the
 *    screen confirms with that fact, not with "disconnected".
 *
 * There is no add here: the SQL adapter's wizard already takes the same
 * credential, and a second door onto one object is the duplication the card
 * rules forbid. There is no enable/disable either: the flag it sets is read by
 * nothing that uses the connection (`connectors.py:517-520`).
 *
 * It lives as long as the app, and what it holds belongs to one visit of the page.
 */
class AdapterConnectorsViewModel(private val backend: ConnectorsBackend) : ViewModel() {

    private val _list = MutableStateFlow<ConnectorsList>(ConnectorsList.Loading)
    val list: StateFlow<ConnectorsList> = _list.asStateFlow()

    private val _tests = MutableStateFlow<Map<String, AgentRead<ConnectorTestOutcome>?>>(emptyMap())
    /** The last test this session ran, by connector id; a null value is a test in flight. */
    val tests: StateFlow<Map<String, AgentRead<ConnectorTestOutcome>?>> = _tests.asStateFlow()

    private val _removeRefused = MutableStateFlow<Map<String, AgentRead<Nothing>>>(emptyMap())
    /** A removal the agent refused or that failed, by connector id. */
    val removeRefused: StateFlow<Map<String, AgentRead<Nothing>>> = _removeRefused.asStateFlow()

    /** The read of the list that was asked last; null until the section is drawn. */
    private var reading: Job? = null

    /** Counts the visits: what a press of an earlier one came to is not said on this one. */
    private var visit = 0

    /** The connectors whose removal is out. */
    private val removing = mutableSetOf<String>()

    /** The page was opened, or left. Nothing is asked before the section is drawn. A test still out is not sent again beside it. */
    fun startVisit() {
        visit++
        reading?.cancel()
        reading = null
        _list.value = ConnectorsList.Loading
        _tests.value = _tests.value.filterValues { it == null }
        _removeRefused.value = emptyMap()
    }

    /** The section is drawn: it asks once in a visit, however often it scrolls out and back in. */
    fun loadOnce() {
        if (reading == null) load()
    }

    /** The person refreshes the page. */
    fun refresh() {
        if (reading != null) load()
    }

    /** Asks for the list. An answer to an earlier ask is older than this one's, and is not waited for. */
    fun load() {
        reading?.cancel()
        _list.value = ConnectorsList.Loading
        reading = viewModelScope.launch {
            val list = connectorsListOf(backend.list())
            ensureActive()
            _list.value = list
        }
    }

    fun test(connectorId: String) {
        if (connectorId in _tests.value && _tests.value[connectorId] == null) return
        val sentOn = visit
        _tests.value = _tests.value + (connectorId to null)
        viewModelScope.launch {
            val outcome: AgentRead<ConnectorTestOutcome> = when (val r = backend.test(connectorId)) {
                is AgentRead.Ok -> AgentRead.Ok(connectorTestOutcome(r.value))
                AgentRead.AdminOnly -> AgentRead.AdminOnly
                is AgentRead.Failed -> r
            }
            _tests.value = if (sentOn == visit) _tests.value + (connectorId to outcome) else _tests.value - connectorId
            // The agent stores the result on its record; re-read so the
            // standing line and the test line come from the same answer.
            refresh()
        }
    }

    /** The person is asked before a removal: what the last one of this connector came to is no longer said. */
    fun clearRemoval(connectorId: String) {
        _removeRefused.value = _removeRefused.value - connectorId
    }

    fun remove(connectorId: String) {
        if (!removing.add(connectorId)) return
        val sentOn = visit
        _removeRefused.value = _removeRefused.value - connectorId
        viewModelScope.launch {
            val r = backend.remove(connectorId)
            removing -= connectorId
            if (sentOn == visit) when (r) {
                is AgentRead.Ok -> {
                    _removeRefused.value = _removeRefused.value - connectorId
                    _tests.value = _tests.value - connectorId
                }
                AgentRead.AdminOnly -> _removeRefused.value = _removeRefused.value + (connectorId to AgentRead.AdminOnly)
                is AgentRead.Failed -> {
                    PlatformLogger.w("AdapterConnectorsVM", "[remove] $connectorId: ${r.failure::class.simpleName} ${r.failure.detail?.let(::answerForLog).orEmpty()}")
                    _removeRefused.value = _removeRefused.value + (connectorId to r)
                }
            }
            refresh()
        }
    }
}
