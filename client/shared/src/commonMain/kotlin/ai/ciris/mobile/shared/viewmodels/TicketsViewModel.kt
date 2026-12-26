package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.SOPMetadataData
import ai.ciris.mobile.shared.api.TicketData
import ai.ciris.mobile.shared.api.TicketStatsData
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Filter options for tickets list.
 */
data class TicketsFilter(
    val status: String? = null,
    val ticketType: String? = null,
    val sop: String? = null,
    val searchQuery: String? = null,
    val limit: Int = 50
)

/**
 * A process a request can be made under. [about] is the answer to its own read, or null when that read failed: the
 * process is then drawn by its id, and can still be chosen.
 */
data class TicketProcess(val sop: String, val about: SOPMetadataData? = null)

/**
 * State for the Tickets screen. Its three reads stand apart: each has its own answer, or its own reason for having none.
 */
data class TicketsScreenState(
    val list: Reading<List<TicketData>> = Reading.Idle,
    val counts: Reading<TicketStatsData> = Reading.Idle,
    val processes: Reading<List<TicketProcess>> = Reading.Idle,
    val filter: TicketsFilter = TicketsFilter(),
    val isCreatingTicket: Boolean = false,
    /** The open row. It closes when the list is asked again: what it drew is then an old answer. */
    val selectedTicket: TicketData? = null,
    /** The process the open create form is for; null while no form is open. */
    val createFor: TicketProcess? = null,
    /** The AI assistant said no to the last request: said in the open form, which it was sent from. */
    val createResult: NotDone.Declined? = null,
    /**
     * What a request came to whose form is gone: said on the page above the list, and never in a form opened since. A form
     * closes when it is not known whether its request was made, and when the page is left.
     */
    val createResultOnPage: NotDone? = null,
) {
    /** The rows to draw: only those of the last answer, and none while a read is out or after it failed. */
    val tickets: List<TicketData> get() = list.answer().orEmpty()

    /** The list's empty state: only an answer that lists no ticket, never before the first read (CSD/3 §2.2). */
    fun showsEmpty(): Boolean = list.answer()?.isEmpty() == true

    /**
     * The types the second filter offers: those the AI assistant files under. Each process names its own; `dsar` is the
     * type of the four it always has, and its own proposals are filed under `proposal`.
     */
    val ticketTypes: List<String>
        get() = (listOf("dsar") + processes.answer().orEmpty().mapNotNull { it.about?.ticketType } + "proposal").distinct()

    /** The row for [fresh] replaced by the re-read copy; other rows untouched. */
    fun withTicket(fresh: TicketData): TicketsScreenState = copy(
        list = list.answer()?.let { rows -> Reading.Answered(rows.map { if (it.ticketId == fresh.ticketId) fresh else it }) } ?: list,
        // Only the ticket that is STILL open takes the re-read: a slow answer
        // for A landing after B was opened (or the detail closed) refreshes
        // A's row and leaves the selection where the person put it.
        selectedTicket = if (selectedTicket?.ticketId == fresh.ticketId) fresh else selectedTicket,
    )
}

/**
 * ViewModel for the Tickets screen.
 *
 * Features:
 * - Fetches tickets from /v1/tickets/
 * - Supports filtering by status, type, SOP
 * - Shows ticket statistics summary
 * - Displays supported SOPs
 */
