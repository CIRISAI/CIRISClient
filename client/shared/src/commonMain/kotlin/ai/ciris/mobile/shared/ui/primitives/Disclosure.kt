package ai.ciris.mobile.shared.ui.primitives

import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * PRIMITIVE · Disclosure — the "Advanced" group, and "In technical terms".
 * Closed by default; one line between two hairlines, with a chevron. Closed,
 * the line can say what is inside as it stands ([summary]: "Device name:
 * Mac mini · no hardware key"), so a person who never opens it still knows what
 * they are agreeing to. Opening is a short, quiet expand; with reduced motion
 * it simply appears.
 *
 * Nothing required lives in a Disclosure (the brief's rule; Next never has to
 * look inside one). The values inside belong to the caller's state, so closing
 * the group loses nothing.
 *
 * The header is an Action: [tag] (`btn_<surface>_<instance>`), its value
 * `open` or `closed`.
 */
@Composable
fun Disclosure(
    tag: String,
    modifier: Modifier = Modifier,
    title: String = localizedString("mobile.nav_advanced"),
    summary: String? = null,
    initiallyOpen: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val reduced = LocalReducedMotion.current
    var open by rememberSaveable(tag) { mutableStateOf(initiallyOpen) }
    val closed = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 90f else -90f
    val turn by animateFloatAsState(if (open) 0f else closed, quietSpec(reduced), label = "chevron")
    Column(modifier.fillMaxWidth()) {
        HorizontalDivider(thickness = CirisShape.hairlineWidth, color = t.hairline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testableClickable(tag, if (open) "open" else "closed") { open = !open }
                .padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = type.body.copy(fontWeight = FontWeight.SemiBold), color = t.ink)
                if (summary != null && !open) {
                    Text(summary, style = type.body, color = t.dim, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(12.dp))
            Chevron(down = true, rotation = turn, modifier = Modifier.size(12.dp))
        }
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(quietSpec(reduced), expandFrom = Alignment.Top) + fadeIn(quietSpec(reduced)),
            exit = shrinkVertically(quietSpec(reduced), shrinkTowards = Alignment.Top) + fadeOut(quietSpec(reduced)),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                content = content,
            )
        }
        HorizontalDivider(thickness = CirisShape.hairlineWidth, color = t.hairline)
    }
}
