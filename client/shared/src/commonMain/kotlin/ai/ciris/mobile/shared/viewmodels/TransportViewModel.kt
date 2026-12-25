package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.refusedBecause
import ai.ciris.mobile.shared.models.federation.FederationIdentity
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel for the Transport screen (node concern).
 *
 * Two halves:
 *  - **Read**: the node's current transports — reuses [CIRISApiClient.getFederationIdentity]
 *    (GET /v1/federation/identity), which carries the Reticulum federation/signer
 *    address, peer counts, and advertised transport capabilities. No new read
 *    endpoint is invented.
 *  - **Write**: a serial LoRa / RNode radio configuration form persisted as
 *    `net.radio.*` `config:*` values via the existing owner-gated
 *    [CIRISApiClient.updateConfig] (PUT /v1/config/{key}) path.
 *
 * Radio activation is desktop-only (a sandboxed mobile node cannot open a serial
 * port); Apply always persists config, and the screen explains where it takes
 * effect.
 */
class TransportViewModel(
    private val apiClient: CIRISApiClient,
    /**
     * Where the radio keys live: the NODE. `net.radio.*` is read by the node's
     * config reconciler (`config_reconcile.rs:217-224`) and means nothing to an
     * agent, so on a with-agent install writing them at `$baseUrl` stored them
     * where nothing reads them (CSD-031). Overridable for tests.
     */
    private val nodeUrl: () -> String = { CIRISApiClient.LOCAL_NODE_URL },
) : ViewModel() {

    companion object {
        private const val TAG = "TransportViewModel"

        // config:* keys written by the radio form (owner-gated /v1/config).
        const val KEY_ENABLED = "net.radio.enabled"
        const val KEY_SERIAL_PORT = "net.radio.serial_port"
        const val KEY_FREQUENCY_HZ = "net.radio.frequency_hz"
        const val KEY_BANDWIDTH_HZ = "net.radio.bandwidth_hz"
        const val KEY_SPREADING_FACTOR = "net.radio.spreading_factor"
        const val KEY_CODING_RATE = "net.radio.coding_rate"
        const val KEY_TX_POWER_DBM = "net.radio.tx_power_dbm"
    }

    private val _state = MutableStateFlow(TransportScreenState())
    val state: StateFlow<TransportScreenState> = _state.asStateFlow()

    private var dataLoadStarted = false
    private var identityJob: Job? = null
    private var radioJob: Job? = null

    /** How often the saved radio values were asked for: an Apply that was overtaken by such a read reads them again. */
    private var radioAsks = 0

    /**
     * The page opens. A visit has asked nothing yet, so nothing of the last one is drawn as its answer
     * (CIRISClient#701): what that one still had out is stopped and the page starts afresh, then both reads are asked.
     * An Apply that is still out goes on, and holds the button until it ends. Idempotent within a visit.
     */
    fun startPolling() {
        if (dataLoadStarted) return
        dataLoadStarted = true
        identityJob?.cancel()
        radioJob?.cancel()
        _state.update { TransportScreenState(isSaving = it.isSaving) }
        loadTransports()
        loadRadioConfig()
    }

    /** The page is left: the next time it opens is a visit of its own. */
    fun stopPolling() {
        dataLoadStarted = false
        identityJob?.cancel()
        radioJob?.cancel()
    }

    /** Both reads again, and the line about the last Apply goes. Never off (CSD-031, act `refresh`). */
    fun refresh() {
        _state.update { it.copy(apply = RadioApply.None) }
        loadTransports()
        loadRadioConfig()
    }

    /** Asks for this device's own identity: its address, its peers, what it can carry. The last answer goes at once. */
    fun loadTransports() {
        identityJob?.cancel()
        _state.update { it.copy(identity = PageRead.Loading) }
        identityJob = viewModelScope.launch {
            // Every device serves this route itself, so a 404 is a read that failed.
            val read = pageReadOf(TAG, "loadTransports") { apiClient.getFederationIdentity() }.servedEverywhere()
            read.answer?.let { PlatformLogger.i(TAG, "transports loaded: signer=${it.signerKeyId?.take(12)}…, peers=${it.peerCountTotal}") }
            _state.update { it.copy(identity = read) }
        }
    }

    /**
     * Reads the saved radio values. The form is this read's answer (CSD-031 section 2.1): it is drawn, and Apply with
     * it, only once this device said what is saved, so Apply never writes a value nobody read.
     */
    fun loadRadioConfig() {
        radioAsks++
        radioJob?.cancel()
        _state.update { it.copy(saved = PageRead.Loading) }
        radioJob = viewModelScope.launch {
            val read = pageReadOf(TAG, "loadRadioConfig") { apiClient.listConfigs(prefix = "net.radio.", host = nodeUrl()).configs }
                .servedEverywhere()
            _state.update { st ->
                when (read) {
                    is PageRead.Ok -> st.withSavedRadio(read.answer)
                    is PageRead.Failed -> st.copy(saved = read)
                    PageRead.Idle, PageRead.Loading -> st
                }
            }
        }
    }

    // ─── Radio form field updates ───────────────────────────────────────────────

    fun updateEnabled(value: Boolean) = _state.update { it.copy(radioEnabled = value) }
    fun updateSerialPort(value: String) = _state.update { it.copy(serialPort = value) }
    fun updateFrequencyHz(value: String) = _state.update { it.copy(frequencyHz = value.filter { c -> c.isDigit() }) }
    fun updateBandwidthHz(value: String) = _state.update { it.copy(bandwidthHz = value.filter { c -> c.isDigit() }) }
    fun updateSpreadingFactor(value: String) = _state.update { it.copy(spreadingFactor = value.filter { c -> c.isDigit() }) }
    fun updateCodingRate(value: String) = _state.update { it.copy(codingRate = value.filter { c -> c.isDigit() }) }
    fun updateTxPowerDbm(value: String) = _state.update { it.copy(txPowerDbm = value.filter { c -> c.isDigit() }) }

    /**
     * Persist the radio form as `net.radio.*` config via the owner-gated
     * /v1/config write path, at the node, each key with the JSON type the node
     * reads. Activation happens on a desktop node
     * with the serial radio backend; on other nodes the values simply persist.
     *
     * Sent once: the press takes the button with it, so a second one in the same moment finds it taken
     * (CIRISClient#629). The first no ends it, and what stood before it is written; so after a no, and after no
     * answer, the saved values are read again and the form shows what this device holds. So too after a save that left
     * an empty number out: the field shows the one this device kept.
     */
    fun applyRadioConfig() {
        val s = _state.getAndUpdate { if (it.mayApply && !it.isSaving) it.copy(isSaving = true, apply = RadioApply.None) else it }
        if (!s.mayApply || s.isSaving) return
        val asksBefore = radioAsks
        viewModelScope.launch {
            val ended = try {
                val reason = "Radio (LoRa/RNode) configured via Transport screen"
                // TYPED, at the NODE: the node reads `snap.bool()` / `snap.i64()`
                // and does not coerce "true" or "868000000" (CSD-031).
                for ((key, value) in radioConfigValues(s)) {
                    apiClient.updateConfig(key, value, reason, host = nodeUrl())
                }
                PlatformLogger.i(TAG, "radio config applied (enabled=${s.radioEnabled}, port=${if (s.serialPort.isBlank()) "none" else "given"})")
                RadioApply.Saved
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "applyRadioConfig failed: ${errorForLog(e)}")
                radioApplyEnded(e)
            }
            _state.update { it.copy(isSaving = false, apply = ended) }
            if (ended != RadioApply.Saved || s.hasEmptyNumber || radioAsks != asksBefore) loadRadioConfig()
        }
    }

    override fun onCleared() {
        stopPolling()
        super.onCleared()
    }
}

