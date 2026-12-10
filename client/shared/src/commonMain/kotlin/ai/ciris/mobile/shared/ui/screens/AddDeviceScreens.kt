package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.viewmodels.SetupViewModel
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.AddDeviceRow
import ai.ciris.mobile.shared.platform.rememberTextShare
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.primitives.CardShell
import ai.ciris.mobile.shared.ui.primitives.Chip
import ai.ciris.mobile.shared.ui.primitives.ChipSpec
import ai.ciris.mobile.shared.ui.primitives.CirisButton
import ai.ciris.mobile.shared.ui.primitives.QrCode
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.CirisTextField
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.QrScanAction
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.AddDevicePhase
import ai.ciris.mobile.shared.viewmodels.AddDeviceSetupState
import ai.ciris.mobile.shared.viewmodels.ApproveDeviceViewModel
import ai.ciris.mobile.shared.viewmodels.CodeLine
import ai.ciris.mobile.shared.viewmodels.DeviceRequestOutcome
import ai.ciris.mobile.shared.viewmodels.DeviceRequestRefusal
import ai.ciris.mobile.shared.viewmodels.IdentityPath
import ai.ciris.mobile.shared.viewmodels.shownSecsAgoAt
import ai.ciris.mobile.shared.viewmodels.wordsText
import ai.ciris.mobile.shared.viewmodels.formatCountdown
import ai.ciris.mobile.shared.viewmodels.windowSecsLeftAt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.datetime.Clock

/**
 * Test tags for "Add a device" on both devices (CSD-093 / CSD-094). One place,
 * so the CSDs, the flows and the screens cannot drift apart.
 */
object AddDeviceTags {
    // The wizard's first question.
    const val PATH_CHOICE = "setup_identity_path"
    const val PATH_NEW = "btn_setup_new_identity"
    const val PATH_EXISTING = "btn_setup_add_this_device"
    const val PATH_LOCKED = "txt_setup_identity_path_locked"

    // The new device (Setup's YOU step on the add-device path, and COMPLETE).
    const val CARD = "card_add_this_device"
    const val NAME = "input_add_device_name"
    const val CONTACT = "input_add_device_contact"
    const val SCAN = "btn_add_device_scan"
    /** Paste from the clipboard into the code field (CIRISClient#375); the card's derived tags. */
    const val PASTE = "btn_add_this_device_paste"
    const val PASTE_EMPTY = "txt_add_this_device_paste_empty"
    const val SEND = "btn_add_device_send"
    const val MATCH_CODE = "text_add_device_match_code"
    const val STATUS = "text_add_device_status"
    const val OWNER = "text_add_device_owner"
    const val MATCH_WORDS = "text_add_device_match_words"
    const val NODE_OWNER = "text_add_device_node_owner"
    const val FAILURE = "txt_add_device_failure"
    const val REFUSAL = "txt_add_this_device_refusal"
    const val NEW_REQUEST = "btn_add_device_new_request"
    const val CANCEL = "btn_add_device_cancel"
    const val CANCEL_CONFIRM_PREFIX = "confirm_add_device_cancel"
    const val CANCEL_OUTCOME = "text_add_device_cancel_outcome"
    const val CANCEL_ERROR = "add_device_cancel_error"
    /** The request goes out on the last step, not here. */
    const val SEND_LAST = "txt_add_device_send_last"
    /** A send or a cancel got no answer; the wizard is reading where the request stands. */
    const val UNSURE = "txt_add_device_unsure"
    const val CANCEL_UNSURE = "txt_add_device_cancel_unsure"
    const val CANCEL_STILL_LIVE = "txt_add_device_cancel_still_live"
    const val WAITING = "setup_add_device_waiting"
    const val WAITING_RETRY = "btn_add_device_finish_retry"

