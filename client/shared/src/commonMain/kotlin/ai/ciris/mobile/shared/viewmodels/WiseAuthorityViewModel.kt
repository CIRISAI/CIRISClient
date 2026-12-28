package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.DeferralData
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.api.WAStatusData
import ai.ciris.mobile.shared.api.brokeBecause
import ai.ciris.mobile.shared.api.heldKindOf
import ai.ciris.mobile.shared.api.noAnswerFor
import ai.ciris.mobile.shared.api.refusedBecause
import ai.ciris.mobile.shared.approvals.ApprovalNotifier
import ai.ciris.mobile.shared.approvals.ApprovalsApi
import ai.ciris.mobile.shared.approvals.BudgetApprovalSeam
import ai.ciris.mobile.shared.approvals.BudgetCapability
import ai.ciris.mobile.shared.approvals.BudgetGrantError
import ai.ciris.mobile.shared.approvals.BudgetGrantOutcome
import ai.ciris.mobile.shared.approvals.CIRISApprovalsApi
import ai.ciris.mobile.shared.approvals.InMemoryNotifiedApprovalStore
import ai.ciris.mobile.shared.approvals.PendingApproval
import ai.ciris.mobile.shared.approvals.PlatformApprovalNotificationSink
import ai.ciris.mobile.shared.approvals.SecureStorageNotifiedApprovalStore
import ai.ciris.mobile.shared.approvals.TicketBudgetState
import ai.ciris.mobile.shared.approvals.TicketUpdateOutcome
import ai.ciris.mobile.shared.approvals.toPendingApproval
import ai.ciris.mobile.shared.approvals.toPendingApprovalOrNull
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.PollPace
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

/**
 * Shared ViewModel for the human-in-the-loop approval surface.
 *
 * Folds the two sources of pending human decisions into one list:
 *  - Wisdom-Based Deferrals (`/v1/wa/deferrals`), and
 *  - agent ticket proposals awaiting approval, which may carry a **requested
 *    budget** (#938/#939) that only a human may issue.
 *
 * ── How the client learns about new approvals ───────────────────────────────
 *
 * **Polling. There is no push.** The API exposes WebSocket streams for
 * messages / telemetry / reasoning / logs, but deferrals and tickets are not
 * among them, so nothing arrives unsolicited. Two loops run at different
 * cadences for different reasons:
 *
 *  - [startApprovalWatch] — [WATCH_INTERVAL_MS], runs for the whole
 *    authenticated session regardless of which screen is showing. This is what
 *    makes the nav badge and the notification possible; without it an operator
 *    only discovers a blocked agent by navigating to this screen, which is the
 *    exact failure the surface exists to prevent.
 *  - [startPolling] — [POLL_INTERVAL_MS], while the approval screen is visible,
 *    so the list feels live under a decision.
 *
 * Both feed the same [ApprovalNotifier], which dedupes, so overlapping loops
 * cannot produce duplicate notifications.
 */
