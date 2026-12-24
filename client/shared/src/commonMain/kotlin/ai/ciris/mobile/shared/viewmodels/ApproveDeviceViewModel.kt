package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AddDeviceOwnerApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.AddDeviceRow
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock

private const val TAG = "ApproveDeviceVM"

/** A refusal the node named, kept for rendering by id. */
data class DeviceRequestRefusal(val reasonId: String?, val detail: String?, val status: Int)

/** The act the confirm sheet is about to perform: confirming the code on [row]. (Deny takes one step.) */
data class DeviceRequestConfirm(val row: AddDeviceRow)

/**
 * What the last Copy or Share of the contact code did, for the line under it (CIRISClient#375). Local to
 * this screen: neither reaches the node. Let go with the code it was about.
 */
enum class CodeLine {
    /** The code is on this device's clipboard. */
    COPIED,
    /** The share sheet did not open; Copy is the way. A sheet that opened needs no line. */
    SHARE_FAILED,
}

/** What the last act did, for the line under the list. */
sealed interface DeviceRequestOutcome {
    /** The confirm was released. The device is added when its row reads `seated`; never "added" here. */
    data class Confirmed(val link: Long) : DeviceRequestOutcome
    data class Denied(val link: Long) : DeviceRequestOutcome
    /** "Stop accepting" took effect. */
    data object Closed : DeviceRequestOutcome
    /**
     * The act got NO answer (timeout, dropped connection, a 5xx or a status with no reason id). The node may
     * have done it before the answer was lost, so this is not a refusal and not "not done": the list is read
     * again and shows the row where it stands.
     */
    data class NoAnswer(val act: String) : DeviceRequestOutcome
}

/**
 * The approving device's "Add a device" card (CSD-094), from the owner's routes
 * (`/v1/self/add-device`, CIRISServer `e06b8e71` `src/add_device.rs`).
 *
 * A read of the list is exactly one of: not asked, being asked, [listFailed] (no readable answer, or a
 * status with no reason id: never a fact about the node), [listRefusal] (the node answered no, by id), or
 * answered ([loaded] with [requests], [open]). A failed or refused read leaves no rows and no window line
 * (CSD/5 L3); a refused or unanswered DECISION keeps the list.
 *
 * [windowSecsLeft] is the window for NEW codes and nothing else: when it closes, rows already listed stay
 * decidable. [contactCode] is held from the open answer only (the list never carries it), in memory, never
 * logged; it is let go once the node answers that the window is closed.
 */
data class ApproveDeviceUiState(
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val listFailed: Boolean = false,
    val listRefusal: DeviceRequestRefusal? = null,
    val requests: List<AddDeviceRow> = emptyList(),
    val open: Boolean = false,
    val windowSecsLeft: Long? = null,
    val fetchedAtMs: Long = 0,
    val contactCode: String? = null,
    val qrPayload: String? = null,
    /** What the last Copy or Share of [contactCode] did; null once that code is let go or re-issued. */
    val codeLine: CodeLine? = null,
    val opening: Boolean = false,
    val closing: Boolean = false,
    val confirming: DeviceRequestConfirm? = null,
    /** The link a confirm or deny is in flight for. */
    val working: Long? = null,
    val outcome: DeviceRequestOutcome? = null,
    /** A decision's refusal (open, close, confirm, deny), drawn until the next act. */
    val refusal: DeviceRequestRefusal? = null,
)

/** The window's seconds left at [nowMs], or null when it is closed. 0 is closed too. */
fun ApproveDeviceUiState.windowSecsLeftAt(nowMs: Long): Long? {
    if (!open) return null
    val left = windowSecsLeft ?: return null
    val aged = left - ((nowMs - fetchedAtMs).coerceAtLeast(0) / 1000)
    return aged.takeIf { it > 0 }
}

/** How long ago [row]'s code was shown, at [nowMs]: the node's number, aged locally. No countdown. */
fun ApproveDeviceUiState.shownSecsAgoAt(row: AddDeviceRow, nowMs: Long): Long =
    row.shownSecsAgo + ((nowMs - fetchedAtMs).coerceAtLeast(0) / 1000)

/** `m:ss` for a countdown. */
fun formatCountdown(secs: Long): String {
    val s = secs.coerceAtLeast(0)
    val m = s / 60
    val r = s % 60
    return "$m:${if (r < 10) "0" else ""}$r"
}