/** What the last Apply came to, until the next press or a refresh (CSD-031 section 2.1, `apply_note`). */
sealed interface RadioApply {
    data object None : RadioApply

    /** This device took every value. */
    data object Saved : RadioApply

    /** It said no to one of them, and [textKey] is the sentence that says why. The values sent before that one are saved. */
    data class Refused(val textKey: String) : RadioApply

    /** No answer, or one that says the device itself failed: it isn't known what was saved. */
    data object Unknown : RadioApply
}

/** What an Apply that did not go through came to. Pure. */
internal fun radioApplyEnded(e: Throwable): RadioApply {
    val answer = (e as? AnsweredError)?.refusal ?: e as? NodeRefusal
    if (answer == null || answer.statusCode !in 400..499) return RadioApply.Unknown
    // The owner's bound on a delegated session has no reason id: `{error: delegation_denied}` (CIRISServer src/auth/gate.rs).
    if (answer.detail == "delegation_denied") return RadioApply.Refused("config.delegation_denied")
    val because = refusedBecause(answer, (e as? AnsweredError)?.heldKind, (e as? AnsweredError)?.carriedSession ?: true)
    return RadioApply.Refused(because ?: "config.write_failed")
}

/**
 * The seven `net.radio.*` values as the node reads them: a boolean, a string
 * and five integers. A numeric field left blank is not written (an empty string
 * where the node wants an i64 was a silent fallback to its default).
 *
 * The switch goes LAST: the node takes the values one by one, so a no part-way must not leave the radio switched on with
 * values the owner did not choose (CSD-031 section 6, item 3).
 */
