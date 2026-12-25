package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.nav.NavSurface
import ai.ciris.mobile.shared.ui.nav.NavTags
import ai.ciris.mobile.shared.ui.primitives.ChipSpec
import ai.ciris.mobile.shared.ui.primitives.ItemRow
import ai.ciris.mobile.shared.ui.primitives.wholeWords
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/*
 * The parts of the frame the destinations shell (CSD-149) draws around a card: the header with the one back arrow,
 * the opened thing's name, and the rows of an entry's list. They were the old grid's (CirclesShell.kt, TabPage.kt)
 * and stayed when the grid went in phase 2 of CIRISClient#547.
 */

private fun Modifier.mirrored(): Modifier = this.scale(scaleX = -1f, scaleY = 1f)

/** The opened thing's name, in the destinations shell's top bar (CSD-149 §2.1, 1). */
internal const val SHELL_CARD_TITLE_TAG = "shell_card_title"

/**
 * ONE BACK. A card screen inside the shell draws no back arrow of its own: this row does, under the top bar, so back
 * always sits in the same place and always means the same thing, the page the card was opened from. A destination's
 * first page is not a sub-screen, so there the arrow is absent rather than disabled. A screen that publishes its own
 * title (a chat's name) draws it here, beside the arrow.
 */
@Composable
internal fun CardHeader(title: String?, onBack: (() -> Unit)?, published: (@Composable () -> Unit)?) {
    if (title == null && onBack == null && published == null) return
    val t = CirisTheme.tokens
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(t.ground)
            .padding(start = 6.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)
            .shellCardHeader(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (onBack != null) {
            BackArrow(onBack)
        } else {
            Spacer(Modifier.width(6.dp))
        }
        if (published != null) {
            PublishedName(published)
        } else if (title != null) {
            ShellCardTitle(title)
        }
    }
}

/** The line that has the back arrow in it, under the top bar or as the top bar of an open chat. */
internal fun Modifier.shellCardHeader(): Modifier = testable("shell_card_header")

/** A name that the page itself publishes (a chat's, with the line under it), wherever the shell draws it. */
@Composable
internal fun PublishedName(name: @Composable () -> Unit, modifier: Modifier = Modifier) = Box(modifier = modifier.testable(SHELL_CARD_TITLE_TAG).wholeWords()) {
    ProvideTextStyle(CirisTheme.type.title.copy(color = CirisTheme.tokens.ink)) { name() }
}

/** The one back arrow, wherever the shell draws it. */
@Composable
internal fun BackArrow(onBack: () -> Unit, size: androidx.compose.ui.unit.Dp = 36.dp) {
    val label = localizedString("nav.back")
    Box(
        modifier = Modifier.size(size).clip(CircleShape).testableClickable("btn_nav_back", label) { onBack() },
        contentAlignment = Alignment.Center,
    ) {
        // The label is the screen reader's only handle on this control: a test tag is not a description.
        // The glyph points to the right, where back is in a language that runs from the right.
        Glyph(
            GlyphName.ARROW_FORWARD, tint = CirisTheme.tokens.dim, size = 18.dp,
            contentDescription = label, modifier = if (LocalLayoutDirection.current == LayoutDirection.Rtl) Modifier else Modifier.mirrored(),
        )
    }
}

/**
 * The opened thing's name, drawn once, in the top bar (CSD-149 §2.1, 1). One composable, so the tag has one place. The bar
 * is as high as the name needs. Each name of the app's own has room in these six lines, with the largest text and the
 * widest letters too; a longer one, which only a person's own name for a group can be, ends in an ellipsis.
 */
@Composable
internal fun ShellCardTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        title,
        style = CirisTheme.type.title, color = CirisTheme.tokens.ink,
        maxLines = 6, overflow = TextOverflow.Ellipsis,
        modifier = modifier.testable(SHELL_CARD_TITLE_TAG).wholeWords(),
    )
}

/**
 * Rows of surfaces: an entry's list on Me or More, and the rows on the page an entry opens on (CSD-149 §2.11). These
 * rows are app chrome, a way to a screen and not a signed claim, so they carry no receipt.
 *
 * A COLUMN, NOT A LAZY ONE. At most a couple of dozen rows of chrome: lazy composition saves nothing here and costs the
 * thing that matters, because a row that has not been composed has no test tag, and a row with no test tag cannot be
 * driven, photographed for the atlas, or proved to exist.
 */
@Composable
internal fun SurfaceList(
    surfaces: List<NavSurface>,
    tag: String,
    onOpen: (NavSurface) -> Unit,
    badges: Map<NavSurface, Int> = emptyMap(),
    /** Drawn under the rows, inside the list's own scroll (this device's version, CIRISClient#547). */
    footer: (@Composable () -> Unit)? = null,
    /** Drawn above the rows: what a person comes to this page for (Blocked people on Me, Privacy). */
    header: (@Composable () -> Unit)? = null,
) {
    val t = CirisTheme.tokens
    Column(
        modifier = Modifier
            .fillMaxSize()
            .testable(tag)
            .testableVerticalScroll(name = tag)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        header?.invoke()
        for (s in surfaces) {
            ItemRow(
                glyph = GlyphName.CIRCLE,
                glyphTint = t.dim,
                title = surfaceLabel(s),
                tag = NavTags.navTag(s),
                chips = (badges[s] ?: 0).takeIf { it > 0 }?.let { n ->
                    listOf(ChipSpec(n.toString(), tag = "badge_${NavTags.navTag(s)}", tone = ai.ciris.mobile.shared.ui.theme.Tone.BRAND))
                } ?: emptyList(),
                onClick = { onOpen(s) },
                leading = { Icon(s.icon, contentDescription = null, tint = t.dim, modifier = Modifier.size(20.dp)) },
            )
        }
        footer?.invoke()
    }
}

/** The surface's plain name: its localization key when the locale has it, else its English label. */
@Composable
fun surfaceLabel(s: NavSurface): String {
    val key = s.labelKey ?: return s.label
    val v = localizedString(key)
    return if (v == key) s.label else v
}
