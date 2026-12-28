package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.CirisButton
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.CirisTextField
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.OffReason
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.OwnIdentity
import ai.ciris.mobile.shared.viewmodels.OwnNameRead
import ai.ciris.mobile.shared.viewmodels.OwnRename
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp

/** The block's tags (CSD-092, CSD-037; CIRISClient#405). */
object OwnIdTags {
    const val BLOCK = "card_own_identity"
    const val NAME = "txt_own_id_name"
    const val SHORT = "txt_own_id_short"
    const val COPY_NAME = "btn_own_id_copy_name"
    const val COPY_SHORT = "btn_own_id_copy_short"
    const val COPY_LONG = "btn_own_id_copy_long"
    const val COPY_URN = "btn_own_id_copy_urn"
    const val COPIED = "txt_own_id_copied"
    const val RENAME = "btn_own_id_rename"
    const val INPUT = "input_own_id_name"
    const val SAVE = "btn_own_id_rename_save"
    const val CONFIRM_PREFIX = "own_id_rename"
    const val OUTCOME = "txt_own_id_rename_outcome"
}

/** The name read, as `state_contacts_own_name` says it. */
private fun ownNameState(identity: OwnIdentity): String = when (identity.read) {
    OwnNameRead.Idle -> "idle"
    OwnNameRead.Loading -> "loading"
    OwnNameRead.Read -> if (identity.name != null) "populated" else "empty"
    is OwnNameRead.Refused -> "refused"
    OwnNameRead.Failed -> "error"
}

/** The sentence for a refusal: the bundle's for its id, else [otherwise]. Never the id and never the node's English. */
@Composable
private fun refusedLine(reasonId: String?, otherwise: String): String =
    reasonId?.let { id -> localizedString(id).takeIf { it != id && it.isNotBlank() } } ?: localizedString(otherwise)

