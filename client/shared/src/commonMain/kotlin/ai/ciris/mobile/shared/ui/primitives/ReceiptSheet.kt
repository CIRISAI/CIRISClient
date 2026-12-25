package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.ceg.DeviceNames
import ai.ciris.mobile.shared.ceg.Envelope
import ai.ciris.mobile.shared.ceg.EnvelopeMember
import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.ceg.unnamedPersonTitle
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.copyToClipboard
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.Tone
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** What the parts of the sheet are called, by the card that names them (CSD-006). */
object ReceiptTags {
    const val TITLE = "txt_receipt_title"
    const val SUPPORT = "txt_receipt_support"
    const val NOT_PROVIDED = "txt_receipt_not_provided"
    const val COPY = "btn_receipt_copy"
}

/**
 * PRIMITIVE 4 · ReceiptSheet, "Details": what one thing is, what can be done with it, and what proves it (CSD-006). One
 * sheet for every record, the same on a phone as on a desktop.
 *
 * From the top: what it is about ([title]); what the person can do; the facts in words, those that came; what the screen
 * adds ([extra]); and "For support" with every value as it came, under its own name, the names of those that didn't, and
 * Copy. A fact that did not come has no line, except one that has to be there ([Fact.Missing]).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReceiptSheet(
    receipt: Receipt,
    /** The person's name, the file's, the group's: what the sheet is about. */
    title: String,
    onDismiss: () -> Unit,
    tag: String = "sheet_receipt",
    /** What the circle is called on this sheet, where "Who can see it" would promise who reads. */
    circleLabel: String? = null,
    /** False where the screen says in its own words with whom it is shared: the circle then stands only under "For support". */
    circleShown: Boolean = true,
    /** What an act above it does, or why one is off: read before the press, so it stands right under the acts. */
    aboutActs: (@Composable () -> Unit)? = null,
    /** More about the same record that a screen reads when the sheet opens (a file's details, CSD-007). */
    extra: (@Composable () -> Unit)? = null,
    /** What else belongs under "For support", by its own name; null is one that was not provided. */
    support: List<Pair<String, String?>> = emptyList(),
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = t.raised,
        contentColor = t.ink,
        shape = CirisShape.sheet,
        tonalElevation = 0.dp,
        dragHandle = null,
    ) {
        // The way out is in the header and only the body scrolls: at the end of the scroll it was below the fold of a phone.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testable(tag, receipt.id)
                // A full-height sheet runs under the status bar; the header must not sit beneath the system's signs.
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(localizedString("mobile.call_path_details"), style = type.label, color = t.mute)
                    Text(
                        title, style = type.title, color = t.ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testable(ReceiptTags.TITLE, title),
                    )
                }
                CirisTextButton(localizedString("mobile.receipt_close"), tag = "btn_receipt_close", onClick = onDismiss)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .testableVerticalScroll(name = tag)
                    .padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (receipt.acts.isNotEmpty()) Acts(receipt)
                aboutActs?.invoke()

                Who(Envelope.subjectKeyIds, receipt.subject, "receipt_subject", not = title)
                Who(Envelope.attestingKeyId, receipt.attester, "receipt_attester", not = title)
                if (circleShown) Circle(receipt.scope, receipt.scopeNote, circleLabel)
                What(receipt)
                receipt.forAgent?.let { Who(ForAgentMember, it, "receipt_for_agent", not = title) }
                extra?.invoke()

                Support(rawOf(receipt) + support)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Acts(receipt: Receipt) {
    val t = CirisTheme.tokens
    var why by remember(receipt.id) { mutableStateOf<String?>(null) }
    // Wraps: a file's acts do not fit one row on a phone.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(vertical = 6.dp),
    ) {
        for (act in receipt.acts) {
            val reason = act.unavailable
            Chip(
                ChipSpec(
                    label = act.label, tag = act.tag, kind = ChipKind.CHOICE,
                    tone = if (reason == null) Tone.BRAND else Tone.DIM,
                    onClick = if (reason == null) act.onAct else ({ why = reason }),
                ),
            )
        }
    }
    why?.let {
        Text(it, style = CirisTheme.type.label, color = t.mute, modifier = Modifier.padding(bottom = 6.dp).testable("receipt_act_unavailable"))
    }
}

/**
 * `for_key_id` — the agent a consent grant is FOR. Not a CC 2.1 envelope
 * member (so not in [Envelope.all]); the grant payload names it (CC 3.3.7).
 */
private val ForAgentMember = EnvelopeMember(
    id = "forKeyId", wire = "for_key_id", ccSection = "3.3.7",
    labelKey = "mobile.receipt_for_agent", glossKey = "mobile.receipt_for_agent",
)

