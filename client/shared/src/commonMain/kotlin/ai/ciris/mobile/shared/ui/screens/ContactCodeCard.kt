package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.ceg.shortKey
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.ContactCodeResponse
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.CardShell
import ai.ciris.mobile.shared.ui.primitives.Chip
import ai.ciris.mobile.shared.ui.primitives.ChipKind
import ai.ciris.mobile.shared.ui.primitives.ChipSpec
import ai.ciris.mobile.shared.ui.primitives.CirisButton
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.QrCode
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.primitives.oneAfterTheOther
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.ContactCodeNodes
import ai.ciris.mobile.shared.viewmodels.ContactCodeState
import ai.ciris.mobile.shared.viewmodels.MakeReachableState
import ai.ciris.mobile.shared.viewmodels.contactCodeRowTicked
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp

/**
 * **Share my contact code** (CSD-092) — the person's own code, as text and as
 * a QR, naming the devices they choose.
 *
 * One card, one state at a time, each under the CSD's tag: the code
 * (`card_contact_code`), nothing announced (`contact_code_unreachable`, and NO
 * QR: a code that reaches nobody is not drawn as if it worked), loading, and
 * the error — including a node older than 0.5.218, which is said as that and
 * not as an empty card.
 *
 * The code is an address, not a credential (CC 2.6.8(e)): nothing here calls
 * it proof of anything.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContactCodeCard(
    state: ContactCodeState,
    nodesChoice: ContactCodeNodes,
    ticked: Set<String>,
    refusal: NodeRefusal?,
    makeReachable: MakeReachableState,
    onChoose: (ContactCodeNodes) -> Unit,
    onToggleNode: (String) -> Unit,
    onMakeReachable: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    /** Who this code is: the person's name and the forms they hand out (CIRISClient#405). Null draws none. */
    ownBlock: (@Composable () -> Unit)? = null,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    CardShell(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        tag = if (state is ContactCodeState.Ready) PeopleTags.CODE_CARD else null,
        accent = t.brand,
    ) {
        Text(localizedString("mobile.contact_code_title"), style = type.title, color = t.ink)
        Spacer(Modifier.height(8.dp))
        if (ownBlock != null && state != ContactCodeState.Closed) {
            ownBlock()
            Spacer(Modifier.height(10.dp))
        }
        Column(Modifier.testable("state_contacts_share_code", codeState(state))) { when (state) {
            ContactCodeState.Closed -> Unit
            ContactCodeState.Loading -> StateBlock(ListState.Loading, tag = PeopleTags.CODE_LOADING, inline = true)
            // No answer, or none with a reason: said as that, never as a kind of node.
            ContactCodeState.Failed -> StateBlock(
                ListState.Error(
                    title = localizedString("mobile.contact_code_error"),
                    body = localizedString("mobile.contact_code_no_answer"),
                ),
                tag = PeopleTags.CODE_ERROR,
                inline = true,
            )
            // A no is a state of its own, and its id's sentence is all that is said of it.
            is ContactCodeState.Refused -> StateBlock(
                ListState.Error(title = localizedString("mobile.contact_code_error"), body = sentenceFor(state.reasonId)),
                tag = "state_contacts_share_code__refused",
                inline = true,
            )
            ContactCodeState.Unreachable -> Unreachable(makeReachable, onMakeReachable)
            is ContactCodeState.Ready -> Populated(state.code, nodesChoice, ticked, refusal, onChoose, onToggleNode)
        } }
        Spacer(Modifier.height(8.dp))
        CirisTextButton(localizedString("common_close"), tag = PeopleTags.CODE_CLOSE, onClick = onClose)
    }
}

/** The bundle's sentence for a reason id, or null when it has none: the id itself is never drawn. */
@Composable
private fun sentenceFor(reasonId: String?): String? =
    reasonId?.let { id -> localizedString(id).takeIf { it != id && it.isNotBlank() } }

/** The code read, as `state_contacts_share_code` says it. */
private fun codeState(state: ContactCodeState): String = when (state) {
    ContactCodeState.Closed -> "idle"
    ContactCodeState.Loading -> "loading"
    ContactCodeState.Failed -> "error"
    is ContactCodeState.Refused -> "refused"
    ContactCodeState.Unreachable -> "empty"
    is ContactCodeState.Ready -> "populated"
}

