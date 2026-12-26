package ai.ciris.mobile.shared.viewmodels

import ai.ciris.api.models.APIRole
import ai.ciris.api.models.UserDetail
import ai.ciris.api.models.UserSummary
import ai.ciris.api.models.WARole
import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.ui.screens.ReadFailure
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
 * Filter options for the Users list.
 */
data class UsersFilter(
    val search: String = "",
    val authType: String? = null,
    val apiRole: APIRole? = null,
    val waRole: WARole? = null,
    val isActive: Boolean? = null
)

/**
 * Pagination state.
 */
data class UsersPagination(
    val page: Int = 1,
    val pageSize: Int = 20,
    val totalPages: Int = 0,
    val totalItems: Int = 0
)

/**
 * State for the Users screen.
 */
data class UsersScreenState(
    /** The accounts of the last answer; empty while a read is out, after one that failed, and until one is asked. */
    val users: List<UserSummary> = emptyList(),
    /** The text in the search box; [UsersFilter.search] is the text the list was asked over. */
    val query: String = "",
    val filter: UsersFilter = UsersFilter(),
    val pagination: UsersPagination = UsersPagination(),
    val isLoading: Boolean = false,
    /** Why the list could not be read. */
    val failure: ReadFailure? = null,
    /** The list was asked for over [query]. Before that "No users found" would be a claim nobody checked. */
    val asked: Boolean = false,
    /** The account whose sheet is open, from the press of its row on. */
    val openedId: String? = null,
    val selectedUser: UserDetail? = null,
    /** Why the opened account could not be read; [ReadFailure.NotOnThisNode]: it is no longer there. */
    val detailFailure: ReadFailure? = null
)

/**
 * ViewModel for the Users screen.
 *
 * Features:
 * - Paginated user list from /v1/users
 * - Filtering by search, auth type, API role, WA role, active status
 * - User details view
 * - Role-based access (requires ADMIN+ to view)
 */