/** Whom a key belongs to, as this device can say it; the key itself is under "For support". */
@Composable
private fun nameOf(key: String): String = when {
    PersonNames.ownOf(key) != null -> localizedString("mobile.chat_you")
    else -> PersonNames.known(key) ?: DeviceNames.of(key) ?: unnamedPersonTitle()
}

/** A fact that is people, by their names. Nothing where it only says again what the sheet is called. */
@Composable
private fun Who(member: EnvelopeMember, fact: Fact, tag: String, not: String) {
    when (fact) {
        is Fact.Wire -> {
            val said = fact.says ?: fact.value.split(",").map { it.trim() }.filter { it.isNotEmpty() }.map { nameOf(it) }.distinct().joinToString(", ")
            // A record about somebody nobody here can name says so by its title already.
            if (said.isNotBlank() && said != not && !(tag == "receipt_subject" && said == unnamedPersonTitle())) {
                FieldRow(label = localizedString(member.labelKey), value = said, tag = tag, gloss = fact.gloss)
            }
        }
        Fact.Missing -> FieldRow(label = localizedString(member.labelKey), value = localizedString("mobile.receipt_missing"), tone = Tone.DANGER, tag = tag)
        is Fact.ByRule, Fact.NotSent, is Fact.InOurWords -> Unit
    }
}

/** What it is, in words: the family's own label, or the app's line about it. A family without words is under "For support" alone. */
@Composable
private fun What(receipt: Receipt) {
    val label = localizedString(Envelope.dimension.labelKey)
    when (val fact = receipt.dimensionValue) {
        is Fact.Wire, is Fact.ByRule -> receipt.dimension.labelKey?.let {
            FieldRow(label = label, value = localizedString(it), tag = "receipt_dimension", gloss = receipt.dimension.glossKey?.let { g -> localizedString(g) })
        }
        is Fact.InOurWords -> FieldRow(label = label, value = fact.words, tag = "receipt_dimension")
        Fact.Missing -> FieldRow(label = label, value = localizedString("mobile.receipt_missing"), tone = Tone.DANGER, tag = "receipt_dimension")
        Fact.NotSent -> Unit
    }
}

@Composable
private fun Circle(fact: Fact, note: String?, says: String?) {
    val wire = when (fact) { is Fact.Wire -> fact.value; is Fact.ByRule -> fact.value; Fact.NotSent, Fact.Missing, is Fact.InOurWords -> null } ?: return
    val sent = circleSent(wire)
    val name = sent?.let { localizedString(it.second) } ?: wire
    val circle = sent?.first
    FieldRow(
        label = says ?: localizedString(Envelope.cohortScope.labelKey), tag = "receipt_scope", value = name, gloss = note,
        input = if (circle == null) null else ({ ScopePill(circle, name = name) }),
    )
}

/** Every fact by its own name, as it came; null for one that did not come. */
@Composable
private fun rawOf(receipt: Receipt): List<Pair<String, String?>> {
    @Composable
    fun raw(member: EnvelopeMember, fact: Fact): Pair<String, String?> = member.wire to when (fact) {
        is Fact.Wire -> fact.value
        is Fact.ByRule -> fact.value + " · " + localizedString("ceg.envelope.by_rule", "cc", fact.ccRef)
        Fact.NotSent, Fact.Missing, is Fact.InOurWords -> null
    }
    return listOfNotNull(
        raw(Envelope.subjectKeyIds, receipt.subject), raw(Envelope.attestingKeyId, receipt.attester), raw(Envelope.cohortScope, receipt.scope),
        raw(Envelope.dimension, receipt.dimensionValue), raw(Envelope.consentScope, receipt.rule), receipt.forAgent?.let { raw(ForAgentMember, it) },
    )
}

/** For whoever wants to check: the values as they came, whole, and in one line the names of those that didn't. */
@Composable
private fun Support(all: List<Pair<String, String?>>) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val sent = all.mapNotNull { (name, value) -> value?.takeIf { it.isNotBlank() }?.let { name to it } }
    val absent = all.filter { it.second.isNullOrBlank() }.map { it.first }
    val notProvided = if (absent.isEmpty()) null else localizedString("mobile.receipt_not_provided", "names", absent.joinToString(", "))
    val text = (sent.map { "${it.first}: ${it.second}" } + listOfNotNull(notProvided)).joinToString("\n")
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        Text(localizedString("mobile.chat_for_support"), style = type.body, color = t.dim, modifier = Modifier.weight(1f).testable(ReceiptTags.SUPPORT, text))
        CirisTextButton(localizedString("mobile.common_copy"), tag = ReceiptTags.COPY, onClick = { copyToClipboard(text) })
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((name, value) in sent) Column {
            Text(name, style = type.signed, color = t.mute)
            Text(value, style = type.signed, color = t.ink)
        }
        if (notProvided != null) Text(notProvided, style = type.signed, color = t.dim, modifier = Modifier.testable(ReceiptTags.NOT_PROVIDED, notProvided))
    }
}