@Composable
private fun Unreachable(makeReachable: MakeReachableState, onMakeReachable: () -> Unit) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val sentence = localizedString("mobile.contact_code_unreachable")
    Text(sentence, style = type.body, color = t.ink, modifier = Modifier.testable(PeopleTags.CODE_UNREACHABLE, sentence))
    Spacer(Modifier.height(8.dp))
    val busy = makeReachable == MakeReachableState.Busy
    var asking by remember { mutableStateOf(false) }
    CirisButton(
        label = if (busy) localizedString("mobile.contact_code_make_reachable_busy")
        else localizedString("mobile.contact_code_make_reachable"),
        tag = PeopleTags.CODE_MAKE_REACHABLE,
        enabled = !busy,
        onClick = { asking = true },
    )
    // The press opens this and sends nothing: the owner's binding of this device goes out to the whole federation,
    // and only the yes sends it (CIRISClient#682).
    if (asking && !busy) {
        ConfirmSheet(
            title = localizedString("mobile.contact_code_make_reachable"),
            facts = listOf(
                ConfirmFact(localizedString("mobile.contact_code_reach_fact_signs"), localizedString("mobile.contact_code_reach_signs")),
                ConfirmFact(localizedString("mobile.own_id_rename_fact_who"), localizedString("mobile.announce_who_sees")),
                ConfirmFact(localizedString("mobile.contact_code_reach_fact_not_yet"), localizedString("mobile.contact_code_reach_not_yet")),
            ),
            confirmLabel = localizedString("mobile.contact_code_make_reachable"),
            onConfirm = { asking = false; onMakeReachable() },
            onDismiss = { asking = false },
            tagPrefix = "contacts_share_reach_sheet",
            note = localizedString("mobile.announce_take_back"),
        )
    }
    when (makeReachable) {
        MakeReachableState.Idle, MakeReachableState.Busy -> Unit
        is MakeReachableState.Done, is MakeReachableState.Refused -> ReachLine(
            PeopleTags.CODE_REACHABLE_STATUS,
            when {
                makeReachable is MakeReachableState.Refused -> reachRefusal(makeReachable.reasonId)
                // What the device did, and the next start only where its answer promises it (CIRISServer#1059).
                makeReachable == MakeReachableState.Done(nextStartAnnounced = true) -> localizedString("mobile.contact_code_reach_done_next_start")
                else -> localizedString("mobile.contact_code_reach_done")
            },
            danger = makeReachable is MakeReachableState.Refused,
        )
        is MakeReachableState.NotKnown -> {
            ReachLine("txt_contacts_share_reach_unknown", localizedString("mobile.data_act_no_answer"), danger = true)
            makeReachable.listed?.let {
                ReachLine("txt_contacts_share_reach_checked", localizedString(if (it) "mobile.contact_code_reach_found" else "mobile.contact_code_reach_not_found"))
            }
        }
    }
}

@Composable
private fun ReachLine(tag: String, line: String, danger: Boolean = false) {
    val t = CirisTheme.tokens
    Spacer(Modifier.height(6.dp))
    Text(line, style = CirisTheme.type.body, color = if (danger) t.danger else t.dim, modifier = Modifier.testable(tag, line))
}