    // The approving device (My Identity), CSD-094. A tag that existed before this card was brought to 0.6
    // keeps its name (the card's `was:`); the rest are the card's derived tags.
    const val APPROVE_CARD = "card_approve_device"
    const val APPROVE_OPEN = "btn_approve_device_open"
    const val APPROVE_WINDOW = "text_approve_device_window"
    const val APPROVE_EMPTY = "approve_device_empty"
    const val APPROVE_REFUSAL = "approve_device_refusal"
    const val APPROVE_OUTCOME = "text_approve_device_outcome"
    const val APPROVE_STATE = "state_identity_management_device_requests"
    const val APPROVE_RETRY = "btn_identity_management_device_retry"
    const val APPROVE_SHOW_CODE = "btn_identity_management_device_show_code"
    const val APPROVE_CLOSE = "btn_identity_management_device_close"
    const val APPROVE_CONTACT_CODE = "txt_identity_management_device_contact_code"
    const val APPROVE_CONTACT_QR = "qr_identity_management_device_contact"
    /** Copy and Share beside the contact code, and the line saying what the last one did (CIRISClient#375). */
    const val APPROVE_COPY_CODE = "btn_identity_management_device_copy_code"
    const val APPROVE_SHARE_CODE = "btn_identity_management_device_share_code"
    const val APPROVE_CODE_LINE = "txt_identity_management_device_code_line"
    fun requestRow(id: String) = "approve_device_request_$id"
    fun requestCode(id: String) = "text_approve_device_code_$id"
    fun requestWords(id: String) = "txt_identity_management_device_words.$id"
    fun requestShown(id: String) = "txt_identity_management_device_shown.$id"
    fun requestState(id: String) = "chip_identity_management_device_state.$id"
    fun requestReason(id: String) = "txt_identity_management_device_reason.$id"
    fun approve(id: String) = "btn_approve_device_$id"
    fun deny(id: String) = "btn_deny_device_$id"
    /** The new device's note that a held addition can outlast its poll (0.5; goes with CSD-093's 0.6 pass). */
    const val CONFIRM_PREFIX = "confirm_device_request"
}

/** A server id resolved in the bundle, or null when the bundle does not carry it (it resolves to itself). */
@Composable
private fun resolvedId(id: String?): String? = id?.let { localizedString(it).takeIf { s -> s != id && s.isNotBlank() } }

