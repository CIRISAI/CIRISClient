package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.PortMapping
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.PollPace
import ai.ciris.mobile.shared.platform.getPlatform
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the last press left when it was not saved. */
sealed interface DirectConnectResult {
    data object None : DirectConnectResult

    /** The node answered no, so nothing changed. [reasonId] says why. */
    data class Refused(val reasonId: String?) : DirectConnectResult

    /** No answer came back: it is not known, and the setting was read again. */
    data object NotKnown : DirectConnectResult
}

data class DirectConnectState(
    /** The node's last answer. Null draws nothing: not read yet, no such route here, not this device's owner, or no answer. */
    val answer: PortMapping? = null,
    val saving: Boolean = false,
    /** A press was stored: the question is answered, whatever a later read says of it. */
    val saved: Boolean = false,
    val result: DirectConnectResult = DirectConnectResult.None,
)

/**
 * "Let other devices connect to this one directly" (CSD-150, CIRISClient#369), as the node says it: the switch on This
 * device, and the question the node says to put ([PortMapping.asks]), which is the last thing setup asks. Off until the
 * owner allows it, in either place.
 *
 * Never ahead of the node: the switch moves when the node's answer to the press does. Whoever asks sees one answer at a
 * time, and an answer to a read asked before a press is dropped.
 */
internal class DirectConnect(
    private val read: suspend () -> PortMapping,
    private val write: suspend (Boolean) -> PortMapping,
    private val iPhone: Boolean = getPlatform() == Platform.IOS,
) {
    private val _state = MutableStateFlow(DirectConnectState())
    val state: StateFlow<DirectConnectState> = _state.asStateFlow()

    /** Bumped by every press. */
    private var presses = 0L

    /**
     * Ask what the node holds. A refusal (an id-less 404 on a node without the route, a 403 for anyone but the owner) is
     * an answer: nothing is drawn. No answer keeps what is drawn, which before the first answer is nothing.
     * Returns whether the node answered.
     */
    suspend fun load(): Boolean {
        val at = presses
        val next = try {
            read()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.i(TAG, "not read: ${(e as? NodeRefusal)?.let { "${it.statusCode} ${it.reasonId}" } ?: e::class.simpleName}")
            val refused = e is NodeRefusal && e.statusCode in 400..499
            if (at == presses && refused) _state.update { it.copy(answer = null) }
            return refused
        }
        if (at == presses) _state.update { it.copy(answer = next.takeIf { p -> p.offeredOn(iPhone) }) }
        return true
    }

    /** One press: the owner's answer, on or off. */
    suspend fun set(on: Boolean) {
        if (_state.value.saving || _state.value.answer == null) return
        presses++
        _state.update { it.copy(saving = true, result = DirectConnectResult.None) }
        try {
            // Sent to its answer even if the page is left: what the owner pressed is not half asked.
            val saved = withContext(NonCancellable) { write(on) }
            _state.update { it.copy(answer = saved, saved = true) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val refusal = (e as? NodeRefusal)?.takeIf { it.reasonId != null }
            PlatformLogger.w(TAG, "not saved: ${refusal?.reasonId ?: e::class.simpleName}")
            _state.update { it.copy(result = refusal?.let { r -> DirectConnectResult.Refused(r.reasonId) } ?: DirectConnectResult.NotKnown) }
            if (refusal == null) load()
        } finally {
            _state.update { it.copy(saving = false) }
        }
    }

    /** The question is to be put: the node says so, and it has not been answered here since. */
    val asks: Boolean get() = _state.value.let { it.answer?.asks == true && (!it.saved || it.saving) }

    /** Whether the page asks again by itself: only while the router has not answered a setting that is in force. */
    fun asking(): Boolean = _state.value.answer?.let { !it.waitsForNextStart && it.status in PortMapping.ASKING } == true

    companion object {
        private const val TAG = "DirectConnect"

        /** How long after an answer the page asks again while the router is being asked. */
        const val ASK_AGAIN_MS = 15_000L

        /**
         * The sentence for what the router did, or null for no sentence: off, taken away, no mesh running, or a word this
         * app does not know. Null too while a change waits for the next start, because the router's word is then about
         * the setting before it.
         */
        fun statusKey(p: PortMapping): String? = if (p.waitsForNextStart) null else when (p.status) {
            "mapped" -> "mobile.direct_connect_opened"
            "pending", "renewing" -> "mobile.direct_connect_asking"
            "no_gateway" -> "mobile.direct_connect_no_answer"
            "failed" -> "mobile.direct_connect_router_refused"
            "cgnat" -> "mobile.direct_connect_shared_address"
            "remove_failed" -> "mobile.direct_connect_still_open"
            else -> null
        }

        /**
         * The sentence for a refused press: this setting's own (`config.*`). The owner gate's are for any page, two of them
         * about contacts and chat, so each is read as the setting's id of the same name; an id with no sentence is
         * "couldn't save that setting".
         */
        fun refusalKey(reasonId: String?): String = when (val name = reasonId?.removePrefix("auth.owner_gate.")?.removePrefix("config.")) {
            "not_owner", "node_unowned", "missing_bearer", "invalid_session", "store_unavailable", "delegation_denied", "bad_request" -> "config.$name"
            else -> "config.write_failed"
        }
    }
}

/**
 * The switch, under This device's rows (CSD-149 §2.2). Draws nothing until the node has answered that it serves this
 * setting to this person. What it opens and who can then reach the device stands above the switch, always.
 */
@Composable
internal fun DirectConnectSection(key: Any?, read: suspend () -> PortMapping, write: suspend (Boolean) -> PortMapping) {
    val held = remember(key) { DirectConnect(read, write) }
    val state by held.state.collectAsState()
    val asking = held.asking()
    LaunchedEffect(held) { held.load() }
    LaunchedEffect(held, asking) {
        val pace = PollPace()
        while (asking) {
            pace.pause(DirectConnect.ASK_AGAIN_MS)
            held.load()
        }
    }
    val answer = state.answer ?: return
    val scope = rememberCoroutineScope()
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val title = localizedString("mobile.direct_connect_title")
    val press = { scope.launch { held.set(!answer.on) }; Unit }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(localizedString("mobile.direct_connect_body"), style = type.body, color = t.dim, modifier = Modifier.testable("txt_direct_connect_what"))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = type.body, color = t.ink, modifier = Modifier.weight(1f))
            Switch(
                checked = answer.on,
                enabled = !state.saving,
                onCheckedChange = { press() },
                modifier = Modifier
                    .testableClickable(if (answer.on) "btn_direct_connect_turn_off" else "btn_direct_connect_turn_on", title, enabled = !state.saving) { press() }
                    .semantics { contentDescription = title },
            )
        }
        PressOutcome(state)
        if (answer.waitsForNextStart) {
            Text(localizedString("mobile.direct_connect_next_start"), style = type.body, color = t.ink, modifier = Modifier.testable("txt_direct_connect_next_start"))
        }
        DirectConnect.statusKey(answer)?.let { key ->
            Text(localizedString(key), style = type.body, color = t.ink, modifier = Modifier.testable("txt_direct_connect_router", answer.status))
        }
    }
}