/** Why the announce was refused, by its id. The anonymous one has a sentence of its own here: the shared one is about a choice in setup. */
@Composable
internal fun reachRefusal(reasonId: String?): String =
    if (reasonId == "setup_anonymous_requires_unannounced") localizedString("mobile.contact_code_reach_anonymous")
    else sentenceFor(reasonId) ?: localizedString("mobile.contact_code_make_reachable_failed")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Populated(
    code: ContactCodeResponse,
    nodesChoice: ContactCodeNodes,
    ticked: Set<String>,
    refusal: NodeRefusal?,
    onChoose: (ContactCodeNodes) -> Unit,
    onToggleNode: (String) -> Unit,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val clipboard = LocalClipboardManager.current
    var copied by remember(code.code) { mutableStateOf(false) }
    val names = code.availableNodes.associate { n -> n.nodeKeyId to (n.label ?: shortKey(n.nodeKeyId)) }
    fun nameOf(id: String) = names[id] ?: shortKey(id)

    // ── The stale-picker refusal, said beside the code that is true now ─────
    refusal?.let { r ->
        StateBlock(
            ListState.Error(
                title = localizedString(r.reasonId ?: "mobile.contact_code_error"),
                body = localizedString("mobile.contact_code_list_reloaded"),
            ),
            tag = PeopleTags.CODE_REFUSAL,
            inline = true,
        )
        Spacer(Modifier.height(8.dp))
    }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        QrCode(
            value = code.qrValue,
            contentDescription = localizedString("mobile.contact_code_qr_desc"),
            tag = PeopleTags.CODE_QR,
        )
    }
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            code.code, style = type.signed, color = t.ink,
            modifier = Modifier.weight(1f).testable(PeopleTags.CODE_TEXT, code.code),
        )
        Spacer(Modifier.width(8.dp))
        CirisTextButton(
            if (copied) localizedString("mobile.contact_code_copied") else localizedString("mobile.contact_code_copy"),
            tag = PeopleTags.CODE_COPY,
            onClick = { clipboard.setText(AnnotatedString(code.code)); copied = true },
        )
    }
    Spacer(Modifier.height(6.dp))
    val included = includedSentence(code.includedNodes.map { nameOf(it.keyId) }, listed = code.availableNodes.any { it.announced })
    Text(included, style = type.body, color = t.ink, modifier = Modifier.testable(PeopleTags.CODE_INCLUDED, included))
    if (code.nodesWithoutTransport.isNotEmpty()) {
        Text(
            localizedString(
                "mobile.contact_code_without_transport", "devices",
                oneAfterTheOther(code.nodesWithoutTransport.map { nameOf(it) }),
            ),
            style = type.body, color = t.dim,
        )
    }
    Spacer(Modifier.height(4.dp))
    val disclosure = localizedString("mobile.contact_code_disclosure")
    Text(disclosure, style = type.body, color = t.dim, modifier = Modifier.testable("txt_contacts_share_disclosure", disclosure))

    // ── Which devices go in: the person's choice ────────────────────────────
    Spacer(Modifier.height(10.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(
            Triple(ContactCodeNodes.ALL, localizedString("mobile.contact_code_nodes_all"), PeopleTags.CODE_NODES_ALL),
            Triple(ContactCodeNodes.LIST, localizedString("mobile.contact_code_nodes_list"), PeopleTags.CODE_NODES_LIST),
            Triple(ContactCodeNodes.NONE, localizedString("mobile.contact_code_nodes_none"), PeopleTags.CODE_NODES_NONE),
        ).forEach { (mode, label, tag) ->
            Chip(ChipSpec(
                label = label,
                tag = tag,
                kind = ChipKind.CHOICE,
                selected = nodesChoice == mode,
                onClick = { onChoose(mode) },
            ))
        }
    }
    Spacer(Modifier.height(8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        code.availableNodes.forEach { node ->
            Chip(ChipSpec(
                label = nameOf(node.nodeKeyId),
                tag = PeopleTags.codeNode(node.nodeKeyId),
                kind = ChipKind.FILTER,
                selected = contactCodeRowTicked(nodesChoice, ticked, node.nodeKeyId),
                onClick = { onToggleNode(node.nodeKeyId) },
            ))
        }
    }
    // How the devices offered stand (CSD-092 §2). "Only reachable devices can go in" is false once one that isn't listed can.
    // The only one a node offers unlisted is itself.
    val note = localizedString(if (code.availableNodes.all { it.announced }) "mobile.contact_code_private_note" else "mobile.contact_code_unlisted_note")
    Spacer(Modifier.height(6.dp))
    Text(note, style = type.body, color = t.dim, modifier = Modifier.testable(PeopleTags.CODE_PRIVATE_NOTE, note))
}

/** "This code includes 2 devices: Phone, Laptop." — read back from the node, not the picker. [listed]: a device of theirs is in the directory. */
@Composable
private fun includedSentence(names: List<String>, listed: Boolean): String = when (names.size) {
    0 -> localizedString(if (listed) "mobile.contact_code_included_none" else "mobile.contact_code_included_none_unlisted")
    1 -> localizedString("mobile.contact_code_included_one", "device", names.single())
    else -> localizedString(
        "mobile.contact_code_included_many",
        mapOf("count" to names.size.toString(), "devices" to oneAfterTheOther(names)),
    )
}