class TicketsViewModel(
    private val apiClient: CIRISApiClient
) : ViewModel() {

    companion object {
        private const val TAG = "TicketsViewModel"
    }

    private fun log(level: String, method: String, message: String) {
        val fullMessage = "[$method] $message"
        when (level) {
            "DEBUG" -> PlatformLogger.d(TAG, fullMessage)
            "INFO" -> PlatformLogger.i(TAG, fullMessage)
            "WARN" -> PlatformLogger.w(TAG, fullMessage)
            "ERROR" -> PlatformLogger.e(TAG, fullMessage)
            else -> PlatformLogger.i(TAG, fullMessage)
        }
    }

    private fun logDebug(method: String, message: String) = log("DEBUG", method, message)
    private fun logInfo(method: String, message: String) = log("INFO", method, message)
    private fun logWarn(method: String, message: String) = log("WARN", method, message)

    // State
    private val _state = MutableStateFlow(TicketsScreenState())
    val state: StateFlow<TicketsScreenState> = _state.asStateFlow()
    private var dataLoadStarted = false

    init {
        logInfo("init", "TicketsViewModel initialized (data load deferred)")
    }

    /** The reads that are out. A new ask replaces its own; leaving the page ends all of them. */
    private var listJob: Job? = null
    private var countsJob: Job? = null
    private var processesJob: Job? = null
    private var detailJob: Job? = null

    /** Counts the forms, so that what a request came to is said in the form it was sent from, and closes no other. */
    private var form = 0

    /**
     * Start ticket data loading.
     * Must be called explicitly when the screen becomes visible.
     *
     * A visit starts with nothing read and both filters at All. What a request came to while nobody was here stays: it has
     * not been said yet.
     */
    fun startPolling() {
        val method = "startPolling"
        if (dataLoadStarted) {
            logDebug(method, "Data load already started, skipping")
            return
        }
        dataLoadStarted = true
        logInfo(method, "Starting ticket data loading")
        putBack(keepOutcome = true)
        readAll()
    }

    /**
     * Stop polling (for lifecycle management)
     */
    fun stopPolling() {
        val method = "stopPolling"
        logInfo(method, "Stopping ticket polling")
        dataLoadStarted = false
        putBack(keepOutcome = false)
    }

    /** Nothing of a visit is kept but a request that is still out: that one is not cancelled, and no second one is sent beside it. */
    private fun putBack(keepOutcome: Boolean) {
        listOf(listJob, countsJob, processesJob, detailJob).forEach { it?.cancel() }
        _state.update {
            TicketsScreenState(isCreatingTicket = it.isCreatingTicket, createResultOnPage = it.createResultOnPage.takeIf { keepOutcome })
        }
    }

    /**
     * Refresh all ticket data. What the last request came to goes with it: the list that is read now says.
     */
    fun refresh() {
        logInfo("refresh", "Refreshing tickets data")
        _state.update { it.copy(createResult = null, createResultOnPage = null) }
        readAll()
    }

    /** The list, the counts and the processes, asked together: none waits for another, and each has its own answer. */
    private fun readAll() {
        fetchTickets()
        fetchStats()
        fetchProcesses()
    }

    /**
     * Update filter and refetch tickets.
     */
    fun updateFilter(newFilter: TicketsFilter) {
        val method = "updateFilter"
        logInfo(method, "Filter changed: status=${newFilter.status}, type=${newFilter.ticketType}")
        _state.update { it.copy(filter = newFilter) }
        fetchTickets()
    }

    /**
     * Select a ticket for detail view — and re-read it (`GET /v1/tickets/{id}`),
     * because the expanded detail used to be drawn from the list, which nothing
     * refreshes after load (CSD-013). A failed re-read keeps the listed copy;
     * a re-read that lands after another ticket was opened updates its row
     * only ([TicketsScreenState.withTicket]).
     */
    fun selectTicket(ticket: TicketData?) {
        detailJob?.cancel()
        _state.update { it.copy(selectedTicket = ticket) }
        if (ticket == null) return
        detailJob = viewModelScope.launch {
            try {
                val fresh = apiClient.getTicket(ticket.ticketId)
                _state.update { it.withTicket(fresh) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logWarn("selectTicket", "Re-read of ${ticket.ticketId} failed: ${errorForLog(e)}")
            }
        }
    }

    /**
     * Filter by status.
     */
    fun filterByStatus(status: String?) {
        updateFilter(_state.value.filter.copy(status = status))
    }

    /**
     * Filter by ticket type.
     */
    fun filterByType(ticketType: String?) {
        updateFilter(_state.value.filter.copy(ticketType = ticketType))
    }

    /**
     * Search tickets by email.
     */
    fun search(query: String?) {
        updateFilter(_state.value.filter.copy(searchQuery = query))
    }

    private fun fetchTickets() {
        val method = "fetchTickets"
        val filter = _state.value.filter
        logDebug(method, "Fetching tickets: status=${filter.status}, type=${filter.ticketType}")

        listJob?.cancel()
        detailJob?.cancel()
        _state.update { it.copy(list = Reading.Pending, selectedTicket = null) }
        listJob = viewModelScope.launch {
            val read = readingOf {
                apiClient.listTickets(
                    sop = filter.sop,
                    ticketType = filter.ticketType,
                    statusFilter = filter.status,
                    email = filter.searchQuery,
                    limit = filter.limit
                )
            }
            logInfo(method, "Tickets: ${read.stateWord { "${it.size}" }}")
            _state.update { it.copy(list = read) }
        }
    }

    private fun fetchStats() {
        val method = "fetchStats"
        logDebug(method, "Fetching ticket stats")

        countsJob?.cancel()
        _state.update { it.copy(counts = Reading.Pending) }
        countsJob = viewModelScope.launch {
            val read = readingOf { apiClient.getTicketStats() }
            logInfo(method, "Stats: ${read.stateWord { "total=${it.total}, pending=${it.pending}" }}")
            _state.update { it.copy(counts = read) }
        }
    }

    /** The processes, and after them what each one says of itself. One whose own read fails is kept, without that. */
    private fun fetchProcesses() {
        val method = "fetchProcesses"
        logDebug(method, "Fetching supported SOPs")

        processesJob?.cancel()
        _state.update { it.copy(processes = Reading.Pending) }
        processesJob = viewModelScope.launch {
            val read = readingOf {
                apiClient.listSupportedSops().map { sop -> TicketProcess(sop, readingOf { apiClient.getSopMetadata(sop) }.answer()) }
            }
            logInfo(method, "Processes: ${read.stateWord { all -> "${all.size}, ${all.count { it.about == null }} without their own read" }}")
            _state.update { it.copy(processes = read) }
        }
    }

    /**
     * Show the create ticket dialog for a specific SOP. What a request from another form came to stays on the page.
     */
    fun showCreateTicketDialog(sop: String) {
        form++
        _state.update {
            it.copy(
                createFor = it.processes.answer().orEmpty().firstOrNull { process -> process.sop == sop } ?: TicketProcess(sop),
                createResult = null
            )
        }
    }

    /**
     * Hide the create ticket dialog.
     */
    fun hideCreateTicketDialog() {
        _state.update { it.copy(createFor = null, createResult = null) }
    }

    /**
     * Create a new ticket from an SOP. Sent once: while a request is out no second one is.
     *
     * Made: the form closes and everything is read again. A no: the form stays and says so. No answer: it is not known
     * whether the request was made, so the form closes, the page says that, and the list and the counts are read again.
     */
    fun createTicket(
        sop: String,
        email: String,
        userIdentifier: String? = null,
        notes: String? = null
    ) {
        val method = "createTicket"
        if (_state.value.isCreatingTicket) {
            logWarn(method, "A request is still out, not sending another")
            return
        }
        logInfo(method, "Creating ticket for SOP: $sop")
        _state.update { it.copy(isCreatingTicket = true, createResult = null, createResultOnPage = null) }
        val sentFrom = form

        viewModelScope.launch {
            val notDone = outcomeOf {
                val ticket = apiClient.createTicket(
                    sop = sop,
                    email = email,
                    userIdentifier = userIdentifier,
                    notes = notes
                )
                logInfo(method, "Ticket created: ${ticket.ticketId}")
            }
            if (notDone != null) logWarn(method, "Not confirmed: $notDone")

            _state.update {
                val itsForm = it.createFor != null && form == sentFrom
                val no = (notDone as? NotDone.Declined).takeIf { itsForm }
                it.copy(
                    isCreatingTicket = false,
                    createResult = no,
                    createResultOnPage = notDone.takeIf { no == null },
                    createFor = if (itsForm && no == null) null else it.createFor
                )
            }
            if (!dataLoadStarted) return@launch // nobody is here: the next visit asks for itself
            when (notDone) {
                null -> refresh()
                NotDone.NotKnown -> {
                    fetchTickets()
                    fetchStats()
                }
                is NotDone.Declined -> Unit
            }
        }
    }

    override fun onCleared() {
        logInfo("onCleared", "ViewModel cleared")
        super.onCleared()
    }
}