class UsersViewModel(
    private val apiClient: CIRISApiClient
) : ViewModel() {

    companion object {
        private const val TAG = "UsersViewModel"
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
    private fun logError(method: String, message: String) = log("ERROR", method, message)

    // State
    private val _state = MutableStateFlow(UsersScreenState())
    val state: StateFlow<UsersScreenState> = _state.asStateFlow()

    /** The one read of the list, and of the opened account, that is out: a new question lets go of the one before. */
    private var listJob: Job? = null
    private var detailJob: Job? = null

    init {
        logInfo("init", "UsersViewModel initialized - waiting for enter()")
    }

    /**
     * A visit starts with nothing read, no search and no filter (CSD-043), and asks for the first page.
     */
    fun enter() {
        val method = "enter"
        logInfo(method, "Loading users on screen entry")
        listJob?.cancel()
        detailJob?.cancel()
        _state.value = UsersScreenState()
        fetchUsers(page = 1)
    }

    /**
     * Refresh users list
     */
    fun refresh() {
        val method = "refresh"
        logInfo(method, "Refreshing users list")
        fetchUsers(page = 1)
    }

    /**
     * Update filter and refetch
     */
    fun updateFilter(newFilter: UsersFilter) {
        val method = "updateFilter"
        logInfo(method, "Filter changed: search=${newFilter.search.length} characters, authType=${newFilter.authType}, " +
                "apiRole=${newFilter.apiRole}, waRole=${newFilter.waRole}, isActive=${newFilter.isActive}")
        _state.update { it.copy(filter = newFilter) }
        fetchUsers(page = 1)
    }

    /**
     * The text in the box was edited: the list answered another one, and is let go of until the search is asked.
     */
    fun editSearch(query: String) {
        if (query == _state.value.query) return
        listJob?.cancel()
        _state.update {
            it.copy(
                query = query, users = emptyList(), pagination = UsersPagination(),
                isLoading = false, failure = null, asked = false
            )
        }
    }

    /**
     * Update search query
     */
    fun updateSearch(query: String) {
        val method = "updateSearch"
        logDebug(method, "Search: ${query.length} characters")
        _state.update { it.copy(query = query) }
        fetchUsers(page = 1)
    }

    /**
     * Go to a specific page
     */
    fun goToPage(page: Int) {
        val method = "goToPage"
        if (page < 1 || page > _state.value.pagination.totalPages) {
            logDebug(method, "Invalid page: $page")
            return
        }
        logInfo(method, "Going to page $page")
        fetchUsers(page)
    }

    /**
     * Go to next page
     */
    fun nextPage() {
        val current = _state.value.pagination.page
        val total = _state.value.pagination.totalPages
        if (current < total) {
            goToPage(current + 1)
        }
    }

    /**
     * Go to previous page
     */
    fun previousPage() {
        val current = _state.value.pagination.page
        if (current > 1) {
            goToPage(current - 1)
        }
    }

    /**
     * Select a user to view details: the sheet is open from the press on, and says what its read came to
     */
    fun selectUser(userId: String) {
        val method = "selectUser"
        logInfo(method, "Selecting user: $userId")

        detailJob?.cancel()
        _state.update { it.copy(openedId = userId, selectedUser = null, detailFailure = null) }
        detailJob = viewModelScope.launch {
            try {
                val user = apiClient.getUser(userId)
                logInfo(method, "Loaded user details: id=${user.userId}")
                _state.update { it.copy(selectedUser = user) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Failed to load user: ${errorForLog(e)}")
                _state.update { it.copy(detailFailure = whyNot(e)) }
            }
        }
    }

    /**
     * Clear selected user
     */
    fun clearSelection() {
        val method = "clearSelection"
        logDebug(method, "Clearing user selection")
        detailJob?.cancel()
        _state.update { it.copy(openedId = null, selectedUser = null, detailFailure = null) }
    }

    /**
     * Fetch [page] with the current filter and the text in the search box. The answer before it goes, rows and count
     * alike, and so does a read that is still out: it answers another question.
     */
    private fun fetchUsers(page: Int) {
        val method = "fetchUsers"

        listJob?.cancel()
        _state.update {
            it.copy(
                users = emptyList(), filter = it.filter.copy(search = it.query), pagination = UsersPagination(page = page),
                isLoading = true, failure = null, asked = true
            )
        }
        val filter = _state.value.filter
        val pagination = _state.value.pagination
        listJob = viewModelScope.launch {
            logDebug(method, "Fetching users: page=${pagination.page}, " +
                    "search=${filter.search.length} characters, authType=${filter.authType}, apiRole=${filter.apiRole}")

            try {
                val response = apiClient.listUsers(
                    page = pagination.page,
                    pageSize = pagination.pageSize,
                    search = filter.search.ifBlank { null },
                    authType = filter.authType,
                    apiRole = filter.apiRole,
                    waRole = filter.waRole,
                    isActive = filter.isActive
                )

                logInfo(method, "Loaded ${response.items.size} users (total: ${response.total}, page ${response.page}/${response.pages})")

                _state.update {
                    it.copy(
                        users = response.items,
                        pagination = UsersPagination(
                            page = response.page,
                            pageSize = response.pageSize,
                            totalPages = response.pages,
                            totalItems = response.total
                        ),
                        isLoading = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Failed to fetch users: ${errorForLog(e)}")
                _state.update { it.copy(isLoading = false, failure = whyNot(e)) }
            }
        }
    }

    /** Why a read here gave none. The AI assistant's 403 names no reason: this account may not list the accounts. */
    private fun whyNot(e: Exception): ReadFailure =
        if (e is AnsweredError && e.status == 403 && e.refusal.reasonId == null) ReadFailure.Refused("mobile.users_not_allowed", e.message)
        else ReadFailure.of(e)

    override fun onCleared() {
        logInfo("onCleared", "ViewModel cleared")
        super.onCleared()
    }
}
