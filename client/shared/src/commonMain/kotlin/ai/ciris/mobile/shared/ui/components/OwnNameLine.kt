package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.OwnIdentityViewModel
import ai.ciris.mobile.shared.viewmodels.OwnNameRead
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** The person's own name, and the way to where it is set; null where a page is drawn without it (most tests). */
class OwnNameHint(val identity: OwnIdentityViewModel, val onAddName: () -> Unit)

val LocalOwnNameHint = staticCompositionLocalOf<OwnNameHint?> { null }

/**
 * For somebody without a name who is about to go into a group: how the others will see them, and the way to add a name
 * (CSD-106 section 1). A hint and never a gate. Nothing where they have a name, or where the device didn't say.
 */
@Composable
fun OwnNameLine() {
    val hint = LocalOwnNameHint.current ?: return
    LaunchedEffect(hint) { hint.identity.wantName(hint) }
    val own by hint.identity.identity.collectAsState()
    if (own.read != OwnNameRead.Read || own.keyId == null || own.name != null) return
    // As the chat names a member it knows no name for; which part of which key it will be is not known before.
    val said = localizedString("mobile.own_id_nameless", "member", localizedString("mobile.chat_sender_unnamed", "key", "…"))
    Column(Modifier.fillMaxWidth()) {
        Text(said, style = CirisTheme.type.body, color = CirisTheme.tokens.dim, modifier = Modifier.testable("txt_own_name_missing", said))
        CirisTextButton(localizedString("mobile.own_id_add_name"), tag = "btn_own_name_add", onClick = hint.onAddName)
    }
}
