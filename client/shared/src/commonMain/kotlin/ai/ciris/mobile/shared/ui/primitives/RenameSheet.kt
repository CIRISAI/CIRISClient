package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * A LABEL THIS PERSON GIVES (CIRISClient#380): what they call a contact or a room. The node keeps it for
 * this owner alone (server 0.6.7, `PUT /v1/contacts/{key_id}/name`, `PUT /v1/communities/{id}/name`); nothing
 * is signed and nothing is sent to anyone, so there is no confirm in front of it. An empty name clears the
 * label and the person's or the room's own name shows again.
 *
 * [target] is the key or room id being labelled, [who] what the sheet calls it, [refusal] the node's
 * `reason_id` for a refused save (a bundle key), or the no-answer sentence's key.
 */
data class LabelRename(
    val target: String,
    val who: String,
    val draft: String,
    val saving: Boolean = false,
    val refusal: String? = null,
)

/** The longest label the node takes (`names.not_a_name`: "up to 64 characters of plain text"). */
const val LABEL_MAX_CHARS = 64

/**
 * The one rename sheet. Tags, from [tagPrefix] as [ConfirmSheet] builds its own: `sheet_<prefix>`,
 * `input_<prefix>`, `btn_<prefix>_save`, `btn_<prefix>_cancel`, and `txt_<prefix>_refusal` while a save is refused.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RenameSheet(
    state: LabelRename,
    onDraft: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    tagPrefix: String,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val title = localizedString("mobile.own_id_rename")
    ModalBottomSheet(
        onDismissRequest = onCancel,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = t.raised,
        contentColor = t.ink,
        shape = CirisShape.sheet,
        tonalElevation = 0.dp,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().testable("sheet_$tagPrefix", state.who)
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp).navigationBarsPadding(),
        ) {
            Text(title, style = type.title, color = t.ink)
            // Who or what is being named: a name, never a key.
            Text(state.who, style = type.body, color = t.dim)
            Spacer(Modifier.height(8.dp))
            CirisTextField(
                tag = "input_$tagPrefix",
                value = state.draft,
                onValueChange = { onDraft(it.take(LABEL_MAX_CHARS)) },
                enabled = !state.saving,
            )
            Spacer(Modifier.height(6.dp))
            // "Only you see this name. Up to 64 characters."
            Text(localizedString("mobile.identity_label_hint"), style = type.label, color = t.dim)
            state.refusal?.let { id ->
                val line = localizedString(id)
                Spacer(Modifier.height(6.dp))
                Text(line, style = type.body, color = t.danger, modifier = Modifier.testable("txt_${tagPrefix}_refusal", line))
            }
            Spacer(Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, alignment = androidx.compose.ui.Alignment.End)) {
                CirisTextButton(localizedString("mobile.confirm_cancel"), tag = "btn_${tagPrefix}_cancel", onClick = onCancel)
                CirisButton(localizedString("mobile.own_id_rename_save"), tag = "btn_${tagPrefix}_save", onClick = onSave, enabled = !state.saving)
            }
        }
    }
}
