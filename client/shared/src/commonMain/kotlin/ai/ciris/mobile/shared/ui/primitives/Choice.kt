package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * PRIMITIVE · Choice (CSD/5 B11, prefix `opt`, keyed by option, slot `cost`)
 * — one question, a small set of answers, one picked.
 *
 * "Nothing is preselected unless the card names the default and its cost."
 * So [selected] starts null unless the caller passes the default, and the
 * option that IS the default says so ([ChoiceOption.recommended], drawn as a
 * "Recommended" mark). Each answer may carry one line saying what it gives and
 * what it costs; that line is the `cost` slot.
 *
 * An option the person cannot take here stays on screen with its reason
 * ([ChoiceOption.unavailable], L5): disabled, and saying why. It lies flat on the page, with no card of its own and no
 * ring to press: drawn like the others it was taken for an answer (Eric, on a real iPhone, 2026-12-26).
 *
 * Tags, from [tag] (`opt_<surface>_<instance>`): the question `tag` (value: the
 * picked key, or none), each answer `tag.key`, its line `tag__cost.key`, and
 * the missing-answer sentence `tag__error` (a proposed slot) once Next marked it.
 *
 * For a yes/no question, [ChoiceYesNo] is the compact form.
 */
@Immutable
data class ChoiceOption(
    val key: String,
    val label: String,
    /** One line: what this answer gives and what it costs. */
    val cost: String? = null,
    /** This is the default the card names; it is drawn as recommended. */
    val recommended: Boolean = false,
    /** Non-null: the answer is not open here, and this sentence says why. */
    val unavailable: String? = null,
    /** The tag the card gives that sentence, when it names one (a FieldRow of the card); else it is drawn untagged. */
    val unavailableTag: String? = null,
)

@Composable
fun Choice(
    tag: String,
    question: String,
    options: List<ChoiceOption>,
    selected: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** One line under the question, when the question needs it. */
    help: String? = null,
) {
    require(options.map { it.key }.toSet().size == options.size) { "Choice $tag has two options with one key" }
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val mark = rememberStepMark(tag)
    Column(
        modifier = modifier.fillMaxWidth().stepAnswer(tag).testable(tag, selected),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(question, style = type.title, color = t.ink)
        if (help != null) Text(help, style = type.body, color = t.dim)
        if (mark != null) ErrorLine(mark, tag = "${tag}__error")
        Spacer(Modifier.height(2.dp))
        options.forEach { o ->
            OptionCard(tag = tag, option = o, selected = o.key == selected, marked = mark != null, onSelect = onSelect)
        }
    }
}

@Composable
private fun OptionCard(tag: String, option: ChoiceOption, selected: Boolean, marked: Boolean, onSelect: (String) -> Unit) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val enabled = option.unavailable == null
    val border = when {
        selected -> t.brand
        !enabled -> t.hairline
        marked -> t.danger.copy(alpha = 0.55f)
        else -> t.hairlineStrong
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CirisShape.card)
            .background(if (selected) t.sunken else if (enabled) t.raised else t.ground)
            .border(if (selected) 1.5.dp else CirisShape.hairlineWidth, border, CirisShape.card)
            .testableClickable("$tag.${option.key}", option.label, enabled = enabled) { onSelect(option.key) }
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // The same place, empty, so the words of every answer begin on one line.
        if (enabled || selected) Dot(selected = selected, enabled = enabled, modifier = Modifier.padding(top = 2.dp)) else Spacer(Modifier.size(18.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    option.label,
                    style = if (enabled) type.body.copy(fontWeight = FontWeight.SemiBold) else type.body,
                    color = if (enabled) t.ink else t.mute,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (option.recommended) {
                    Text(
                        localizedString("mobile.choice_recommended").uppercase(),
                        style = type.label,
                        color = t.brand,
                    )
                }
            }
            if (option.cost != null) {
                Text(
                    option.cost,
                    style = type.body,
                    color = if (enabled) t.dim else t.mute,
                    modifier = Modifier.testable("${tag}__cost.${option.key}", option.cost),
                )
            }
            if (option.unavailable != null) {
                Text(
                    option.unavailable,
                    style = type.body,
                    color = t.dim,
                    modifier = option.unavailableTag?.let { Modifier.testable(it, option.unavailable) } ?: Modifier,
                )
            }
        }
    }
}

/**
 * A question whose answer THE DEVICE holds (a setting saved at once), with the look of [Choice] and other tags, because
 * it is no value the page keeps (CSD/5: a Choice binds a local). The answer that is held is a line of what the device
 * said ([heldTag], a FieldRow: its text is the answer's label) and no control. Each other answer is an Action
 * ([actTag] of its key) that asks the device to hold it; the mark moves when the device's answer does.
 *
 * [enabled] false takes no press and changes no look: the page says why in its own line. [onHeld] is a press on the
 * held answer (hear a sound again); it is not an act of the card.
 */
