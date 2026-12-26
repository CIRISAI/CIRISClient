package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AddDeviceSetupApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.AddDeviceProgress
import ai.ciris.mobile.shared.models.federation.ClaimedSessionGrant
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "SetupAddDevice"

/**
 * **This device joining a CIRIS ID the person already has** (CSD-093; CIRISServer 0.6 `src/add_device.rs`).
 *
 * Entered from step 1's "Already use CIRIS on another device?". The request to the other device is the one
 * act allowed before Apply, because the other device must answer it while this one waits: the step says
 * so in one sentence. Every call is to THIS device's own node over loopback, with no session.
 *
 * The state lives in the wizard's state ([SetupUiState.addDevice]); [read] and [write] reach it, [changes]
 * observes it.
 */
class AddDeviceFlow(
    private val scope: CoroutineScope,
    private val api: () -> AddDeviceSetupApi?,
    private val read: () -> AddDeviceSetupState,
    private val write: ((AddDeviceSetupState) -> AddDeviceSetupState) -> Unit,
    private val changes: Flow<AddDeviceSetupState>,
    /** The label sent with the request: the device name. */
    private val label: () -> String?,
    private val deviceClass: () -> String,
    /** A request from before this wizard was found: the wizard resumes the add-device path. */
    private val onResume: () -> Unit,
    private val pollMs: Long = 2_500,
    private val retryMs: Long = 10_000,
    private val retryWindowMs: Long = 5 * 60_000,
    private val retryAfterCapMs: Long = 30_000,
) {
    val state: AddDeviceSetupState get() = read()

    private var pollJob: Job? = null
    private var retryJob: Job? = null
    private var cancelJob: Job? = null

    /** The one-time pickup of this device's owner session: in memory only, never saved, logged or put in state. */
    private var pickup: String? = null

    /** How many answers this node gave about the request: [awaitSettled] tells a wait from silence by it. */
    private val answers = MutableStateFlow(0)

    fun stop() {
        pollJob?.cancel()
        retryJob?.cancel()
        cancelJob?.cancel()
        pickup = null
    }

    /** The other device's CIRIS ID as typed, pasted or scanned (a scan fills the field, it never sends). */
    fun setContact(value: String) = write { it.copy(contact = value) }

    /**
     * Ask this node where an add-device request stands, once, when the wizard opens (the restart-resume):
     * a live or seated request resumes the add-device path; one that is over is only kept, for whoever chooses that
     * path; `idle` leaves step 1 as it is; no answer concludes nothing. The wizard opens again whenever its window is
     * made anew, so an old end must not turn a person who chose a new CIRIS ID back to joining.
     */
    fun probe() {
        val api = api() ?: return
        scope.launch {
            try {
                val p = api.status()
                write { it.copy(availability = AddDeviceAvailability.AVAILABLE) }
                val phase = serverPhase(p, previous = AddDevicePhase.IDLE)
                if (phase != AddDevicePhase.IDLE) {
                    PlatformLogger.i(TAG, "[addDevice] a request from before this wizard: state=${p.state}")
                    if (phase.inFlight) onResume()
                    applyProgress(p, phase)
                    if (phase == AddDevicePhase.REQUESTED) startPolling()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                PlatformLogger.w(TAG, "[addDevice] status probe answered ${e.statusCode} reason_id=${e.reasonId ?: "<none>"}")
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[addDevice] status probe failed: ${errorForLog(e)}")
            }
        }
    }

    /**
     * `POST /v1/setup/add-device {code, label, device_class}`. On 202 the match code is shown and polling
     * starts; a refusal lands by id. `add_device.unreachable` and `owner_route_pending` are re-sent (every
     * [retryMs], or after the node's Retry-After, bounded) for [retryWindowMs], then the refusal shows with
     * a manual Try again. No answer is "not known": the request is never re-sent, the node is read instead.
     * Also "Send a new request" after a denial, an expiry or a failure.
     */
    fun send() {
        val api = api() ?: return
        val s = read()
        val contact = s.contact.trim()
        if (contact.isEmpty() || s.phase == AddDevicePhase.SENDING) return
        pollJob?.cancel()
        retryJob?.cancel()
        val label = label()?.trim()?.ifBlank { null }
        write {
            it.copy(
                phase = AddDevicePhase.SENDING, matchCode = null, ownerKeyId = null, detail = null,
                refusalReasonId = null, refusalStatus = null, cancelOutcome = null, cancelError = null, cancelErrorId = null,
                cancelUnsure = false, cancelStillLive = false,
            )
        }
        retryJob = scope.launch {
            pickup = null
            var announced = false
            var waited = 0L
            while (isActive) {
                var nextDelayMs = retryMs
                val retryNow = try {
                    val p = api.startSix(contact, label, deviceClass())
                    pickup = p.sessionPickup
                    write { it.copy(availability = AddDeviceAvailability.AVAILABLE) }
                    applyProgress(p, serverPhase(p, previous = AddDevicePhase.SENDING))
                    PlatformLogger.i(TAG, "[ORDER] add_device_requested state=${p.state}")
                    if (read().phase == AddDevicePhase.REQUESTED) startPolling()
                    false
                } catch (e: CancellationException) {
                    throw e
                } catch (e: NodeRefusal) {
                    answers.update { it + 1 }
                    val unreachable = e.reasonId == SetupViewModel.ADD_DEVICE_UNREACHABLE || e.reasonId == SetupViewModel.ADD_DEVICE_OWNER_ROUTE_PENDING
                    if (e.reasonId == SetupViewModel.ADD_DEVICE_JOIN_IN_FLIGHT) {
                        PlatformLogger.i(TAG, "[addDevice] a join is already live: reading where it stands")
                        becomeUnsure()
                        false
                    } else if (unreachable && waited < retryWindowMs) {
                        if (!announced) PlatformLogger.i(TAG, "[addDevice] ${e.reasonId}: re-sending for up to ${retryWindowMs}ms")
                        announced = true
                        e.retryAfterSeconds?.let { nextDelayMs = (it * 1_000L).coerceIn(0L, retryAfterCapMs) }
                        write {
                            it.copy(
                                phase = AddDevicePhase.RETRYING,
                                refusalReasonId = e.reasonId, refusalStatus = e.statusCode, detail = e.detail,
                                availability = AddDeviceAvailability.AVAILABLE,
                            )
                        }
                        true
                    } else {
                        PlatformLogger.w(TAG, "[addDevice] request refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
                        write { it.copy(phase = AddDevicePhase.REFUSED, refusalReasonId = e.reasonId, refusalStatus = e.statusCode, detail = e.detail) }
                        false
                    }
                } catch (e: Exception) {
                    PlatformLogger.w(TAG, "[addDevice] request got no answer (${e::class.simpleName}): reading where it stands")
                    becomeUnsure()
                    false
                }
                if (!retryNow) break
                delay(nextDelayMs)
                waited += nextDelayMs
                if (read().phase != AddDevicePhase.RETRYING) break
            }
        }
    }

    /** "Cancel this request". While re-sending to an unreachable device nothing reached it, so stopping is the cancel. */
    fun askCancel() {
        if (!read().cancellable) return
        if (read().phase == AddDevicePhase.RETRYING) {
            retryJob?.cancel()
            PlatformLogger.i(TAG, "[addDevice] stopped re-sending to an unreachable device")
            write { it.cleared(AddDeviceCancelOutcome.STOPPED_RETRYING) }
            return
        }
        // One step (CSD-093): the cancel writes no row and tells the other device nothing.
        write { it.copy(confirmingCancel = true, cancelError = null, cancelErrorId = null) }
        confirmCancel()
    }

    fun dismissCancel() = write { it.copy(confirmingCancel = false) }

    /**
     * `DELETE /v1/setup/add-device` answers 200 with the request's Progress, always (CIRISServer v0.7.5
     * `cancel_join`): `cancelled` (or none at all) is withdrawn; a request that had already ended comes back
     * unchanged (`seated`, `denied`, `expired`, `failed`), which is "nothing left to cancel" and is shown as
     * that end. There is no 409 for it. A refusal (`add_device.no_transport`) keeps the request live with its
     * reason; no answer reads where the join stands.
     */
    fun confirmCancel() {
        val s = read()
        if (!s.confirmingCancel || !s.cancellable || s.cancelling) {
            dismissCancel()
            return
        }
        if (s.phase == AddDevicePhase.RETRYING) {
            retryJob?.cancel()
            write { it.cleared(AddDeviceCancelOutcome.STOPPED_RETRYING) }
            return
        }
        val api = api() ?: return
        write { it.copy(confirmingCancel = false, cancelling = true, cancelError = null, cancelErrorId = null, cancelOutcome = null, cancelUnsure = false, cancelStillLive = false) }
        cancelJob = scope.launch {
            try {
                val p = api.cancel()
                pollJob?.cancel()
                when (val after = cancelAnswer(p)) {
                    null -> {
                        PlatformLogger.i(TAG, "[addDevice] request cancelled on this device (was ${s.phase}); the other device is not told")
                        write { it.cleared(AddDeviceCancelOutcome.WITHDRAWN) }
                    }
                    else -> {
                        // 200 with a request that had already ended: there was nothing left to cancel.
                        PlatformLogger.i(TAG, "[addDevice] nothing left to cancel: the request had already ended state=${p.state}")
                        applyProgress(p, after)
                        write {
                            it.copy(
                                cancelling = false,
                                cancelOutcome = if (after == AddDevicePhase.APPLIED) AddDeviceCancelOutcome.ALREADY_APPLIED else null,
                            )
                        }
                    }
                }
            } catch (e: NodeRefusal) {
                PlatformLogger.w(TAG, "[addDevice] cancel refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
                write { it.copy(cancelling = false, cancelErrorId = e.reasonId, cancelError = e.detail.orEmpty()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[addDevice] cancel got no answer (${e::class.simpleName}): reading where it stands")
                pollJob?.cancel()
                write { it.copy(cancelling = false, cancelError = null, cancelUnsure = true) }
                rereadAfterCancelNoAnswer(api, s.phase)
            }
        }
    }

    /**
     * After a cancel with no answer only the node knows whether the request is gone, so it is asked until it answers:
     * until then Cancel is off, the way back is locked and Apply waits for this request, so to give up would leave no way on.
     * A refusal with its reason is an answer too.
     */
    private suspend fun rereadAfterCancelNoAnswer(api: AddDeviceSetupApi, wasPhase: AddDevicePhase) {
        while (true) {
            val p = try {
                api.status()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val refusal = (e as? NodeRefusal)?.takeIf { it.reasonId != null }
                if (refusal == null) {
                    PlatformLogger.w(TAG, "[addDevice] re-read after a cancel failed (asking again): ${errorForLog(e)}")
                    delay(pollMs)
                    continue
                }
                PlatformLogger.w(TAG, "[addDevice] re-read after a cancel refused reason_id=${refusal.reasonId} status=${refusal.statusCode}")
                if (refusal.reasonId == SetupViewModel.ADD_DEVICE_NO_TRANSPORT) {
                    // A request lives in the memory of a node that runs the mesh. This one runs without: it holds none.
                    write { it.cleared(AddDeviceCancelOutcome.WITHDRAWN) }
                } else {
                    // It doesn't say. Its reason stands, and Cancel can be pressed again.
                    write { it.copy(cancelUnsure = false, cancelErrorId = refusal.reasonId, cancelError = refusal.detail.orEmpty()) }
                    startPolling()
                }
                return
            }
            when (val phase = serverPhase(p, previous = wasPhase)) {
                AddDevicePhase.IDLE, AddDevicePhase.INTERRUPTED -> {
                    pollJob?.cancel()
                    write { it.cleared(AddDeviceCancelOutcome.WITHDRAWN) }
                }
                AddDevicePhase.APPLIED -> {
                    pollJob?.cancel()
                    applyProgress(p, phase)
                    write { it.copy(cancelUnsure = false, cancelOutcome = AddDeviceCancelOutcome.ALREADY_APPLIED) }
                }
                AddDevicePhase.REQUESTED, AddDevicePhase.APPROVED -> {
                    applyProgress(p, phase)
                    write { it.copy(cancelUnsure = false, cancelError = null, cancelErrorId = null, cancelStillLive = true) }
                    if (phase == AddDevicePhase.REQUESTED) startPolling()
                }
                else -> {
                    pollJob?.cancel()
                    applyProgress(p, phase)
                    write { it.copy(cancelUnsure = false) }
                }
            }
            return
        }
    }

    /**
     * Suspend until the request is seated or over. Returns the phase it ended in, or null when the node said nothing
     * about it for [silentMs]. While it answers that the request waits there is no limit: the request has its own.
     */
    suspend fun awaitSettled(silentMs: Long): AddDevicePhase? {
        while (true) {
            val heard = answers.value
            val phase = withTimeoutOrNull(silentMs) {
                combine(changes, answers) { s, n -> s.phase to n }.first { (phase, n) -> phase !in LIVE || n != heard }.first
            } ?: return null
            if (phase !in LIVE) return phase
        }
    }

    sealed interface Collect {
        data class Collected(val grant: ClaimedSessionGrant) : Collect
        data class Refused(val reasonId: String?, val status: Int) : Collect
        data object Failed : Collect
        /** `unavailable`, another owner, or a pickup this run no longer holds: seated and not signed in. */
        data object NotAvailable : Collect
    }

    /** Collect the owner session the seat earned, once, with the pickup the request answered with. */
    suspend fun collectSession(): Collect {
        val api = api() ?: return Collect.NotAvailable
        val s = read()
        val p = pickup
        if (s.session != "waiting" || p == null) {
            PlatformLogger.i(TAG, "[ORDER] add_device_session not collected (session=${s.session ?: "<none>"} nodeOwner=${s.nodeOwner ?: "<none>"})")
            return Collect.NotAvailable
        }
        return try {
            val grant = api.collectAddDeviceSession(p)
            pickup = null
            PlatformLogger.i(TAG, "[ORDER] add_device_session collected (role=${grant.role})")
            Collect.Collected(grant)
        } catch (e: CancellationException) {
            throw e
        } catch (e: NodeRefusal) {
            PlatformLogger.w(TAG, "[ORDER] add_device_session refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
            Collect.Refused(e.reasonId, e.statusCode)
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[ORDER] add_device_session failed: ${e::class.simpleName}")
            Collect.Failed
        }
    }

    private fun becomeUnsure() {
        write { it.copy(phase = AddDevicePhase.UNSURE, refusalReasonId = null, refusalStatus = null, detail = null) }
        startPolling()
    }

    /** Poll `GET /v1/setup/add-device` until the request leaves `requested`. One call at a time; a failed call is retried next tick. */
    private fun startPolling() {
        if (pollJob?.isActive == true) return
        val api = api() ?: return
        pollJob = scope.launch {
            while (isActive && read().phase.let { it == AddDevicePhase.REQUESTED || it == AddDevicePhase.UNSURE }) {
                delay(pollMs)
                val p = try {
                    api.status()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    PlatformLogger.w(TAG, "[addDevice] status poll failed (retrying): ${errorForLog(e)}")
                    continue
                }
                val phase = serverPhase(p, previous = read().phase)
                applyProgress(p, phase)
                if (phase != AddDevicePhase.REQUESTED) {
                    PlatformLogger.i(TAG, "[ORDER] add_device_answered state=${p.state} owner=${if (p.person != null) "named" else "<none>"}")
                }
            }
        }
    }

    private fun applyProgress(p: AddDeviceProgress, phase: AddDevicePhase) {
        write {
            it.copy(
                phase = phase,
                serverState = p.state,
                matchCode = p.digits ?: it.matchCode,
                matchWords = p.words ?: it.matchWords,
                ownerKeyId = p.person ?: it.ownerKeyId,
                // `error` is the node's sentence, and `detail` beside it a diagnostic nobody should have to read.
                detail = p.error ?: p.detail,
                refusalReasonId = p.reasonId,
                refusalStatus = null,
                nodeOwner = p.nodeOwner ?: it.nodeOwner,
                nodeOwnerReasonId = p.nodeOwnerReasonId ?: it.nodeOwnerReasonId,
                session = p.session ?: it.session,
            )
        }
        answers.update { it + 1 }
    }

    companion object {
        /** The phases in which the request is still alive and unanswered. */
        private val LIVE = setOf(
            AddDevicePhase.SENDING, AddDevicePhase.RETRYING, AddDevicePhase.UNSURE,
            AddDevicePhase.REQUESTED, AddDevicePhase.APPROVED,
        )

        /**
         * The server's state as a phase. `idle` for a request this wizard had sent is INTERRUPTED (the node
         * restarted before the other device answered); an unknown string is a failure, never a silent `requested`.
         */
        fun serverPhase(p: AddDeviceProgress, previous: AddDevicePhase): AddDevicePhase = when (p.state) {
            "dialling", "waiting_for_owner", "seating" -> AddDevicePhase.REQUESTED
            "seated" -> AddDevicePhase.APPLIED
            "cancelled" -> AddDevicePhase.IDLE
            "denied" -> AddDevicePhase.DENIED
            "expired" -> AddDevicePhase.EXPIRED
            "failed" -> AddDevicePhase.FAILED
            "idle" -> if (previous == AddDevicePhase.REQUESTED || previous == AddDevicePhase.SENDING || previous == AddDevicePhase.UNSURE) {
                AddDevicePhase.INTERRUPTED
            } else {
                AddDevicePhase.IDLE
            }
            else -> AddDevicePhase.FAILED
        }

        /**
         * What a 200 to the cancel says: null when the request was withdrawn (`cancelled`, or the empty
         * Progress of a node holding no request), else the phase of the end it had already reached.
         */
        fun cancelAnswer(p: AddDeviceProgress): AddDevicePhase? = when (p.state) {
            "cancelled", "", "idle" -> null
            "dialling", "waiting_for_owner", "seating" -> null
            else -> serverPhase(p, previous = AddDevicePhase.IDLE)
        }

        private fun AddDeviceSetupState.cleared(outcome: AddDeviceCancelOutcome) = copy(
            phase = AddDevicePhase.IDLE, matchCode = null, ownerKeyId = null, detail = null,
            refusalReasonId = null, refusalStatus = null, confirmingCancel = false,
            cancelling = false, cancelOutcome = outcome, cancelError = null, cancelErrorId = null, cancelUnsure = false, cancelStillLive = false,
        )
    }
}