/**
 * THE PERSON'S OWN FEDERATION ID, BY NAME (CIRISClient#405): the name the node serves
 * beside the ID's short form, with a copy button for each form a person hands out (the
 * name, the short code, the long code, the full ID), and a rename that asks first and
 * says who will see it. Drawn in Share my ID (CSD-092) and Devices & keys (CSD-037).
 *
 * The full ID is never the headline: it is behind its copy button (#406's rule).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OwnIdentityBlock(
    identity: OwnIdentity,
    rename: OwnRename,
    onStartRename: () -> Unit,
    onEditDraft: (String) -> Unit,
    onSave: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf<String?>(null) }
    fun copy(what: String, text: String) {
        clipboard.setText(AnnotatedString(text))
        copied = what
    }
    Column(modifier = modifier.fillMaxWidth().testable(OwnIdTags.BLOCK), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(localizedString("mobile.own_id_name_label"), style = type.label, color = t.dim)
        // The test-mode display override (TestDisplayName) changes only this line: the copy button, the rename's
        // draft and the PUT keep the node's name.
        val shownName = ai.ciris.mobile.shared.testing.TestDisplayName.shown(identity.name)
        val (nameTag, name) = when (val read = identity.read) {
            OwnNameRead.Idle -> null to null
            OwnNameRead.Loading -> "state_contacts_own_name__loading" to localizedString("mobile.common_loading")
            is OwnNameRead.Refused -> "state_contacts_own_name__refused" to refusedLine(read.reasonId, "mobile.own_id_name_unread")
            OwnNameRead.Failed -> "state_contacts_own_name__error" to localizedString("mobile.own_id_name_unread")
            OwnNameRead.Read -> OwnIdTags.NAME to (shownName ?: localizedString("mobile.own_id_name_none"))
        }
        Box(Modifier.testable("state_contacts_own_name", ownNameState(identity))) {
            if (nameTag != null && name != null) {
                Text(
                    name, style = type.title, color = if (identity.read == OwnNameRead.Read && shownName != null) t.ink else t.dim,
                    modifier = Modifier.testable(nameTag, name),
                )
            }
        }
        identity.keyId?.let { k ->
            val short = ai.ciris.mobile.shared.ceg.shortKey(k)
            Text(short, style = type.signed, color = t.dim, modifier = Modifier.testable(OwnIdTags.SHORT, short))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            identity.name?.let { n ->
                CirisTextButton(localizedString("mobile.own_id_copy_name"), tag = OwnIdTags.COPY_NAME, onClick = { copy("name", n) })
            }
            identity.shortCode?.let { c ->
                CirisTextButton(localizedString("mobile.own_id_copy_short"), tag = OwnIdTags.COPY_SHORT, onClick = { copy("short", c) })
            }
            identity.longCode?.let { c ->
                CirisTextButton(localizedString("mobile.own_id_copy_long"), tag = OwnIdTags.COPY_LONG, onClick = { copy("long", c) })
            }
            identity.keyId?.let { k ->
                CirisTextButton(localizedString("mobile.own_id_copy_urn"), tag = OwnIdTags.COPY_URN, onClick = { copy("urn", k) })
            }
        }
        copied?.let {
            val line = localizedString("mobile.own_id_copied")
            Text(line, style = type.label, color = t.dim, modifier = Modifier.testable(OwnIdTags.COPIED, line))
        }
        when (rename) {
            OwnRename.Closed, is OwnRename.Done, is OwnRename.Refused, is OwnRename.NotKnown -> {
                when (rename) {
                    is OwnRename.Done -> localizedString("mobile.own_id_rename_done", "name", rename.name)
                    is OwnRename.Refused -> refusedLine(rename.reasonId, "mobile.setup_apply_refused")
                    is OwnRename.NotKnown -> localizedString("mobile.own_id_rename_no_answer")
                    else -> null
                }?.let { line ->
                    Text(
                        line, style = type.body, color = if (rename is OwnRename.Done) t.dim else t.danger,
                        modifier = Modifier.testable(OwnIdTags.OUTCOME, line),
                    )
                }
                if (identity.keyId != null && identity.read == OwnNameRead.Read) {
                    CirisTextButton(localizedString("mobile.own_id_rename"), tag = OwnIdTags.RENAME, onClick = onStartRename)
                }
            }
            is OwnRename.Editing, OwnRename.Saving -> {
                val draft = (rename as? OwnRename.Editing)?.draft.orEmpty()
                val hasNewName = draft.isNotBlank() && draft.trim() != identity.name
                CirisTextField(tag = OwnIdTags.INPUT, value = draft, onValueChange = onEditDraft, enabled = rename is OwnRename.Editing)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CirisTextButton(localizedString("common_cancel"), tag = "btn_contacts_own_rename_cancel", onClick = onCancel)
                    CirisButton(
                        localizedString("mobile.own_id_rename_save"), tag = OwnIdTags.SAVE, onClick = onSave,
                        enabled = rename is OwnRename.Editing && hasNewName,
                    )
                    OffReason(OwnIdTags.SAVE, off = rename == OwnRename.Saving)
                }
                if (rename is OwnRename.Editing && !hasNewName) {
                    val needs = localizedString("mobile.own_id_rename_needs_name")
                    Text(needs, style = type.label, color = t.dim, modifier = Modifier.testable("btn_own_id_rename_save__reason", needs))
                }
                if (rename is OwnRename.Editing && rename.confirming) {
                    ConfirmSheet(
                        title = localizedString("mobile.own_id_rename_confirm_title", "name", draft.trim()),
                        facts = listOf(
                            ConfirmFact(localizedString("mobile.own_id_rename_fact_name"), draft.trim()),
                            ConfirmFact(localizedString("mobile.own_id_rename_fact_who"), localizedString("mobile.own_id_rename_who")),
                            ConfirmFact(localizedString("mobile.own_id_rename_fact_not"), localizedString("mobile.own_id_rename_not")),
                        ),
                        confirmLabel = localizedString("mobile.own_id_rename_confirm"),
                        onConfirm = onConfirm,
                        onDismiss = onCancel,
                        tagPrefix = OwnIdTags.CONFIRM_PREFIX,
                    )
                }
            }
        }
    }
}