/** What a press is doing, or left when it was not saved. */
@Composable
private fun PressOutcome(state: DirectConnectState) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    if (state.saving) Text(localizedString("mobile.settings_saving"), style = type.label, color = t.dim, modifier = Modifier.testable("txt_direct_connect_saving"))
    when (val r = state.result) {
        DirectConnectResult.None -> {}
        is DirectConnectResult.Refused -> Text(localizedString(DirectConnect.refusalKey(r.reasonId)), style = type.body, color = t.ink, modifier = Modifier.testable("txt_direct_connect_not_saved", r.reasonId))
        DirectConnectResult.NotKnown -> Text(localizedString("mobile.data_capture_write_no_answer"), style = type.body, color = t.ink, modifier = Modifier.testable("txt_direct_connect_not_known"))
    }
}

/**
 * The question's words and its two answers, drawn alike: neither is recommended, neither is chosen beforehand, and
 * nothing is stored until one is pressed. "Not now" is stored too, so the node does not say to ask again.
 */
@Composable
internal fun DirectConnectAnswers(held: DirectConnect, onPressed: (allow: Boolean) -> Unit = {}) {
    val state by held.state.collectAsState()
    val scope = rememberCoroutineScope()
    val press = { on: Boolean -> scope.launch { held.set(on) }; onPressed(on) }
    Text(localizedString("mobile.direct_connect_body"), style = CirisTheme.type.body, color = CirisTheme.tokens.dim, modifier = Modifier.testable("txt_direct_connect_what"))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CirisTextButton(localizedString("mobile.confirm_cancel"), tag = "btn_direct_connect_not_now", onClick = { press(false) }, enabled = !state.saving)
        CirisTextButton(localizedString("mobile.direct_connect_allow"), tag = "btn_direct_connect_allow", onClick = { press(true) }, enabled = !state.saving)
    }
    PressOutcome(state)
}