/** A refusal as one block: the localized id first, the node's English beneath; the English alone when the id is unknown. */
@Composable
private fun RefusalBlock(reasonId: String?, detail: String?, fallbackTitle: String, tag: String) {
    val title = resolvedId(reasonId) ?: detail?.takeIf { it.isNotBlank() } ?: fallbackTitle
    StateBlock(
        ListState.Error(
            title = title,
            // The node's `detail` is a diagnostic ("Dial(Unreachable)"): never drawn. The title is the id's own line, or the node's English when the bundle has no line for the id.
            detail = null,
        ),
        tag = tag,
        inline = true,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/** The phases that name the person being joined: from the first answer on, until it is over. */
private val ownerShownPhases = setOf(AddDevicePhase.REQUESTED, AddDevicePhase.APPROVED, AddDevicePhase.APPLIED)

/** The six digits, large enough to compare across a table. */
@Composable
private fun MatchCode(code: String, tag: String) {
    val t = CirisTheme.tokens
    val grouped = if (code.length == 6) code.substring(0, 3) + " " + code.substring(3) else code
    Text(
        grouped,
        style = CirisTheme.type.signed.copy(fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp),
        color = t.ink,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clip(CirisShape.card)
            .background(t.sunken)
            .padding(vertical = 12.dp)
            .testable(tag, code),
    )
}

// ════════════════════════════ THE NEW DEVICE ════════════════════════════

/**
 * **The wizard's first question** (Eric's ruling, `FSD/ADD_DEVICE.md` §1.1):
 * a new CIRIS ID, or this device added to one the person already has. Neither
 * is preselected.
 */
@Composable
fun IdentityPathChoice(
    path: IdentityPath?,
    onChoose: (IdentityPath) -> Unit,
    modifier: Modifier = Modifier,
    /** A request is live: the other answer is disabled until it is cancelled (Codex, PR #189). */
    locked: Boolean = false,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    Column(modifier = modifier.fillMaxWidth().testable(AddDeviceTags.PATH_CHOICE, path?.name), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(localizedString("mobile.setup_path_title"), style = type.title, color = t.ink)
        PathOption(
            title = localizedString("mobile.setup_path_new"),
            body = localizedString("mobile.setup_path_new_desc"),
            selected = path == IdentityPath.NEW,
            enabled = !locked || path == IdentityPath.NEW,
            tag = AddDeviceTags.PATH_NEW,
            onClick = { onChoose(IdentityPath.NEW) },
        )
        PathOption(
            title = localizedString("mobile.setup_path_existing"),
            body = localizedString("mobile.setup_path_existing_desc"),
            selected = path == IdentityPath.EXISTING,
            enabled = !locked || path == IdentityPath.EXISTING,
            tag = AddDeviceTags.PATH_EXISTING,
            onClick = { onChoose(IdentityPath.EXISTING) },
        )
        if (locked) {
            val why = localizedString("mobile.setup_path_locked")
            Text(why, style = type.body, color = t.dim, modifier = Modifier.testable(AddDeviceTags.PATH_LOCKED, why))
        }
    }
}

@Composable
private fun PathOption(
    title: String,
    body: String,
    selected: Boolean,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CirisShape.card)
            .background(if (selected) t.sunken else t.raised)
            .border(CirisShape.hairlineWidth, if (selected) t.brand else t.hairlineStrong, CirisShape.card)
            .testableClickable(tag, enabled = enabled) { if (enabled) onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(title, style = type.body.copy(fontWeight = FontWeight.SemiBold), color = if (enabled) t.ink else t.mute)
        Spacer(Modifier.height(2.dp))
        Text(body, style = type.label, color = if (enabled) t.dim else t.mute)
    }
}

/**
 * **Add this device to an existing CIRIS ID** — the YOU step on that path
 * (CSD-093). Asks two things: this device's name (optional, the only naming
 * question) and the person's fedID the way *Share my ID* shows it (scan, long
 * form or short form). Then shows the match code big and where the request
 * stands. The rest of the wizard runs while the other device approves.
 */
@Composable
fun AddThisDeviceSection(
    state: AddDeviceSetupState,
    deviceName: String,
    onDeviceName: (String) -> Unit,
    onContact: (String) -> Unit,
    /** Null on the YOU step: the request is sent at the LAST step, not here (CSD-093). */
    onSend: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    onAskCancel: () -> Unit = {},
    onConfirmCancel: () -> Unit = {},
    onDismissCancel: () -> Unit = {},
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val phase = state.phase
    val editable = phase == AddDevicePhase.IDLE || phase == AddDevicePhase.REFUSED || phase.needsNewRequest
    CardShell(modifier = modifier, tag = AddDeviceTags.CARD, accent = t.brand) {
        Text(localizedString("mobile.add_device_title"), style = type.title, color = t.ink)
        Spacer(Modifier.height(4.dp))
        Text(localizedString("mobile.add_device_desc"), style = type.body, color = t.dim)

        Spacer(Modifier.height(12.dp))
        Text(localizedString("mobile.add_device_name_label"), style = type.label, color = t.dim)
        CirisTextField(
            tag = AddDeviceTags.NAME,
            value = deviceName,
            onValueChange = onDeviceName,
            placeholder = localizedString("mobile.add_device_name_hint"),
            enabled = editable,
        )

        Spacer(Modifier.height(12.dp))
        Text(localizedString("mobile.add_device_contact_label"), style = type.label, color = t.dim)
        Text(localizedString("mobile.add_device_contact_hint_7"), style = type.label, color = t.mute)
        // The way from a phone to a laptop with no camera, in one sentence.
        Text(localizedString("mobile.add_device_send_self"), style = type.label, color = t.mute)
        Spacer(Modifier.height(4.dp))
        CirisTextField(
            tag = AddDeviceTags.CONTACT,
            value = state.contact,
            onValueChange = onContact,
            enabled = editable,
            singleLine = false,
            mono = true,
        )
        if (editable) {
            val clipboard = LocalClipboardManager.current
            var pasteTried by remember { mutableStateOf(false) }
            // Paste is one press, so nobody has to long-press a 330-character field (CIRISClient#375).
            // It feeds the same handler as typing and scanning.
            CirisTextButton(
                label = localizedString("mobile.add_device_paste"),
                tag = AddDeviceTags.PASTE,
                onClick = {
                    pasteTried = true
                    pastedContactCode(clipboard.getText()?.text)?.let(onContact)
                },
                modifier = Modifier.padding(top = 4.dp),
            )
            if (pasteTried && state.contact.isBlank()) {
                val line = localizedString("mobile.add_device_paste_empty")
                Text(line, style = type.label, color = t.dim, modifier = Modifier.testable(AddDeviceTags.PASTE_EMPTY, line))
            }
            // The same handler the paste field feeds: a scan fills the field and never sends.
            QrScanAction(
                onScanned = { scanned -> onContact(scanned.trim()) },
                tag = AddDeviceTags.SCAN,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        Spacer(Modifier.height(12.dp))
        when {
            onSend == null && (phase == AddDevicePhase.IDLE || phase == AddDevicePhase.REFUSED) -> {
                if (phase == AddDevicePhase.REFUSED) {
                    RefusalBlock(
                        reasonId = state.refusalReasonId,
                        detail = state.detail,
                        fallbackTitle = localizedString("mobile.add_device_refused"),
                        tag = AddDeviceTags.REFUSAL,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                val line = localizedString("mobile.add_device_send_last")
                Text(line, style = type.body, color = t.dim, modifier = Modifier.testable(AddDeviceTags.SEND_LAST, line))
            }
            phase == AddDevicePhase.IDLE || phase == AddDevicePhase.SENDING -> CirisButton(
                label = localizedString(if (phase == AddDevicePhase.SENDING) "mobile.add_device_sending" else "mobile.add_device_send"),
                tag = AddDeviceTags.SEND,
                enabled = phase == AddDevicePhase.IDLE && state.contact.isNotBlank(),
                onClick = onSend ?: {},
            )
            phase == AddDevicePhase.REFUSED -> {
                RefusalBlock(
                    reasonId = state.refusalReasonId,
                    detail = state.detail,
                    fallbackTitle = localizedString("mobile.add_device_refused"),
                    tag = AddDeviceTags.REFUSAL,
                )
                Spacer(Modifier.height(8.dp))
                CirisButton(
                    label = localizedString("mobile.add_device_retry"),
                    tag = AddDeviceTags.SEND,
                    enabled = state.contact.isNotBlank(),
                    onClick = onSend ?: {},
                )
            }
            else -> AddDeviceProgressBlock(state = state, onNewRequest = onSend ?: {})
        }
        AddDeviceCancelLines(state, onAskCancel)
    }
    AddDeviceCancelSheet(state, onConfirmCancel, onDismissCancel)
}

/** Cancel, and what came of the last cancel; shared by the YOU step and COMPLETE's waiting screen. */
@Composable
fun AddDeviceCancelLines(state: AddDeviceSetupState, onAskCancel: () -> Unit) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    Column {
        if (state.cancellable) {
            Spacer(Modifier.height(8.dp))
            CirisTextButton(
                label = localizedString(if (state.cancelling) "mobile.add_device_cancelling" else "mobile.add_device_cancel"),
                tag = AddDeviceTags.CANCEL,
                danger = true,
                enabled = !state.cancelling && !state.cancelUnsure,
                onClick = onAskCancel,
            )
        }
        state.cancelError?.let { why ->
            RefusalBlock(reasonId = null, detail = why, fallbackTitle = localizedString("mobile.add_device_cancel_failed"), tag = AddDeviceTags.CANCEL_ERROR)
        }
        state.cancelOutcome?.let { outcome ->
            val key = when (outcome) {
                ai.ciris.mobile.shared.viewmodels.AddDeviceCancelOutcome.WITHDRAWN -> "mobile.add_device_cancelled_6"
                ai.ciris.mobile.shared.viewmodels.AddDeviceCancelOutcome.LOCAL_ONLY -> "mobile.add_device_cancelled_local"
                ai.ciris.mobile.shared.viewmodels.AddDeviceCancelOutcome.ALREADY_APPLIED -> "mobile.add_device_cancel_already_applied"
                ai.ciris.mobile.shared.viewmodels.AddDeviceCancelOutcome.STOPPED_RETRYING -> "mobile.add_device_stopped_retrying"
            }
            Spacer(Modifier.height(8.dp))
            Text(localizedString(key), style = type.body, color = t.dim, modifier = Modifier.testable(AddDeviceTags.CANCEL_OUTCOME, outcome.name.lowercase()))
        }
        if (state.cancelUnsure) {
            // The cancel got no answer: not known whether it was withdrawn. The wizard is reading.
            val line = localizedString("mobile.add_device_cancel_unsure")
            Spacer(Modifier.height(8.dp))
            Text(line, style = type.body, color = t.dim, modifier = Modifier.testable(AddDeviceTags.CANCEL_UNSURE, line))
        }
        if (state.cancelStillLive) {
            val line = localizedString("mobile.add_device_cancel_still_live")
            Spacer(Modifier.height(8.dp))
            Text(line, style = type.body, color = t.dim, modifier = Modifier.testable(AddDeviceTags.CANCEL_STILL_LIVE, line))
        }
    }
}

/** Cancel is one step (CSD-093): there is no sheet. Kept so the call sites keep their shape. */
@Composable
fun AddDeviceCancelSheet(state: AddDeviceSetupState, onConfirmCancel: () -> Unit, onDismissCancel: () -> Unit) = Unit

/** The match code and where the request stands; shared by the YOU step and COMPLETE's waiting screen. */
@Composable
fun AddDeviceProgressBlock(state: AddDeviceSetupState, onNewRequest: () -> Unit) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val phase = state.phase
    // The code matters while the other device is deciding; after approval it is history.
    if (phase == AddDevicePhase.REQUESTED) {
        state.matchCode?.let { code ->
            Text(localizedString("mobile.add_device_match_title_6"), style = type.body, color = t.ink)
            Spacer(Modifier.height(6.dp))
            MatchCode(code, AddDeviceTags.MATCH_CODE)
            if (state.matchWords.isNotEmpty()) {
                // The words beside the digits: both screens show them, and the person checks they agree.
                val words = state.matchWords.joinToString(" ")
                Spacer(Modifier.height(6.dp))
                Text(words, style = type.title, color = t.ink, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().testable(AddDeviceTags.MATCH_WORDS, words))
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    val (key, tone) = when (phase) {
        AddDevicePhase.REQUESTED -> when (state.serverState) {
            "dialling" -> "mobile.add_device_dialling"
            "seating" -> "mobile.add_device_seating"
            else -> "mobile.add_device_requested_6"
        } to t.dim
        AddDevicePhase.APPROVED -> "mobile.add_device_approved" to t.ok
        AddDevicePhase.APPLIED -> "mobile.add_device_applied" to t.ok
        AddDevicePhase.DENIED -> "mobile.add_device_denied" to t.danger
        // With a detail, the OTHER device no longer holds the request (its 15
        // minutes ran out, or an approval went uncollected for 15). Without
        // one, this device's own 15 minutes ran out.
        AddDevicePhase.EXPIRED -> (if (state.detail != null) "mobile.add_device_expired_elsewhere" else "mobile.add_device_expired") to t.danger
        AddDevicePhase.FAILED -> "mobile.add_device_failed" to t.danger
        AddDevicePhase.INTERRUPTED -> "mobile.add_device_interrupted" to t.danger
        // A send with no answer: not known whether it reached the node. The read decides.
        AddDevicePhase.UNSURE -> "mobile.add_device_unsure" to t.dim
        AddDevicePhase.REFUSED -> "mobile.add_device_refused" to t.danger
        // CIRISServer#792: the link to the other device can take minutes to come up.
        // CIRISServer#798: the other device's route has not reached this one yet;
        // the node's own id names the unannounced case (pairing QR or LAN).
        AddDevicePhase.RETRYING -> (
            if (state.refusalReasonId == SetupViewModel.ADD_DEVICE_OWNER_ROUTE_PENDING) SetupViewModel.ADD_DEVICE_OWNER_ROUTE_PENDING
            else "mobile.add_device_unreachable_retrying"
            ) to t.dim
        else -> "mobile.add_device_sending" to t.dim
    }
    val line = localizedString(key)
    Text(line, style = type.body, color = tone, modifier = Modifier.testable(AddDeviceTags.STATUS, phase.name.lowercase()))
    if (phase == AddDevicePhase.UNSURE) {
        val unsure = localizedString("mobile.add_device_unsure")
        Text(unsure, style = type.label, color = t.dim, modifier = Modifier.testable(AddDeviceTags.UNSURE, unsure))
    }
    if (phase == AddDevicePhase.REFUSED) {
        Spacer(Modifier.height(8.dp))
        RefusalBlock(
            reasonId = state.refusalReasonId,
            detail = state.detail,
            fallbackTitle = localizedString("mobile.add_device_refused"),
            tag = AddDeviceTags.REFUSAL,
        )
        Spacer(Modifier.height(8.dp))
        CirisButton(
            label = localizedString("mobile.add_device_retry"),
            tag = AddDeviceTags.NEW_REQUEST,
            enabled = state.contact.isNotBlank(),
            onClick = onNewRequest,
        )
    }
    if (phase in ownerShownPhases && state.ownerKeyId != null) {
        // The identity is shown, never asked for: the server names it once the approval verifies.
        val joining = localizedString("mobile.add_device_joining", "owner", state.ownerKeyId)
        Spacer(Modifier.height(4.dp))
        Text(joining, style = type.signed, color = t.ink, modifier = Modifier.testable(AddDeviceTags.OWNER, state.ownerKeyId))
    }
    if (phase == AddDevicePhase.APPLIED && state.nodeOwner != null && state.nodeOwner != "bound" && state.nodeOwner != "already_owned") {
        // This device is seated but its own account is not the person's: said by the node's reason id, in words.
        val id = state.nodeOwnerReasonId ?: "add_device.node_owner_${state.nodeOwner}"
        val line = localizedString("mobile.add_device_node_owner_${state.nodeOwner}")
        Spacer(Modifier.height(4.dp))
        Text(line, style = type.label, color = t.dim, modifier = Modifier.testable(AddDeviceTags.NODE_OWNER, id))
    }
    if (phase == AddDevicePhase.DENIED || phase == AddDevicePhase.EXPIRED || phase == AddDevicePhase.FAILED) {
        // An end is drawn by its reason id, with the node's English as the fallback (never a fixed sentence alone).
        RefusalBlock(
            reasonId = state.refusalReasonId,
            detail = state.detail,
            fallbackTitle = localizedString("mobile.add_device_failed"),
            tag = AddDeviceTags.FAILURE,
        )
    }
    if (phase.needsNewRequest) {
        Spacer(Modifier.height(8.dp))
        CirisButton(
            label = localizedString("mobile.add_device_send_new"),
            tag = AddDeviceTags.NEW_REQUEST,
            enabled = state.contact.isNotBlank(),
            onClick = onNewRequest,
        )
    }
}

/**
 * COMPLETE on the add-device path when `add-device/complete` answered 409
 * `add_device.not_approved`: the rest of the wizard is done, the other device
 * has not approved yet. No countdown here: once approved, the approval is held
 * on THIS node with no expiry, so the other device's window does not matter.
 */
@Composable
fun AddDeviceWaiting(
    state: AddDeviceSetupState,
    onRetry: () -> Unit,
    onNewRequest: () -> Unit,
    retryEnabled: Boolean,
    modifier: Modifier = Modifier,
    onAskCancel: () -> Unit = {},
    onConfirmCancel: () -> Unit = {},
    onDismissCancel: () -> Unit = {},
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    CardShell(modifier = modifier, tag = AddDeviceTags.WAITING) {
        Text(localizedString("mobile.add_device_waiting_title"), style = type.title, color = t.ink)
        Spacer(Modifier.height(4.dp))
        Text(localizedString("mobile.add_device_waiting_body"), style = type.body, color = t.dim)
        Spacer(Modifier.height(12.dp))
        AddDeviceProgressBlock(state = state, onNewRequest = onNewRequest)
        if (!state.phase.needsNewRequest) {
            Spacer(Modifier.height(8.dp))
            CirisTextButton(
                label = localizedString("mobile.add_device_check_again"),
                tag = AddDeviceTags.WAITING_RETRY,
                enabled = retryEnabled,
                onClick = onRetry,
            )
        }
        AddDeviceCancelLines(state, onAskCancel)
    }
    AddDeviceCancelSheet(state, onConfirmCancel, onDismissCancel)
}

// ════════════════════════════ THE APPROVING DEVICE ════════════════════════════

/**
 * **Add a device** on the device the person already has (CSD-094), on My Identity next to the device
 * roster. Open "Add a device", give the new device the contact code, compare the digits and words both
 * screens show, confirm or deny. The confirm is behind a ConfirmSheet; Deny is one step.
 *
 * The window gates what is SHOWN: a code shown while it is closed is denied by the node. When it closes
 * the codes already listed stay decidable, and "Stop accepting" closes it now.
 */
@Composable
fun ApproveDeviceCard(
    viewModel: ApproveDeviceViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsState()
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    var now by remember { mutableLongStateOf(Clock.System.now().toEpochMilliseconds()) }
    // Poll while visible: awaited, never overlapping (refreshNow holds a lock).
    LaunchedEffect(viewModel) {
        while (true) {
            viewModel.refreshNow()
            delay(3_000)
        }
    }
    // The window's countdown and each row's age tick locally between polls.
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            now = Clock.System.now().toEpochMilliseconds()
        }
    }

    CardShell(modifier = modifier, tag = AddDeviceTags.APPROVE_CARD, accent = t.brand) {
        Text(localizedString("mobile.approve_device_title"), style = type.title, color = t.ink)
        Spacer(Modifier.height(4.dp))
        Text(localizedString("mobile.approve_device_desc"), style = type.body, color = t.dim)
        Spacer(Modifier.height(10.dp))

        // A read that is not answered draws no window line, no rows and no empty sentence.
        val answered = state.loaded && !state.listFailed && state.listRefusal == null
        when {
            !state.loaded -> Text(
                localizedString("mobile.common_loading"), style = type.body, color = t.dim,
                modifier = Modifier.testable(AddDeviceTags.APPROVE_STATE, "loading"),
            )
            state.listFailed -> {
                StateBlock(
                    ListState.Error(title = localizedString("mobile.approve_device_list_failed")),
                    tag = AddDeviceTags.APPROVE_STATE,
                    inline = true,
                )
                CirisTextButton(label = localizedString("mobile.common_try_again"), tag = AddDeviceTags.APPROVE_RETRY, onClick = { viewModel.refresh() })
            }
            state.listRefusal != null -> {
                val r = state.listRefusal!!
                RefusalBlock(r.reasonId, r.detail, localizedString("mobile.approve_device_list_failed"), AddDeviceTags.APPROVE_STATE)
                CirisTextButton(label = localizedString("mobile.common_try_again"), tag = AddDeviceTags.APPROVE_RETRY, onClick = { viewModel.refresh() })
            }
        }

        if (answered) {
            val windowLeft = state.windowSecsLeftAt(now)
            if (state.open) {
                val line = localizedString("mobile.approve_device_window", "time", formatCountdown(windowLeft ?: 0))
                Text(line, style = type.body, color = t.ok, modifier = Modifier.testable(AddDeviceTags.APPROVE_WINDOW, "open"))
                Spacer(Modifier.height(8.dp))
                val code = state.contactCode
                if (code != null) {
                    ContactCodeBlock(
                        code = code,
                        qrPayload = state.qrPayload,
                        line = state.codeLine,
                        onCopied = { viewModel.codeCopied() },
                        onShared = { opened -> viewModel.codeShared(opened) },
                    )
                } else {
                    // This screen holds no code (opened elsewhere, or left and came back): the same POST re-issues it.
                    CirisTextButton(
                        label = localizedString("mobile.approve_device_show_code"),
                        tag = AddDeviceTags.APPROVE_SHOW_CODE,
                        onClick = { viewModel.open() },
                    )
                }
                CirisTextButton(label = localizedString("mobile.approve_device_close"), tag = AddDeviceTags.APPROVE_CLOSE, onClick = { viewModel.close() })
            } else {
                val line = localizedString("mobile.approve_device_window_closed")
                Text(line, style = type.body, color = t.dim, modifier = Modifier.testable(AddDeviceTags.APPROVE_WINDOW, "closed"))
                Spacer(Modifier.height(8.dp))
                CirisButton(
                    label = localizedString("mobile.approve_device_open"),
                    tag = AddDeviceTags.APPROVE_OPEN,
                    onClick = { viewModel.open() },
                )
            }

            Spacer(Modifier.height(10.dp))
            if (state.requests.isEmpty()) {
                StateBlock(
                    ListState.Empty(localizedString("mobile.approve_device_empty")),
                    tag = AddDeviceTags.APPROVE_EMPTY,
                    inline = true,
                )
            }
            state.requests.forEach { row -> RequestRow(row, state.shownSecsAgoAt(row, now), viewModel) }
        }

        state.refusal?.let { r ->
            RefusalBlock(r.reasonId, r.detail, localizedString("mobile.approve_device_refused"), AddDeviceTags.APPROVE_REFUSAL)
        }
        state.outcome?.let { o ->
            Spacer(Modifier.height(8.dp))
            val (key, value) = when (o) {
                is DeviceRequestOutcome.Confirmed -> "mobile.approve_device_confirmed" to "confirmed"
                is DeviceRequestOutcome.Denied -> "mobile.approve_device_denied" to "denied"
                is DeviceRequestOutcome.Closed -> "mobile.approve_device_closed" to "closed"
                // No answer: it is not known whether it was done; the list is read again.
                is DeviceRequestOutcome.NoAnswer -> "mobile.approve_device_no_answer" to "no_answer"
            }
            Text(
                localizedString(key),
                style = type.body,
                color = if (o is DeviceRequestOutcome.Confirmed) t.ok else t.dim,
                modifier = Modifier.testable(AddDeviceTags.APPROVE_OUTCOME, value),
            )
        }
    }

    state.confirming?.let { c ->
        ConfirmSheet(
            title = localizedString("mobile.approve_device_confirm_title"),
            facts = listOf(
                ConfirmFact(localizedString("mobile.approve_device_fact_code"), (listOf(c.row.digits) + c.row.words).joinToString(" "), mono = true),
                ConfirmFact(localizedString("mobile.approve_device_fact_effect"), localizedString("mobile.approve_device_effect")),
                ConfirmFact(localizedString("mobile.approve_device_fact_signing"), localizedString("mobile.approve_device_signing")),
            ),
            confirmLabel = localizedString("mobile.approve_device_approve"),
            onConfirm = { viewModel.confirm() },
            onDismiss = { viewModel.dismissConfirm() },
            tagPrefix = AddDeviceTags.CONFIRM_PREFIX,
        )
    }
}

/**
 * The person's contact code on the approving device, for the new device to take: the QR code to scan,
 * and the code as selectable text with Copy and, where the platform has a share sheet, Share
 * (CIRISClient#375). Desktop and web have no share sheet, so Share is absent there, not disabled.
 */
@Composable
private fun ContactCodeBlock(
    code: String,
    qrPayload: String?,
    line: CodeLine?,
    onCopied: () -> Unit,
    onShared: (opened: Boolean) -> Unit,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val clipboard = LocalClipboardManager.current
    val share = rememberTextShare()
    Text(localizedString("mobile.approve_device_give_code_2"), style = type.label, color = t.dim)
    qrPayload?.let { qr ->
        Spacer(Modifier.height(6.dp))
        QrCode(
            value = qr,
            contentDescription = localizedString("mobile.approve_device_qr_description"),
            tag = AddDeviceTags.APPROVE_CONTACT_QR,
        )
    }
    Spacer(Modifier.height(6.dp))
    SelectionContainer {
        Text(code, style = type.signed, color = t.ink, modifier = Modifier.testable(AddDeviceTags.APPROVE_CONTACT_CODE, code))
    }
    Spacer(Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        CirisButton(
            label = localizedString("mobile.common_copy"),
            tag = AddDeviceTags.APPROVE_COPY_CODE,
            onClick = {
                clipboard.setText(AnnotatedString(code))
                onCopied()
            },
        )
        if (share != null) {
            Spacer(Modifier.width(8.dp))
            CirisTextButton(
                label = localizedString("mobile.logs_share"),
                tag = AddDeviceTags.APPROVE_SHARE_CODE,
                onClick = { onShared(share.share(code)) },
            )
        }
    }
    line?.let { which ->
        val text = localizedString(
            when (which) {
                CodeLine.COPIED -> "mobile.approve_device_code_copied"
                CodeLine.SHARE_FAILED -> "mobile.approve_device_share_failed"
            },
        )
        Text(text, style = type.body, color = t.dim, modifier = Modifier.testable(AddDeviceTags.APPROVE_CODE_LINE, which.name.lowercase()))
    }
    // The way to a laptop with no camera, in one sentence.
    Text(
        localizedString(if (share != null) "mobile.approve_device_send_self" else "mobile.approve_device_send_self_copy"),
        style = type.label, color = t.mute,
    )
}

/**
 * What a Paste puts in the code field: the contact code found in [raw], or null when the clipboard holds
 * nothing. A code sent through a chat or a note can come back wrapped across lines or with words around
 * it; the node reads the code alone (whitespace and dashes inside it are fine), so the code is taken from
 * its `CIRIS-V4` prefix to its last group. A line break is followed only after a dash, where a wrapped
 * code breaks; the words after the last group are not taken. Without the prefix the text is kept as it
 * is, trimmed, and the node says what is wrong with it.
 */
fun pastedContactCode(raw: String?): String? {
    val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val start = Regex("CIRIS-?V4", RegexOption.IGNORE_CASE).find(text)?.range?.first ?: return text
    val out = StringBuilder()
    var i = start
    while (i < text.length) {
        val c = text[i]
        when {
            c.isLetterOrDigit() || c == '-' -> out.append(c)
            c.isWhitespace() && out.endsWith('-') -> Unit // a wrap after a group's dash
            else -> break
        }
        i++
    }
    return out.toString().trimEnd('-').takeIf { it.isNotEmpty() } ?: text
}

/** The state chip's bundle key for a row's `state`; an unknown state is said as the node sent it (never guessed). */
private fun rowStateKey(state: String): String? = when (state) {
    "held" -> "mobile.add_device_row_held"
    "confirmed" -> "mobile.add_device_row_confirmed"
    "awaiting_voice" -> "mobile.add_device_row_awaiting_voice"
    "seated" -> "mobile.add_device_row_seated"
    "denied" -> "mobile.add_device_row_denied"
    "expired" -> "mobile.add_device_row_expired"
    "gone" -> "mobile.add_device_row_gone"
    "failed" -> "mobile.add_device_row_failed"
    else -> null
}

@Composable
private fun RequestRow(row: AddDeviceRow, shownSecsAgo: Long, viewModel: ApproveDeviceViewModel) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val held = row.state == "held"
    val id = row.link.toString()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(CirisShape.card)
            .border(CirisShape.hairlineWidth, t.hairline, CirisShape.card)
            .padding(12.dp)
            .testable(AddDeviceTags.requestRow(id), row.state),
    ) {
        // No name and no device type: the list row carries neither (the node reads them after the confirm).
        Text(localizedString("mobile.approve_device_consent"), style = type.body.copy(fontWeight = FontWeight.SemiBold), color = t.ink)
        Spacer(Modifier.height(6.dp))
        Text(localizedString("mobile.approve_device_match"), style = type.label, color = t.dim)
        MatchCode(row.digits, AddDeviceTags.requestCode(id))
        if (row.words.isNotEmpty()) {
            Text(
                row.wordsText(),
                style = type.body.copy(fontWeight = FontWeight.SemiBold),
                color = t.ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testable(AddDeviceTags.requestWords(id), row.wordsText()),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            localizedString("mobile.approve_device_shown", "secs", shownSecsAgo.toString()),
            style = type.label, color = t.dim,
            modifier = Modifier.testable(AddDeviceTags.requestShown(id), shownSecsAgo.toString()),
        )
        // The row's own state, as a resting chip: confirmed and awaiting_voice draw no progress.
        val stateText = rowStateKey(row.state)?.let { localizedString(it) } ?: row.state
        Chip(ChipSpec(label = stateText, tag = AddDeviceTags.requestState(id)))
        if (row.state == "failed") {
            // The row's reason id from the bundle; never the node's `detail`.
            val why = resolvedId(row.reasonId) ?: localizedString("add_device.seat_failed")
            Text(why, style = type.label, color = t.danger, modifier = Modifier.testable(AddDeviceTags.requestReason(id), row.reasonId ?: ""))
        }
        if (held) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CirisButton(
                    label = localizedString("mobile.approve_device_approve"),
                    tag = AddDeviceTags.approve(id),
                    onClick = { viewModel.askApprove(row) },
                )
                Spacer(Modifier.width(8.dp))
                CirisTextButton(
                    label = localizedString("mobile.approve_device_deny"),
                    tag = AddDeviceTags.deny(id),
                    onClick = { viewModel.deny(row) },
                )
            }
        }
    }
}