internal fun radioConfigValues(s: TransportScreenState): List<Pair<String, kotlinx.serialization.json.JsonElement>> {
    val out = mutableListOf<Pair<String, kotlinx.serialization.json.JsonElement>>()
    out += TransportViewModel.KEY_SERIAL_PORT to kotlinx.serialization.json.JsonPrimitive(s.serialPort.trim())
    listOf(
        TransportViewModel.KEY_FREQUENCY_HZ to s.frequencyHz,
        TransportViewModel.KEY_BANDWIDTH_HZ to s.bandwidthHz,
        TransportViewModel.KEY_SPREADING_FACTOR to s.spreadingFactor,
        TransportViewModel.KEY_CODING_RATE to s.codingRate,
        TransportViewModel.KEY_TX_POWER_DBM to s.txPowerDbm,
    ).forEach { (k, v) -> v.trim().toLongOrNull()?.let { out += k to kotlinx.serialization.json.JsonPrimitive(it) } }
    out += TransportViewModel.KEY_ENABLED to kotlinx.serialization.json.JsonPrimitive(s.radioEnabled)
    return out
}

/**
 * The form as this device has it saved. A value nobody saved is drawn as that: an empty field, and the switch off, which
 * is what the device runs. It has its own values for the others and serves them nowhere, so none is made up here
 * (CIRISServer `src/config_reconcile.rs`).
 */
internal fun TransportScreenState.withSavedRadio(configs: List<ConfigItemData>): TransportScreenState {
    val saved = configs.associateBy { it.key }
    fun text(k: String) = saved[k]?.takeIf { it.rawValue != kotlinx.serialization.json.JsonNull }?.displayValue.orEmpty()
    return copy(
        saved = PageRead.Ok(Unit),
        radioEnabled = text(TransportViewModel.KEY_ENABLED).equals("true", ignoreCase = true),
        serialPort = text(TransportViewModel.KEY_SERIAL_PORT),
        frequencyHz = text(TransportViewModel.KEY_FREQUENCY_HZ),
        bandwidthHz = text(TransportViewModel.KEY_BANDWIDTH_HZ),
        spreadingFactor = text(TransportViewModel.KEY_SPREADING_FACTOR),
        codingRate = text(TransportViewModel.KEY_CODING_RATE),
        txPowerDbm = text(TransportViewModel.KEY_TX_POWER_DBM),
    )
}

/**
 * UI state for the Transport screen: the read-only current-transport facts plus
 * the editable radio form fields. Numeric radio fields are held as strings so the
 * text inputs round-trip cleanly (validated/coerced on write).
 */
data class TransportScreenState(
    /** This device's own identity: its address, its peers, what it can carry. */
    val identity: PageRead<FederationIdentity> = PageRead.Idle,
    /** The read of the saved radio values. The fields below are its answer, edited by the person; none is drawn before it. */
    val saved: PageRead<Unit> = PageRead.Idle,
    // Radio (LoRa / RNode) form
    val radioEnabled: Boolean = false,
    val serialPort: String = "",
    val frequencyHz: String = "",
    val bandwidthHz: String = "",
    val spreadingFactor: String = "",
    val codingRate: String = "",
    val txPowerDbm: String = "",
    val isSaving: Boolean = false,
    val apply: RadioApply = RadioApply.None,
) {
    /** Whether there is a form to apply: this device said what is saved. */
    val mayApply: Boolean get() = saved is PageRead.Ok

    /** A number field stands empty: it is not written, and the device keeps the value it has. */
    val hasEmptyNumber: Boolean get() = listOf(frequencyHz, bandwidthHz, spreadingFactor, codingRate, txPowerDbm).any { it.isBlank() }
}