@Composable
fun HeldChoice(
    heldTag: String,
    /** The tag of the press that asks for an answer, by its key. */
    actTag: (String) -> String,
    question: String,
    options: List<ChoiceOption>,
    held: String,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
    help: String? = null,
    enabled: Boolean = true,
    onHeld: (() -> Unit)? = null,
) {
    require(options.map { it.key }.toSet().size == options.size) { "HeldChoice $heldTag has two options with one key" }
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(question, style = type.title, color = t.ink)
        if (help != null) Text(help, style = type.body, color = t.dim)
        Spacer(Modifier.height(2.dp))
        options.forEach { o ->
            val isHeld = o.key == held
            val row = Modifier
                .fillMaxWidth()
                .clip(CirisShape.card)
                .background(if (isHeld) t.sunken else t.raised)
                .border(if (isHeld) 1.5.dp else CirisShape.hairlineWidth, if (isHeld) t.brand else t.hairlineStrong, CirisShape.card)
            Row(
                modifier = (
                    if (isHeld) row.testable(heldTag, o.label).then(if (onHeld != null) Modifier.clickable(onClick = onHeld) else Modifier)
                    else row.testableClickable(actTag(o.key), o.label, enabled = enabled) { onPick(o.key) }
                    ).padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Dot(selected = isHeld, enabled = true, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(o.label, style = type.body.copy(fontWeight = FontWeight.SemiBold), color = t.ink)
                    if (o.cost != null) Text(o.cost, style = type.body, color = t.dim)
                }
            }
        }
    }
}

/** The radio mark: a ring, filled when picked. Drawn, so it takes the tokens and nothing else. */
@Composable
private fun Dot(selected: Boolean, enabled: Boolean, modifier: Modifier = Modifier) {
    val t = CirisTheme.tokens
    val ring = when {
        !enabled -> t.hairlineStrong
        selected -> t.brand
        else -> t.mute
    }
    Canvas(modifier.size(18.dp)) {
        val r = size.minDimension / 2
        drawCircle(ring, radius = r - 0.75.dp.toPx(), style = Stroke(width = 1.5.dp.toPx()))
        if (selected) drawCircle(t.brand, radius = r * 0.5f)
    }
}

/**
 * The compact Choice: one yes/no question in a row, its two answers as a
 * switch-like pair at the end. Unlike a switch it can be UNANSWERED ([value]
 * null), which is what a question that "starts unanswered" needs; neither
 * half is lit until the person picks one, unless the caller passes a default.
 *
 * [locked] holds the row at its value and draws [locked]'s sentence under it,
 * for an answer that is decided for this device (L5: shown, with the reason).
 *
 * Tags: the question `tag` (value `yes`, `no` or none), the answers `tag.yes`
 * and `tag.no`, the line `tag__cost.yes`/`.no` is not used here — [detail] is
 * one sentence for the question as a whole — and `tag__error` when marked.
 */
@Composable
fun ChoiceYesNo(
    tag: String,
    question: String,
    value: Boolean?,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    locked: String? = null,
    yesLabel: String = localizedString("mobile.common_yes"),
    noLabel: String = localizedString("mobile.common_no"),
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val mark = rememberStepMark(tag)
    val enabled = locked == null
    Column(
        modifier = modifier.fillMaxWidth().stepAnswer(tag).testable(tag, value?.let { if (it) "yes" else "no" }),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(question, style = type.body.copy(fontWeight = FontWeight.SemiBold), color = t.ink)
                if (detail != null) Text(detail, style = type.body, color = t.dim)
            }
            Row(
                modifier = Modifier
                    .clip(CirisShape.input)
                    .background(t.sunken)
                    .border(
                        CirisShape.hairlineWidth,
                        if (mark != null) t.danger.copy(alpha = 0.55f) else t.hairlineStrong,
                        CirisShape.input,
                    )
                    .padding(3.dp),
            ) {
                Half(noLabel, on = value == false, enabled = enabled, tag = "$tag.no") { onChange(false) }
                Half(yesLabel, on = value == true, enabled = enabled, tag = "$tag.yes") { onChange(true) }
            }
        }
        if (locked != null) Text(locked, style = type.body, color = t.dim)
        if (mark != null) ErrorLine(mark, tag = "${tag}__error")
    }
}

@Composable
private fun Half(label: String, on: Boolean, enabled: Boolean, tag: String, onClick: () -> Unit) {
    val t = CirisTheme.tokens
    val fill = when {
        on && enabled -> t.brand
        on -> t.mute
        else -> t.sunken
    }
    Text(
        label,
        style = CirisTheme.type.body.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal),
        color = if (on) t.onAccent else if (enabled) t.dim else t.mute,
        modifier = Modifier
            .clip(CirisShape.chip)
            .background(fill)
            .testableClickable(tag, label, enabled = enabled) { onClick() }
            .padding(horizontal = 16.dp, vertical = 7.dp),
    )
}