/** The words of a row, joined for the screen. Nothing assumes how many there are. */
fun AddDeviceRow.wordsText(): String = words.joinToString(" ")

class ApproveDeviceViewModel(
    private val api: AddDeviceOwnerApi,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : ViewModel() {

    private val _state = MutableStateFlow(ApproveDeviceUiState())
    val state: StateFlow<ApproveDeviceUiState> = _state.asStateFlow()

    /** One list call at a time: the screen polls, and a poll never overlaps the last. */
    private val listing = Mutex()

    /** Read the codes on screen and the window. Awaited; a second caller waits rather than overlapping. */
    suspend fun refreshNow() {
        listing.withLock {
            // The rows and the open sheet are kept across the 3 s read (gap poll-keeps-answer): only `loading` moves.
            _state.value = _state.value.copy(loading = true)
            try {
                val r = api.list()
                val s = _state.value
                _state.value = s.copy(
                    loaded = true,
                    loading = false,
                    listFailed = false,
                    listRefusal = null,
                    requests = r.requests,
                    open = r.open,
                    windowSecsLeft = r.windowSecsLeft,
                    fetchedAtMs = clock(),
                    // The code is let go once the node says the window is closed, and only then.
                    contactCode = if (r.open) s.contactCode else null,
                    qrPayload = if (r.open) s.qrPayload else null,
                    codeLine = if (r.open) s.codeLine else null,
                    // A sheet for a row that is no longer held has nothing to confirm.
                    confirming = s.confirming?.takeIf { c -> r.requests.any { it.link == c.row.link && it.state == "held" } },
                )
            } catch (e: NodeRefusal) {
                // A status with no reason id (a bare 404 or a 5xx) is a read that failed; with an id it is a refusal.
                failRead(if (e.reasonId == null) null else DeviceRequestRefusal(e.reasonId, e.detail, e.statusCode))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "list failed: ${e::class.simpleName}")
                failRead(null)
            }
        }
    }

    /** No rows, no window line, no sheet: the old answer is not drawn under an error (CSD/5 L3). */
    private fun failRead(refusal: DeviceRequestRefusal?) {
        _state.value = _state.value.copy(
            loaded = true,
            loading = false,
            listFailed = refusal == null,
            listRefusal = refusal,
            requests = emptyList(),
            open = false,
            windowSecsLeft = null,
            confirming = null,
        )
    }

    fun refresh() {
        viewModelScope.launch { refreshNow() }
    }

    /**
     * Open "Add a device" (the node's default length when [seconds] is null) and hold the contact code from
     * the answer. Pressed again while the window is open it is "Show the code again": the node re-issues the
     * code and restarts the window.
     */
    fun open(seconds: Long? = null) {
        if (_state.value.opening) return
        _state.value = _state.value.copy(opening = true, refusal = null, outcome = null)
        viewModelScope.launch {
            try {
                val r = api.open(seconds)
                PlatformLogger.i(TAG, "window open for ${r.windowSecs}s")
                // A re-issued code is a new code: what was said about the last one goes with it.
                _state.value = _state.value.copy(opening = false, contactCode = r.code.ifBlank { null }, qrPayload = r.qrPayload.ifBlank { null }, codeLine = null)
                refreshNow()
            } catch (e: NodeRefusal) {
                _state.value = _state.value.copy(opening = false, refusal = DeviceRequestRefusal(e.reasonId, e.detail, e.statusCode))
                if (e.reasonId == null) noAnswer("open")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(opening = false)
                noAnswer("open")
            }
        }
    }

    /** "Stop accepting": close the window now. Codes already held stay listed and decidable. */
    fun close() {
        if (_state.value.closing) return
        _state.value = _state.value.copy(closing = true, refusal = null, outcome = null)
        viewModelScope.launch {
            try {
                api.close()
                _state.value = _state.value.copy(closing = false, outcome = DeviceRequestOutcome.Closed)
                refreshNow()
            } catch (e: NodeRefusal) {
                if (e.reasonId == null) {
                    _state.value = _state.value.copy(closing = false)
                    noAnswer("close")
                } else {
                    _state.value = _state.value.copy(closing = false, refusal = DeviceRequestRefusal(e.reasonId, e.detail, e.statusCode))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(closing = false)
                noAnswer("close")
            }
        }
    }

    private suspend fun noAnswer(act: String) {
        _state.value = _state.value.copy(outcome = DeviceRequestOutcome.NoAnswer(act), refusal = null)
        refreshNow() // the read settles whether it happened
    }

    /** Raise the confirm for the code on [row]. Nothing is sent until [confirm]. Only a held row can be confirmed. */
    fun askApprove(row: AddDeviceRow) {
        if (row.state != "held") return
        _state.value = _state.value.copy(confirming = DeviceRequestConfirm(row), outcome = null, refusal = null)
    }

    fun dismissConfirm() {
        _state.value = _state.value.copy(confirming = null)
    }

    /**
     * Send the confirm the sheet asked for. The list is read again after every answer.
     *
     * The confirm signs this person as the new device's owner, so their own age on record is read first, as the claim by
     * code reads it (CC 3.2, CIRISClient#684): under 18, nothing is sent and the card says why.
     */
    fun confirm() {
        val c = _state.value.confirming ?: return
        if (_state.value.working != null) return
        val link = c.row.link
        _state.value = _state.value.copy(confirming = null, working = link, refusal = null, outcome = null)
        viewModelScope.launch {
            if (recordedAsMinor()) {
                // Not in the log: it is the person's own answer.
                _state.value = _state.value.copy(working = null, refusal = DeviceRequestRefusal(ADULT_REQUIRED, null, 0))
                return@launch
            }
            decide(link, "confirm") {
                api.confirm(link)
                DeviceRequestOutcome.Confirmed(link)
            }
        }
    }

    /** Only an age under 18 on record says no: none on record, or a read without an answer, says nothing against the person. */
    private suspend fun recordedAsMinor(): Boolean = try {
        api.ageOnRecord()?.let { claimAgeGate(it) } == ClaimAgeGate.ADULT_REQUIRED
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    /** Deny the code on [row]. One step, no sheet: it writes nothing about the device (CC 4.5.13). */
    fun deny(row: AddDeviceRow) {
        if (row.state != "held" || _state.value.working != null) return
        _state.value = _state.value.copy(working = row.link, refusal = null, outcome = null, confirming = null)
        decide(row.link, "deny") {
            api.deny(row.link)
            DeviceRequestOutcome.Denied(row.link)
        }
    }

    private fun decide(link: Long, act: String, call: suspend () -> DeviceRequestOutcome) {
        viewModelScope.launch {
            try {
                val outcome = call()
                PlatformLogger.i(TAG, "link $link $act answered")
                _state.value = _state.value.copy(working = null, outcome = outcome)
            } catch (e: NodeRefusal) {
                if (e.reasonId == null) {
                    // A bare 4xx/5xx names nothing: the node may have done it. Not a refusal.
                    PlatformLogger.w(TAG, "link $link $act no answer status=${e.statusCode}")
                    _state.value = _state.value.copy(working = null, outcome = DeviceRequestOutcome.NoAnswer(act))
                } else {
                    PlatformLogger.w(TAG, "link $link $act refused reason_id=${e.reasonId} status=${e.statusCode}")
                    _state.value = _state.value.copy(working = null, refusal = DeviceRequestRefusal(e.reasonId, e.detail, e.statusCode))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "link $link $act no answer: ${e::class.simpleName}")
                _state.value = _state.value.copy(working = null, outcome = DeviceRequestOutcome.NoAnswer(act))
            }
            refreshNow()
        }
    }

    /** Copy put the code on the clipboard (the screen does the copy; this says so). Nothing without a code. */
    fun codeCopied() {
        if (_state.value.contactCode == null) return
        _state.value = _state.value.copy(codeLine = CodeLine.COPIED)
    }

    /** The share sheet opened ([opened]) or did not. An open sheet speaks for itself, so it leaves no line. */
    fun codeShared(opened: Boolean) {
        if (_state.value.contactCode == null) return
        _state.value = _state.value.copy(codeLine = if (opened) null else CodeLine.SHARE_FAILED)
    }

    fun clearOutcome() {
        _state.value = _state.value.copy(outcome = null, refusal = null)
    }

    companion object {
        /** The app's own no to a confirm: the age on record is under 18. It names its sentence, as a node's id does. */
        const val ADULT_REQUIRED = "mobile.approve_device_adult_required"
    }
}
