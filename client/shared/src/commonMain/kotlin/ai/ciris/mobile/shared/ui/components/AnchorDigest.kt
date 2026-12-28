package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp

/**
 * The full 64-hex digest behind the anchor line's short form, one tap away and copyable (CC,
 * 2026-12-05: the short form is 48 bits, so a look-alike template could match it). [digest] is the exact
 * value the approval sent; [tag] is the test tag of the revealed text.
 */
@Composable
fun AnchorDigestReveal(digest: String?, tag: String, toggleTag: String = tag + "_toggle", copyTag: String = tag + "_copy") {
    if (digest.isNullOrBlank()) return
    var shown by remember(digest) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    Column {
        CirisTextButton(
            localizedString(if (shown) "mobile.setup_step_anchor_hide_digest" else "mobile.setup_step_anchor_show_digest"),
            tag = toggleTag,
            onClick = { shown = !shown },
        )
        if (shown) {
            SelectionContainer {
                Text(digest, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.testable(tag, text = digest))
            }
            CirisTextButton(
                localizedString("mobile.common_copy"), tag = copyTag,
                onClick = { clipboard.setText(AnnotatedString(digest)) },
            )
        }
    }
}