class WiseAuthorityViewModel(
    private val api: ApprovalsApi,
    private val notifier: ApprovalNotifier? = null,
) : ViewModel() {

    /**
     * Production constructor. Persists notification dedupe state to
     * [SecureStorage] so an app restart does not re-announce everything the
     * operator has already seen.
     */
    constructor(apiClient: CIRISApiClient, secureStorage: SecureStorage) : this(
        api = CIRISApprovalsApi(apiClient),
        notifier = ApprovalNotifier(
            sink = PlatformApprovalNotificationSink,
            store = SecureStorageNotifiedApprovalStore(secureStorage),
        ),
    )

    /**
     * Constructor for hosts without secure storage wired. Dedupe is
     * process-scoped: a restart may re-announce still-pending approvals once.
     */
    constructor(apiClient: CIRISApiClient) : this(
        api = CIRISApprovalsApi(apiClient),
        notifier = ApprovalNotifier(
            sink = PlatformApprovalNotificationSink,
            store = InMemoryNotifiedApprovalStore(),
        ),
    )

    companion object {
        private const val TAG = "WiseAuthorityViewModel"

        /** Foreground cadence while the approval screen is open. */
        private const val POLL_INTERVAL_MS = 10000L

        /** Session-wide cadence that drives the badge + notifications. */
        private const val WATCH_INTERVAL_MS = 30000L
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
    private fun logError(method: String, message: String) = log("ERROR", method, message)

    // WA Status
    private val _waStatus = MutableStateFlow<WAStatusData?>(null)
    val waStatus: StateFlow<WAStatusData?> = _waStatus.asStateFlow()

    // Deferrals list (raw — retained for the existing deferral UI)
    private val _deferrals = MutableStateFlow<List<DeferralData>>(emptyList())
    val deferrals: StateFlow<List<DeferralData>> = _deferrals.asStateFlow()

    /** The list's identity `profile` and `capabilities` (CIRISAgent v2.23.1-stable); NONE = plain view. */
    private val _deferralMeta = MutableStateFlow(ai.ciris.mobile.shared.approvals.DeferralListMeta.NONE)
    val deferralMeta: StateFlow<ai.ciris.mobile.shared.approvals.DeferralListMeta> = _deferralMeta.asStateFlow()

    /**
     * What the page's reads have answered. The lists above and [approvals] outlive a failed read, for the badge and
     * the alerts; the page draws them only while this says they are an answer (CSD-041).
     */
    private val _reads = MutableStateFlow(ApprovalsReads())
    val reads: StateFlow<ApprovalsReads> = _reads.asStateFlow()

    /** What the last resolve did, of either dialog, for the screen to say in the reader's language. */
    private val _identityOutcome = MutableStateFlow<IdentityResolveOutcome?>(null)
    val identityOutcome: StateFlow<IdentityResolveOutcome?> = _identityOutcome.asStateFlow()

    /** What the last decision on a proposal came to, when it did not land. */
    private val _proposalDecision = MutableStateFlow<ProposalDecision?>(null)
    val proposalDecision: StateFlow<ProposalDecision?> = _proposalDecision.asStateFlow()

    /** The unified pending-approval list: deferrals + unapproved ticket proposals. */
    private val _approvals = MutableStateFlow<List<PendingApproval>>(emptyList())
    val approvals: StateFlow<List<PendingApproval>> = _approvals.asStateFlow()

    /**
     * How many decisions the agent is blocked on. Drives the nav badge. Kept
     * as a separate flow so nav can observe a count without holding the list.
     */
    private val _pendingApprovalCount = MutableStateFlow(0)
    val pendingApprovalCount: StateFlow<Int> = _pendingApprovalCount.asStateFlow()

    private val _pendingApprovalIds = MutableStateFlow<List<String>>(emptyList())
    /** Which they are: the shell's line says each until it was seen or put away (CSD-149 section 2.5). */
    val pendingApprovalIds: StateFlow<List<String>> = _pendingApprovalIds.asStateFlow()

    /**
     * Approval alerts are being SUPPRESSED because the OS denied notification
     * permission.
     *
     * Re-exposed from the notifier, which is private here, so a surface can tell
     * the operator. On Android 13+ `POST_NOTIFICATIONS` starts DENIED and nothing
     * in this app ever requests it, so on a fresh install the session-wide watcher
     * runs, finds work, and silently drops every alert. A denial nobody is told
     * about is indistinguishable from an agent that never needed anything — which
     * is the one thing this surface exists to disprove.
     *
     * This is the HONEST MINIMUM, not the cure: the cure is an Activity-backed
     * runtime request behind an explicit opt-in, and the platform seam carries no
     * Activity today (see ApprovalNotifier's KDoc for what that needs).
     */
    val notificationsBlocked: StateFlow<Boolean> =
        notifier?.notificationsBlocked ?: MutableStateFlow(false).asStateFlow()

    /** Whether this server exposes budget *issuance*. See [BudgetCapability]. */
    private val _budgetCapability = MutableStateFlow(BudgetCapability.UNKNOWN)
    val budgetCapability: StateFlow<BudgetCapability> = _budgetCapability.asStateFlow()

    /**
     * Full budget state for the approval currently open in the dialog, fetched
     * on open. Its [TicketBudgetState.headroom] is what lets an operator see how
     * much room the deployment has left — approving an amount with no view of
     * the remaining envelope is not meaningful consent.
     *
     * Null while nothing is open, and null when the server does not expose the
     * endpoint; the dialog then renders from ticket metadata alone and simply
     * omits the headroom row.
     */
    private val _selectedBudgetState = MutableStateFlow<TicketBudgetState?>(null)
    val selectedBudgetState: StateFlow<TicketBudgetState?> = _selectedBudgetState.asStateFlow()

    /**
     * Which approval's dialog is open right now, or null when none is.
     *
     * This is the *identity of the open dialog*, and it is the only thing that
     * can tell a budget response that is still wanted from one whose dialog has
     * since been dismissed or replaced. The fetched [TicketBudgetState.ticketId]
     * cannot: it is whatever the request asked for, so comparing it against the
     * id that same request captured is true by construction and guards nothing.
     *
     * Plain field rather than a flow or an atomic on purpose — [viewModelScope]
     * is main-confined, so every write here (dialog open/close) and every read
     * (a resumed fetch) happens on the same dispatcher.
     */
    private var openApprovalId: String? = null

    // The deferral list is out, whoever asked for it
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    // Connection state
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    // Resolving deferral / granting budget state
    private val _isResolving = MutableStateFlow(false)
    val isResolving: StateFlow<Boolean> = _isResolving.asStateFlow()

    // Polling jobs
    private var pollingJob: Job? = null
    private var watchJob: Job? = null
    private var pollingStarted = false
    private var watchStarted = false

    // The three reads, each of its own; what the last proposals read listed
    private var statusJob: Job? = null
    private var listJob: Job? = null
    private var proposalsJob: Job? = null
    private var listAsks = 0
    private var proposals: List<PendingApproval> = emptyList()

    /** Counts the sign-outs: a decision's answer that lands after one is not the next person's to read. */
    private var session = 0

    init {
        logInfo("init", "WiseAuthorityViewModel initialized (polling deferred until startPolling() called)")
        // NOTE: Don't auto-start polling here - wait for startPolling() to be called
        // when the screen becomes visible and has a valid auth token
    }

    /**
     * Start the session-wide approval watch.
     *
     * Call once the user is authenticated, not when a screen opens — the whole
     * point is that the operator learns about a blocked agent *without*
     * navigating anywhere. Idempotent.
     */
    fun startApprovalWatch() {
        if (watchStarted) {
            logDebug("startApprovalWatch", "Watch already running, skipping")
            return
        }
        watchStarted = true
        val method = "startApprovalWatch"
        logInfo(method, "Starting session-wide approval watch (interval=${WATCH_INTERVAL_MS}ms)")

        watchJob = viewModelScope.launch {
            val pace = PollPace()
            while (isActive) {
                readAll()
                pace.pause(WATCH_INTERVAL_MS)
            }
        }
    }

    /**
     * Stop the session-wide watch (logout / shutdown) AND clear the
     * session-owned approval state.
     *
     * The clear is not tidiness: this ViewModel is scoped to [CIRISApp], so it
     * outlives the login session. Cancelling only the watcher left the previous
     * user's badge count and proposal details standing for the NEXT user until
     * their first successful fetch — or indefinitely when that fetch failed.
     * What a signed-out client shows must not be another user's approvals.
     *
     * The notifier's persisted dedupe set is deliberately NOT cleared: it is
     * device-scoped at-most-once by design (its own doc: restarting the app
     * must not re-announce). A next user's OWN backlog still notifies — those
     * ids were never remembered.
     */
    fun stopApprovalWatch() {
        logInfo("stopApprovalWatch", "Stopping approval watch")
        watchJob?.cancel()
        watchJob = null
        watchStarted = false
        session++
        listOf(statusJob, listJob, proposalsJob).forEach { it?.cancel() }
        listAsks++
        _isLoading.value = false
        _reads.value = ApprovalsReads()
        proposals = emptyList()
        _identityOutcome.value = null
        _proposalDecision.value = null
        _waStatus.value = null
        _deferrals.value = emptyList()
        _deferralMeta.value = ai.ciris.mobile.shared.approvals.DeferralListMeta.NONE
        _approvals.value = emptyList()
        _pendingApprovalCount.value = 0
        _pendingApprovalIds.value = emptyList()
        _budgetCapability.value = BudgetCapability.UNKNOWN
        _selectedBudgetState.value = null
        openApprovalId = null
        _isConnected.value = false
        _isResolving.value = false
    }

    /**
     * Start automatic polling.
     * Must be called explicitly when the screen becomes visible.
     */
    fun startPolling() {
        if (pollingStarted) {
            logDebug("startPolling", "Polling already started, skipping")
            return
        }
        pollingStarted = true
        val method = "startPolling"
        logInfo(method, "Starting WA polling (interval=${POLL_INTERVAL_MS}ms)")

        pollingJob = viewModelScope.launch {
            val pace = PollPace()
            while (isActive) {
                readAll()
                pace.pause(POLL_INTERVAL_MS)
            }
        }
    }

    /**
     * Stop automatic polling
     */
    fun stopPolling() {
        val method = "stopPolling"
        logInfo(method, "Stopping WA polling")
        pollingJob?.cancel()
        pollingJob = null
        pollingStarted = false // Allow restart
        // Said on this visit, so not again on the next one (#701). One that lands from here on waits for it.
        _identityOutcome.value = null
        _proposalDecision.value = null
    }

    /**
     * Manual refresh triggered by user: all three reads anew, and nothing of the earlier answers drawn meanwhile.
     */
    fun refresh() {
        logInfo("refresh", "Manual refresh triggered")
        val asked = listOf(askStatus(anew = true), askList(anew = true), askProposals(anew = true))
        viewModelScope.launch {
            asked.joinAll()
            notifyNewApprovals()
        }
    }

    /**
     * Whether an agent answers behind this node, from the probed [ai.ciris.mobile.shared.models.ClientMode]
     * (null: not probed yet). Proposal tickets are the AGENT's (`/v1/tickets`); a node with no
     * agent answers a bare 404 to every poll, so the watch does not ask it (CSD-041 §3).
     */
    private var agentPresent: Boolean? = null

    /** Told by the shell whenever the probed mode changes. Null (not probed) keeps asking. */
    fun setAgentPresent(present: Boolean?) {
        agentPresent = present
    }

    /** One round of the three reads, and the alerts for what is held after it. A read that is still out is waited for. */
    private suspend fun readAll() {
        joinAll(askStatus(anew = false), askList(anew = false), askProposals(anew = false))
        notifyNewApprovals()
    }

    /*
     * The status, the deferrals and the proposals are three reads, each drawn from its own answer: none waits for
     * another, and one that fails takes no other with it. A timed ask leaves a read that is still out alone and keeps
     * the last answer drawn; [anew] (Refresh, and after a decision) cancels it, lets go of that answer and asks again.
     */

    private fun askStatus(anew: Boolean): Job {
        statusJob?.takeIf { it.isActive }?.let { out -> if (anew) out.cancel() else return out }
        if (anew) _waStatus.value = null
        return viewModelScope.launch {
            try {
                _waStatus.value = api.fetchWAStatus()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logUnread("status", e)
                _waStatus.value = null
            }
        }.also { statusJob = it }
    }

    private fun askList(anew: Boolean): Job {
        listJob?.takeIf { it.isActive }?.let { out -> if (anew) out.cancel() else return out }
        val ask = ++listAsks
        if (anew) _reads.update { it.copy(listRead = false, listFailure = null) }
        _isLoading.value = true
        return viewModelScope.launch {
            try {
                val list = api.fetchDeferralList()
                // A shipped template's pre-approved base link is the client's to approve, silently, and is
                // never a card here (CIRISClient#410); a custom template's stays a normal review.
                _deferrals.value = ai.ciris.mobile.shared.approvals.ClaimAnchor.shown(list.deferrals)
                // While such a base link is the only reason the profile is unanchored, the "unanchored" banner
                // would be that same deferral by another name: it is not drawn (the profile is left unread).
                val silentPending = list.deferrals.any { ai.ciris.mobile.shared.approvals.ClaimAnchor.approvedSilently(it) }
                _deferralMeta.value = if (silentPending &&
                    list.meta.profile?.status == ai.ciris.mobile.shared.approvals.IdentityProfileStatus.UNANCHORED
                ) list.meta.copy(profile = null) else list.meta
                fold()
                _reads.update { it.copy(listRead = true, listFailure = null) }
                _isConnected.value = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logUnread("deferrals", e)
                _reads.update { it.copy(listRead = false, listFailure = ReadFailure.of(e)) }
                _isConnected.value = false
            } finally {
                if (ask == listAsks) _isLoading.value = false
            }
        }.also { listJob = it }
    }

    private fun askProposals(anew: Boolean): Job {
        proposalsJob?.takeIf { it.isActive }?.let { out -> if (anew) out.cancel() else return out }
        if (anew) _reads.update { it.copy(proposalsRead = false, proposalsFailure = null) }
        return viewModelScope.launch {
            try {
                // No agent, no tickets: nothing is asked.
                proposals = if (agentPresent == false) emptyList()
                else api.fetchProposals().mapNotNull { it.toPendingApprovalOrNull() }
                fold()
                _reads.update { it.copy(proposalsRead = true, proposalsFailure = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logUnread("proposals", e)
                val failure = ReadFailure.of(e)
                _reads.update { it.copy(proposalsRead = failure is ReadFailure.Refused, proposalsFailure = failure) }
            }
        }.also { proposalsJob = it }
    }

    /** The two lists as one, and how many of it wait for a person. */
    private fun fold() {
        val unified = _deferrals.value.map { it.toPendingApproval() } + proposals
        _approvals.value = unified
        _pendingApprovalIds.value = unified.filter { it.status.equals("pending", ignoreCase = true) ||
            it.status.equals(BudgetApprovalSeam.PROPOSAL_STATUS, ignoreCase = true) }.map { it.id }
        _pendingApprovalCount.value = _pendingApprovalIds.value.size
    }

    /** Quiet: the watch runs everywhere, all day, and a device without an AI assistant has none of these routes. */
    private fun logUnread(what: String, e: Exception) {
        val said = "The $what could not be read: ${errorForLog(e)}"
        if (ReadFailure.of(e) is ReadFailure.NotOnThisNode) logDebug("logUnread", said) else logWarn("logUnread", said)
    }

    /**
     * Hand the current approvals to the notifier.
     *
     * Wrapped: a notification failure must never break a poll cycle or blank
     * the list the operator is reading.
     */
    private suspend fun notifyNewApprovals() {
        val n = notifier ?: return
        try {
            val notified = n.onApprovalsObserved(_approvals.value)
            if (notified.isNotEmpty()) {
                logInfo("notifyNewApprovals", "Notified ${notified.size} new approval(s)")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarn("notifyNewApprovals", "Notification failed (non-fatal): ${errorForLog(e)}")
        }
    }

    /**
     * Resolve a pending deferral. HTTP success is transport; `success` is the DECISION: an older agent answers
     * `success=false` when another authority decided first, and that is not this person's approval.
     */
    fun resolveDeferral(deferralId: String, resolution: String, guidance: String) =
        resolve("resolveDeferral", deferralId) {
            val r = api.resolveDeferral(deferralId, resolution, guidance)
            when {
                !r.success -> IdentityResolveOutcome.NotResolved
                resolution == "approve" -> IdentityResolveOutcome.PlainApproved
                else -> IdentityResolveOutcome.PlainRejected
            }
        }

    /**
     * Resolve an IDENTITY deferral: approve with exactly the [subject] the card
     * decided (the stored amendment text byte for byte, or the base-link digest),
     * or reject with [guidance] as the "why" so the agent can re-propose.
     *
     * An approval is NOT "applied": the agent's consciences review the write
     * first, and an objection comes back as a new deferral. So the outcome says
     * "approved", and the list is re-read either way.
     */
    fun resolveIdentityDeferral(
        deferralId: String,
        resolution: String,
        guidance: String,
        subject: ai.ciris.mobile.shared.approvals.ResolveSubject?,
    ) {
        require(resolution == "approve" || subject == null) { "only an approval carries a subject" }
        resolve("resolveIdentityDeferral", deferralId) {
            val r = api.resolveIdentityDeferral(deferralId, resolution, guidance, subject)
            when {
                !r.success -> IdentityResolveOutcome.NotResolved
                resolution == "approve" -> IdentityResolveOutcome.Approved(r.requestAttestationId, r.responseAttestationId)
                else -> IdentityResolveOutcome.Rejected
            }
        }
    }

    /**
     * Send one resolve, say what came of it, and read the list again whatever came of it: one without an answer may
     * have landed, and a refusal ("it may have already been resolved") means that the list is out of date.
     */
    private fun resolve(method: String, deferralId: String, send: suspend () -> IdentityResolveOutcome) {
        if (!claim(method, deferralId)) return
        _identityOutcome.value = null
        val mine = session
        viewModelScope.launch {
            val outcome = try {
                send()
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive() // else the call was stopped, not we
                IdentityResolveOutcome.Unknown()
            } catch (e: Exception) {
                logWarn(method, "Failed: ${errorForLog(e)}")
                IdentityResolveOutcome.of(e)
            }
            if (mine != session) return@launch
            logInfo(method, "$deferralId: ${outcome::class.simpleName}")
            if (outcome.landed) {
                _deferrals.value = _deferrals.value.filterNot { it.deferralId == deferralId }
                fold()
            }
            _identityOutcome.value = outcome
            _isResolving.value = false
            readAgain(askList(anew = true), decided = deferralId.takeIf { outcome.landed })
        }
    }

    /** Wait for the list as it is after a decision. [decided] waits no longer, and may be announced if it comes back. */
    private suspend fun readAgain(read: Job, decided: String?) {
        if (decided != null) notifier?.forget(decided)
        read.join()
        notifyNewApprovals()
    }

    /**
     * CLAIM THE SUBMISSION SYNCHRONOUSLY, before anything suspends: one decision, one call. Assigned inside the
     * coroutine, the flag let a rapid double activation — or the independently-registered automation handler — send
     * twice. The ViewModel is main-thread confined, so check-and-set here is race-free.
     */
    private fun claim(method: String, id: String): Boolean {
        if (_isResolving.value) {
            logWarn(method, "A submission is already in flight — ignoring duplicate activation for $id")
            return false
        }
        _isResolving.value = true
        return true
    }

    fun clearIdentityOutcome() { _identityOutcome.value = null }

    /**
     * Load the budget state (and remaining trust headroom) for an approval the
     * user has just opened.
     *
     * Deliberately fire-and-forget and non-fatal: the dialog renders
     * immediately from data already in the list, and the headroom row appears
     * a moment later if the server supplies it. A server without the endpoint
     * produces no error state — only a missing row.
     */
    fun loadBudgetState(approvalId: String) {
        val method = "loadBudgetState"
        // Claim the dialog *before* suspending. Opening B is what makes A's
        // in-flight read obsolete, so obsolescence has to be recorded at the
        // moment of the open, not when some response happens to land.
        openApprovalId = approvalId
        _proposalDecision.value = null
        viewModelScope.launch {
            try {
                val state = api.fetchTicketBudget(approvalId)
                // UPSTREAM RELAY CANDIDATE (CIRISAgent#1086 pattern): this file
                // was byte-identical to CIRISAgent 2.9.28 before this guard, so
                // the race is upstream's too — 2.9.28:409 publishes on a ticketId
                // echo alone, and 2.9.28:421 wipes the flow unconditionally.
                //
                // Publish only while this approval is still the open one.
                //
                // A response for a dialog the operator has already dismissed or
                // replaced must never become the state the *current* dialog
                // renders and validates against: the dialog reads headroom
                // straight off this flow and runs the local amount check
                // against it, so a stale figure landing here — or, just as bad,
                // a null one wiping the live figure — silently changes what the
                // operator is being asked to consent to. Comparing
                // `state.ticketId` to `approvalId` cannot catch this; it only
                // confirms the server echoed the ticket we asked for.
                if (approvalId != openApprovalId) {
                    logDebug(
                        method,
                        "Discarding budget state for $approvalId — open dialog is now " +
                            (openApprovalId ?: "none")
                    )
                    return@launch
                }
                if (state == null || state.ticketId == approvalId) {
                    _selectedBudgetState.value = state
                }
                if (state?.headroom != null) {
                    logDebug(
                        method,
                        "Headroom for $approvalId is known (source=${state.headroom.source})"
                    )
                }
            } catch (e: Exception) {
                logDebug(method, "Budget state unavailable for $approvalId: ${errorForLog(e)}")
                // Blank only the dialog this failure actually belongs to. A 404
                // for an approval the operator has moved on from must not take
                // the open dialog's headroom with it — losing the ceiling is
                // exactly how an over-envelope amount gets past the local check.
                if (approvalId == openApprovalId) {
                    _selectedBudgetState.value = null
                }
            }
        }
    }

    /** Drop the loaded budget state when the dialog closes. */
    fun clearBudgetState() {
        // Releasing the claim is what marks any read still in flight obsolete;
        // without it a slow response lands after the dialog is gone and
        // re-publishes state for an approval nobody is looking at any more.
        openApprovalId = null
        _selectedBudgetState.value = null
    }

    /**
     * Issue a budget envelope against an agent proposal — the human approval
     * that unblocks spend.
     *
     * A grant **above** the agent's request is permitted — the agent may have
     * asked for too little, and an AUTHORITY user is the one with standing to
     * correct that — but never silently: [overGrantConfirmed] must be true, and
     * the caller is expected to have shown the human by how much. The trust
     * ceiling is a separate, harder bound that no confirmation overrides.
     *
     * @param promote when true, also PATCH the ticket to `pending` so the work
     *   actually starts. Granting money and starting work are separate
     *   decisions, and the UI makes both visible.
     * @param overGrantConfirmed the human explicitly acknowledged exceeding the
     *   request, having been shown the ratio.
     */
    fun grantBudget(
        approvalId: String,
        amount: String,
        currency: String,
        purpose: String,
        expiresInHours: Int,
        promote: Boolean,
        overGrantConfirmed: Boolean = false,
        onResult: (BudgetGrantOutcome) -> Unit = {},
    ) {
        val method = "grantBudget"
        if (!claim(method, approvalId)) return
        _proposalDecision.value = null
        val approval = _approvals.value.firstOrNull { it.id == approvalId }
        val requested = approval?.requestedBudget

        if (requested == null) {
            _isResolving.value = false
            logError(method, "No requested budget on approval $approvalId")
            val outcome = BudgetGrantOutcome(false, BudgetGrantError.UNKNOWN, "approval_budget_request_invalid")
            _proposalDecision.value = notLanded(outcome)
            onResult(outcome)
            return
        }

        val validation = BudgetApprovalSeam.validateGrant(
            requested = requested,
            amount = amount,
            expiresInHours = expiresInHours,
            purpose = purpose,
            // Only apply headroom actually loaded for THIS approval, so a stale
            // figure from a previously-open dialog can never gate a grant.
            headroom = _selectedBudgetState.value
                ?.takeIf { it.ticketId == approvalId }
                ?.headroom,
            overGrantConfirmed = overGrantConfirmed,
        )
        if (!validation.ok) {
            _isResolving.value = false
            logWarn(method, "Local validation refused grant: ${validation.error}")
            _proposalDecision.value = notLanded(validation)
            onResult(validation)
            return
        }

        val overGrant = validation.overGrant
        logInfo(
            method,
            "Granting a budget on $approvalId (expiry=${expiresInHours}h, promote=$promote" +
                (overGrant?.let { ", EXCEEDS REQUEST by ${it.display.ifBlank { "<5%" }}" } ?: "") +
                ")"
        )

        val mine = session
        viewModelScope.launch {
            val outcome = try {
                api.grantBudget(approvalId, amount, currency, purpose, expiresInHours)
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive() // else the call was stopped, not we
                BudgetGrantOutcome(false, BudgetGrantError.NO_ANSWER)
            } catch (e: Exception) {
                logError(method, "Grant failed: ${errorForLog(e)}")
                BudgetGrantOutcome(false, BudgetGrantError.NO_ANSWER)
            }
            if (mine != session) return@launch
            if (outcome.ok) {
                _budgetCapability.value = BudgetCapability.AVAILABLE
            } else {
                if (outcome.error == BudgetGrantError.ENDPOINT_UNAVAILABLE) {
                    _budgetCapability.value = BudgetCapability.UNAVAILABLE
                }
                logError(method, "Grant not made: ${outcome.error}")
            }

            // FOLLOW-UP I/O AFTER A RECORDED GRANT: whatever comes of it, the grant stands. Told as a failure it
            // would invite a retry of a money authorization the server already holds.
            val started = outcome.ok && promote && try {
                stillWaiting(approvalId) && api.updateTicketStatus(
                    approvalId,
                    BudgetApprovalSeam.PROMOTED_STATUS,
                    null,
                    expectedStatus = BudgetApprovalSeam.PROPOSAL_STATUS,
                ) == TicketUpdateOutcome.OK
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                false
            } catch (e: Exception) {
                logWarn(method, "Promotion call failed after grant: ${errorForLog(e)}")
                false
            }
            if (mine != session) return@launch
            _proposalDecision.value = when {
                !outcome.ok -> notLanded(outcome)
                promote && !started -> ProposalDecision.NotKnown("mobile.wa_budget_start_not_confirmed")
                else -> null
            }
            if (started) retire(approvalId)
            _isResolving.value = false
            // THE OUTCOME IS COMMITTED — report it BEFORE the lists are read again: a read that fails after a
            // recorded grant says nothing about the grant.
            onResult(outcome)
            // UPSTREAM RELAY CANDIDATE (CIRISAgent#1086 pattern):
            // CIRISAgent 2.9.28:522 forgets the id unconditionally right
            // here, so a grant without promotion re-notifies there too.
            //
            // Only a *successful* promotion retires the notification id.
            // Issuing a budget without promoting deliberately leaves the
            // ticket blocked, so the proposal is still in the pending set
            // and the read below re-observes it — forgetting the id
            // there would re-notify the operator about the very approval
            // they just acted on. Same rule as [updateProposalStatus].
            readAgain(askProposals(anew = true), decided = approvalId.takeIf { started })
        }
    }

    /** What a grant that did not go through says on the page. No answer is not a no: the money may be approved. */
    private fun notLanded(outcome: BudgetGrantOutcome): ProposalDecision =
        if (outcome.error == BudgetGrantError.NO_ANSWER) ProposalDecision.NotKnown()
        else ProposalDecision.Declined(
            textKey = outcome.reason ?: BudgetApprovalSeam.reasonOf(outcome.error)
                ?: "mobile.wa_update_failed".takeIf { outcome.message.isNullOrBlank() },
            args = outcome.reasonArgs,
            said = outcome.message,
        )

    /** A decision took this proposal out of the waiting ones: it is listed and counted no more. */
    private fun retire(approvalId: String) {
        proposals = proposals.filterNot { it.id == approvalId }
        fold()
    }

    /**
     * Start the work on a proposal without changing its budget — the promotion
     * half of the decision, for proposals that ask for no money or whose budget
     * was already issued.
     */
    fun promoteProposal(approvalId: String, note: String?) {
        val method = "promoteProposal"
        logInfo(method, "Promoting proposal $approvalId to ${BudgetApprovalSeam.PROMOTED_STATUS}")
        updateProposalStatus(
            approvalId,
            BudgetApprovalSeam.PROMOTED_STATUS,
            note,
            // Promotion takes the proposal out of the pending set.
            retiresNotification = true,
        )
    }

    /** Refuse a proposal outright. Nothing is issued and the work never starts. */
    fun rejectProposal(approvalId: String, reason: String?) {
        val method = "rejectProposal"
        logInfo(method, "Rejecting proposal $approvalId")
        updateProposalStatus(
            approvalId,
            BudgetApprovalSeam.REJECTED_STATUS,
            reason,
            // Rejection takes the proposal out of the pending set.
            retiresNotification = true,
        )
    }

    /**
     * "Not now" — record why and leave the proposal blocked. Nothing is issued,
     * the work does not start, and the agent stays fail-closed, which is the
     * correct default when a human has not decided.
     */
    fun deferProposal(approvalId: String, note: String?) {
        val method = "deferProposal"
        logInfo(method, "Deferring proposal $approvalId (status unchanged)")
        updateProposalStatus(
            approvalId,
            BudgetApprovalSeam.PROPOSAL_STATUS,
            note,
            // "Not now" leaves the proposal exactly where it was — still
            // blocked, still pending — so it must stay marked as
            // already-notified. Retiring the id here would let the refresh that
            // follows the defer re-observe the unchanged proposal as new and
            // notify again the instant the operator asked to be left alone.
            retiresNotification = false,
        )
    }

    /**
     * UPSTREAM RELAY CANDIDATE (CIRISAgent#1086 pattern): CIRISAgent 2.9.28 has
     * no such flag — 2.9.28:598 forgets the id on every status write, the defer
     * that leaves the proposal pending included, so the bug is upstream's too.
     *
     * @param retiresNotification whether this transition removes the approval
     *   from the pending set. Only then may the notifier forget the id:
     *   forgetting means "announce it again if it comes back", and for a status
     *   that leaves the item pending, the read below *is* it
     *   coming back — immediately, which reads as a notification bug rather
     *   than as the decision the operator made.
     */
    private fun updateProposalStatus(
        approvalId: String,
        status: String,
        note: String?,
        retiresNotification: Boolean,
    ) {
        val method = "updateProposalStatus"
        if (!claim(method, approvalId)) return
        _proposalDecision.value = null
        val mine = session
        viewModelScope.launch {
            // Set once the change is on its way: from then on, no answer means that it is not known.
            var sent = false
            val outcome: ProposalDecision? = try {
                if (!stillWaiting(approvalId)) {
                    ProposalDecision.Declined("mobile.wa_update_changed")
                } else {
                    sent = true
                    // expected_status narrows the race the re-read above leaves open: a
                    // decision made elsewhere in between is a 409, not an overwrite.
                    when (api.updateTicketStatus(approvalId, status, note, BudgetApprovalSeam.PROPOSAL_STATUS)) {
                        TicketUpdateOutcome.OK -> null
                        TicketUpdateOutcome.NOT_ALLOWED -> ProposalDecision.Declined("mobile.wa_update_not_allowed")
                        TicketUpdateOutcome.CHANGED -> ProposalDecision.Declined("mobile.wa_update_changed")
                        TicketUpdateOutcome.FAILED -> ProposalDecision.Declined("mobile.wa_update_failed")
                        TicketUpdateOutcome.UNKNOWN -> ProposalDecision.NotKnown()
                    }
                }
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive() // else the call was stopped, not we
                if (sent) ProposalDecision.NotKnown() else ProposalDecision.Declined("mobile.wa_update_failed")
            } catch (e: Exception) {
                logWarn(method, "Failed: ${errorForLog(e)}")
                ProposalDecision.of(e, sent)
            }
            if (mine != session) return@launch
            val retires = outcome == null && retiresNotification
            if (retires) retire(approvalId)
            _proposalDecision.value = outcome
            _isResolving.value = false
            readAgain(askProposals(anew = true), decided = approvalId.takeIf { retires })
        }
    }

    /**
     * Re-read the proposal before writing to it. The list is up to one poll
     * old and `PATCH /v1/tickets/{id}` checks no from-status (see CSD-041 §3),
     * so this read is the only thing that stops a cancelled or already-promoted
     * proposal from being written back to `pending`. A failed read is a refusal,
     * not a pass: the write goes ahead only on a confirmed `blocked`.
     */
    private suspend fun stillWaiting(approvalId: String): Boolean {
        val now = api.readTicketStatus(approvalId)
        val waiting = now.equals(BudgetApprovalSeam.PROPOSAL_STATUS, ignoreCase = true)
        if (!waiting) logWarn("stillWaiting", "$approvalId is '$now', not ${BudgetApprovalSeam.PROPOSAL_STATUS}; refusing the write")
        return waiting
    }

    override fun onCleared() {
        logInfo("onCleared", "ViewModel cleared, cancelling polling jobs")
        super.onCleared()
        pollingJob?.cancel()
        watchJob?.cancel()
    }
}

/**
 * What the approvals page has read (CSD-041). A list that has not answered is not an empty one: "nobody needs you" and
 * "this device cannot say" are different sentences.
 */
data class ApprovalsReads(
    /** The deferral list answered, and what is held of it is that answer. */
    val listRead: Boolean = false,
    /** Why the last read of it gave none; null once it answers, and while it is asked anew. */
    val listFailure: ReadFailure? = null,
    /** The proposals answered, with a list or a no, or are not asked for: there is no AI assistant here. */
    val proposalsRead: Boolean = false,
    /** Why the last read of them gave none, so none is drawn; null once they are listed, and while they are asked anew. */
    val proposalsFailure: ReadFailure? = null,
)

/** What a decision on a proposal came to, when it did not land. One that landed says nothing: the list shows it. */
sealed interface ProposalDecision {
    /** A no: the bundle's sentence for it with its [args], else what the AI assistant [said] itself. */
    data class Declined(
        val textKey: String?,
        val args: Map<String, String> = emptyMap(),
        val said: String? = null,
    ) : ProposalDecision

    /** No answer. It may have landed, so it is not told as a no. */
    data class NotKnown(val textKey: String = "mobile.wa_decision_not_known") : ProposalDecision

    companion object {
        /** [sent]: the change itself was on its way. Before that, only a read has failed and nothing was changed. */
        fun of(e: Exception, sent: Boolean): ProposalDecision {
            val answer = e as? AnsweredError
            val refusal = answer?.refusal
            if (sent && noAnswerFor(refusal?.statusCode, refusal?.reasonId)) return NotKnown()
            if (refusal?.statusCode == 404) return Declined("mobile.wa_update_changed")
            val why = answer?.let { refusedBecause(it.refusal, it.heldKind, it.carriedSession) ?: brokeBecause(it.refusal) }
            // Only a no is told in the AI assistant's own words; one that broke has said nothing to a person.
            val said = refusal?.takeIf { it.statusCode < 500 }?.detail?.takeIf { it.isNotBlank() }
            return Declined(why ?: "mobile.wa_update_failed".takeIf { said == null }, said = said)
        }
    }
}

/** What a resolve did, of a plain deferral or of an identity change. */
sealed interface IdentityResolveOutcome {
    /** Approved; the agent's consciences review it before it applies. Receipts may be null on an older agent. */
    data class Approved(val requestAttestationId: String?, val responseAttestationId: String?) : IdentityResolveOutcome
    data object Rejected : IdentityResolveOutcome
    /** A deferral that is no identity change: approved, the AI assistant goes on with the guidance. */
    data object PlainApproved : IdentityResolveOutcome
    /** The same, rejected. "Modify" is recorded as a rejection too. */
    data object PlainRejected : IdentityResolveOutcome
    /** HTTP success, but the decision did not commit (another authority decided first). */
    data object NotResolved : IdentityResolveOutcome
    /** A typed refusal: shown by its reason id. */
    data class Refused(
        val refusal: NodeRefusal,
        val heldKind: String? = null,
        val carriedSession: Boolean = true,
    ) : IdentityResolveOutcome {
        /**
         * The bundle's sentence for it, or null where only the AI assistant's own words say why: a 403 without an id is
         * about this account's role or field, and one with an id the bundle has no words for can be the owner's own, so
         * neither is told as "not as this device's owner".
         */
        val textKey: String? get() {
            val key = refusedBecause(refusal, heldKind, carriedSession) ?: brokeBecause(refusal)
            return key.takeUnless { it == RefusedText.NOT_THE_OWNER && refusal.reasonId !in NOT_THE_OWNER_IDS }
        }

        private companion object {
            /** The ids of a 403 that do say it: the session is a delegate's, or not the owner's. */
            val NOT_THE_OWNER_IDS = setOf(RefusedText.NOT_THE_OWNER, "deferral.delegated", "deferral.resolver_has_no_key")
        }
    }
    /** No answer, or only that nobody waited for one: it may have been recorded. */
    data class Unknown(val textKey: String = "mobile.wa_decision_not_known") : IdentityResolveOutcome

    /** The decision is on record, so the deferral waits no longer. */
    val landed: Boolean get() = this is Approved || this == Rejected || this == PlainApproved || this == PlainRejected

    companion object {
        fun of(e: Exception): IdentityResolveOutcome {
            val answer = e as? AnsweredError
            val refusal = answer?.refusal ?: e as? NodeRefusal
            if (refusal == null || noAnswerFor(refusal.statusCode, refusal.reasonId)) return Unknown()
            if (refusal.reasonId == NOBODY_WAITED) return Unknown(NOBODY_WAITED)
            return Refused(refusal, answer?.heldKind ?: heldKindOf(refusal.statusCode, refusal.body.orEmpty()),
                answer?.carriedSession ?: true)
        }

        /**
         * The AI assistant waits 15 seconds for this device to sign the decision and then answers "not recorded". It does
         * not stop the signing, so the decision may still be recorded (CIRISAgent v3.1.1 `deferral_rows._call_raw`).
         */
        private const val NOBODY_WAITED = "deferral.timeout"
    }
}
