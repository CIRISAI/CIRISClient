package ai.ciris.mobile.shared.ui.primitives

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import ai.ciris.mobile.shared.ceg.Envelope
import ai.ciris.mobile.shared.ceg.EnvelopeMember
import ai.ciris.mobile.shared.ceg.shortKey
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.Tone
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * PRIMITIVE 4 · ReceiptSheet — the five facts, generic over any claim. Built
 * once. Long-press on any ItemRow, or its hamburger, opens this; the same
 * five facts and the same acts on a phone as on a desktop, never a reduced set.
 *
 * Each row is a [FieldRow] with the plain label from the envelope member's
 * localization key and the protocol field name under it in mono. A
 * [Fact.NotSent] renders "This was not provided." in the error tone —
 * deliberately not the empty treatment: an absent fact is a fact about the
 * node, and a person should see it as such.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ReceiptSheet(
    receipt: Receipt,
    onDismiss: () -> Unit,
    tag: String = "sheet_receipt",
    /**
     * More about the same claim, drawn under the acts inside the sheet's scroll: what a
     * screen reads when the receipt opens (a file's details, CSD-007) or a standing line
     * about its acts (why a note's Edit is off, CSD-008). The five facts stay as they are.
     */
    extra: (@Composable () -> Unit)? = null,
    /**
     * "Where the bytes are", drawn by the screen in place of [Receipt.holders]: for a claim whose
     * holders are a read of their own (a file's custody, CSD-007), so the row can say loading, a
     * refusal or a failed read instead of "not provided" for an answer nobody asked for.
     */
    holders: (@Composable () -> Unit)? = null,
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
        // THE WAY OUT IS IN THE HEADER, AND ONLY THE BODY SCROLLS. Close used
        // to sit at the end of the sheet's own scroll: on a phone-height
        // Android emulator it was below the fold, and that scroll was a plain
        // verticalScroll automation could not drive, so /scroll moved the list
        // BEHIND the sheet and /click btn_receipt_close answered 404 "composed
        // but off screen" (matrix run 36752849889, CSD-005/006). A person on a
        // small phone had the same problem with a thumb.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testable(tag, receipt.id)
                // A full-height sheet runs under the status bar; the header
                // (and Close in it) must not sit beneath the system icons.
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Glyph(GlyphName.RECEIPT, tint = t.brand, size = 18.dp)
                Text(
                    localizedString("mobile.receipt_title"), style = type.title, color = t.ink,
                    modifier = Modifier.weight(1f),
                )
                CirisTextButton(localizedString("mobile.receipt_close"), tag = "btn_receipt_close", onClick = onDismiss)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .testableVerticalScroll(name = tag)
                    .padding(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                FactRow(Envelope.subjectKeyIds, receipt.subject, "receipt_subject", keyish = true)
                FactRow(Envelope.attestingKeyId, receipt.attester, "receipt_attester", keyish = true)
                ScopeRow(receipt.scope, receipt.scopeNote)
                FactRow(Envelope.dimension, receipt.dimensionValue, "receipt_dimension", keyish = false)
                FactRow(Envelope.consentScope, receipt.rule, "receipt_rule", keyish = false, divider = receipt.forAgent != null)
                receipt.forAgent?.let { FactRow(ForAgentMember, it, "receipt_for_agent", keyish = true, divider = false) }

                Spacer(Modifier.height(10.dp))
                if (holders != null) holders() else FieldRow(
                    label = localizedString("mobile.receipt_holders"),
                    value = receipt.holders?.let { localizedString("mobile.receipt_holders_count", "count", it.toString()) }
                        ?: localizedString("ceg.envelope.not_sent"),
                    tone = if (receipt.holders == null) Tone.DANGER else Tone.INK,
                    mono = receipt.holders != null,
                    tag = "receipt_holders",
                )
                val notes = receipt.notes
                FieldRow(
                    label = localizedString("mobile.receipt_notes"),
                    value = when {
                        notes == null -> localizedString("ceg.envelope.not_sent")
                        notes.isEmpty() -> localizedString("mobile.receipt_notes_none")
                        else -> notes.joinToString("\n") { "${it.by}: ${it.text}" }
                    },
                    tone = if (notes == null) Tone.DANGER else if (notes.isEmpty()) Tone.DIM else Tone.INK,
                    tag = "receipt_notes",
                    divider = receipt.acts.isNotEmpty(),
                )
                if (receipt.acts.isNotEmpty()) {
                    Text(
                        localizedString("mobile.receipt_acts").uppercase(),
                        style = type.label, color = t.mute,
                        modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
                    )
                    var why by androidx.compose.runtime.remember(receipt.id) { androidx.compose.runtime.mutableStateOf<String?>(null) }
                    // Wraps: a file's acts (open, where, rename, move, withdraw,
                    // the moderation acts) do not fit one row on a phone.
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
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
                        Text(it, style = type.label, color = t.mute,
                            modifier = Modifier.padding(top = 6.dp).testable("receipt_act_unavailable"))
                    }
                }
                if (extra != null) {
                    Spacer(Modifier.height(10.dp))
                    extra()
                }
            }
        }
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

@Composable
private fun FactRow(member: EnvelopeMember, fact: Fact, tag: String, keyish: Boolean, divider: Boolean = true) {
    when (fact) {
        is Fact.Wire -> FieldRow(
            label = localizedString(member.labelKey), protocol = member.wire,
            value = if (keyish) shortKey(fact.value) else fact.value, mono = true, tag = tag, divider = divider,
            gloss = fact.gloss,
        )
        is Fact.ByRule -> FieldRow(
            label = localizedString(member.labelKey), protocol = member.wire,
            value = if (keyish) shortKey(fact.value) else fact.value, mono = true, tag = tag, divider = divider,
            gloss = localizedString("ceg.envelope.by_rule", "cc", fact.ccRef),
        )
        Fact.NotSent -> FieldRow(
            label = localizedString(member.labelKey), protocol = member.wire,
            value = localizedString("ceg.envelope.not_sent"), tone = Tone.DANGER, tag = tag, divider = divider,
        )
        is Fact.InOurWords -> {
            val notSent = localizedString("ceg.envelope.not_sent")
            FieldRow(
                label = localizedString(member.labelKey), protocol = member.wire,
                // The row's tag says both lines, as the row does.
                modifier = Modifier.testable(tag, "$notSent ${fact.words}"),
                value = notSent, tone = Tone.DANGER, gloss = fact.words, divider = divider,
            )
        }
    }
}

@Composable
private fun ScopeRow(fact: Fact, note: String?) {
    val member = Envelope.cohortScope
    val wire = when (fact) { is Fact.Wire -> fact.value; is Fact.ByRule -> fact.value; Fact.NotSent, is Fact.InOurWords -> null }
    val sent = wire?.let { circleSent(it) }
    if (sent != null) {
        val (circle, nameKey) = sent
        val name = localizedString(nameKey)
        val pill: (@Composable () -> Unit)? = if (circle == null) null else ({ ScopePill(circle, name = name) })
        FieldRow(
            label = localizedString(member.labelKey), protocol = member.wire, tag = "receipt_scope", value = name,
            gloss = listOfNotNull(
                (fact as? Fact.ByRule)?.let { localizedString("ceg.envelope.by_rule", "cc", it.ccRef) },
                note,
            ).joinToString(" ").ifBlank { null },
            input = pill,
        )
    } else {
        FactRow(member, fact, "receipt_scope", keyish = false)
    }
}
