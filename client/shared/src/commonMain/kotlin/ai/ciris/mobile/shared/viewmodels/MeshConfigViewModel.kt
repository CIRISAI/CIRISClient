package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.surfaces.MeshConfigDurableRequest
import ai.ciris.mobile.shared.models.surfaces.MeshConfigHistory
import ai.ciris.mobile.shared.models.surfaces.MeshConfigRead
import ai.ciris.mobile.shared.models.surfaces.MeshConfigReliefRequest
import ai.ciris.mobile.shared.models.surfaces.MeshConfigWriteResult
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Drives the **Mesh configuration** section of the Config surface
 * (CIRISServer#346 / #365, `src/mesh_config_surface.rs`).
 *
 * # It decides nothing
 *
 * No threshold, no durability rule, no TTL clamp and no consumption verdict is
 * computed here. Every one of those is the server's (and, under it, persist's),
 * re-read on each call and rendered verbatim — including the `consumption`
 * label, which is the whole point of #365 and the one field that makes
 * `effective: 10` a true statement instead of a confident lie.
 *
 * # A failed read is NOT an empty plane
 *
 * [read] going `null` and [read] carrying `standing = "unreadable"` with
 * `settings = null` are two different states, and neither is "nothing is set".
 * The surface answers 503 with a full body on the unreadable arm, so the normal
 * path is the second one; [readFailure] only carries a read that brought no
 * answer.
 */
class MeshConfigViewModel(
    private val apiClient: CIRISApiClient,
) : ViewModel() {

    companion object {
        private const val TAG = "MeshConfigVM"
    }

    private val _read = MutableStateFlow<MeshConfigRead?>(null)
    val read: StateFlow<MeshConfigRead?> = _read.asStateFlow()

    private val _history = MutableStateFlow<MeshConfigHistory?>(null)
    val history: StateFlow<MeshConfigHistory?> = _history.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** Why the plane's last read brought no answer. A refused or unreadable plane is an ANSWER. */
    private val _readFailure = MutableStateFlow<ReadFailure?>(null)
    val readFailure: StateFlow<ReadFailure?> = _readFailure.asStateFlow()

    /** The history or a write brought no answer: the bundle's sentence that says so. */
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    /** The last write / dry-run answer, admitted or refused. */
    private val _writeResult = MutableStateFlow<MeshConfigWriteResult?>(null)
    val writeResult: StateFlow<MeshConfigWriteResult?> = _writeResult.asStateFlow()

    /** This device's server has no such plane (0.6 and later): a fact about the device, not a failed read. */
    private val _notServed = MutableStateFlow(false)
    val notServed: StateFlow<Boolean> = _notServed.asStateFlow()

    private var reading: Job? = null

    /** Read the effective values, the registry, the TTLs and the consumption labels. The last asked is the one that answers. */
    fun refresh() {
        reading?.cancel()
        _loading.value = true
        _readFailure.value = null
        _notServed.value = false
        reading = viewModelScope.launch {
            try {
                _read.value = apiClient.getMeshConfig()
                _error.value = null
            } catch (e: ai.ciris.mobile.shared.api.RouteNotOnThisHost) {
                _read.value = null
                _history.value = null
                _error.value = null
                _notServed.value = true
            } catch (e: Exception) {
                ensureActive()
                PlatformLogger.e(TAG, "[refresh] ${errorForLog(e)}")
                _readFailure.value = ReadFailure.of(e).withoutDetail()
            }
            _loading.value = false
        }
    }

    /** Load the row history — every mesh-config row this node holds, newest first. */
    fun loadHistory(limit: Int = 200) {
        viewModelScope.launch {
            try {
                _history.value = apiClient.getMeshConfigHistory(limit = limit)
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "[loadHistory] ${errorForLog(e)}")
                _error.value = unansweredKey(e, "mobile.state_read_failed")
            }
        }
    }

    /** What is said when the surface did not answer in its own shape, which is how it says no. */
    private fun unansweredKey(e: Exception, otherwise: String): String =
        if (e is ai.ciris.mobile.shared.api.RouteNotOnThisHost) "mobile.chat_moderation_not_on_this_node" else otherwise

    fun clearWriteResult() {
        _writeResult.value = null
    }

    /**
     * The durable path. [dryRun] signs and submits nothing and returns the
     * canonical bytes a co-signer must sign.
     */
    fun submitDurable(
        key: String,
        value: Long,
        rootRef: String,
        delegationId: String,
        grounds: String,
        ratifiesRowId: String? = null,
        dryRun: Boolean = false,
    ) {
        _busy.value = true
        viewModelScope.launch {
            try {
                _writeResult.value = apiClient.postMeshConfigDurable(
                    MeshConfigDurableRequest(
                        key = key,
                        value = value,
                        rootRef = rootRef,
                        delegationId = delegationId,
                        grounds = grounds,
                        ratifiesRowId = ratifiesRowId?.takeIf { it.isNotBlank() },
                        dryRun = dryRun,
                    ),
                )
                if (!dryRun) refresh()
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "[submitDurable] ${errorForLog(e)}")
                _error.value = unansweredKey(e, "mobile.data_act_no_answer")
            } finally {
                _busy.value = false
            }
        }
    }

    /**
     * The emergency relief path. [ttlHours] is mandatory — relief that does not
     * expire is not relief — and the admissible bound is the substrate's, which
     * refuses `ttl_too_long` at its own door. Nothing is clamped here.
     */
    fun submitRelief(
        key: String,
        value: Long,
        rootRef: String,
        delegationId: String,
        grounds: String,
        ttlHours: Long,
    ) {
        _busy.value = true
        viewModelScope.launch {
            try {
                _writeResult.value = apiClient.postMeshConfigRelief(
                    MeshConfigReliefRequest(
                        key = key,
                        value = value,
                        rootRef = rootRef,
                        delegationId = delegationId,
                        grounds = grounds,
                        ttlHours = ttlHours,
                    ),
                )
                refresh()
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "[submitRelief] ${errorForLog(e)}")
                _error.value = unansweredKey(e, "mobile.data_act_no_answer")
            } finally {
                _busy.value = false
            }
        }
    }
}
