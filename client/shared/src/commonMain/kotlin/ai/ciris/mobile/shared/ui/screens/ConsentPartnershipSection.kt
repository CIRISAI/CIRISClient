package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.AgentRead
import ai.ciris.mobile.shared.models.PartnershipOptionsDto
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.CardShell
import ai.ciris.mobile.shared.ui.primitives.FieldRow
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.Tone
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** The tags this section draws: the contract CSD-054 §7 names. */
object PartnershipTags {
    const val SECTION = "partnership_section"
    const val OPTIONS = "partnership_options"
    const val COVERS = "txt_consent_covers"
    const val MAY_ADD = "txt_consent_may_add"
    const val OPTIONS_REVOCATION = "partnership_options_revocation"
    const val UNSIGNED = "partnership_unsigned"
}

/**
 * WHAT PARTNERING WITH THIS AI ASSISTANT MEANS, on the Consent card (CSD-054 §7): what it covers, how it ends, and that
 * nobody signs it. Being a partner is the person's own choice; who else asked is nobody's to read here.
 *
 * No row carries a receipt: nothing here is signed (CIRISServer#423), and the hamburger is only for a signed claim.
 */
@Composable
fun ConsentPartnershipSection(options: AgentRead<PartnershipOptionsDto>?, modifier: Modifier = Modifier) {
    val t = CirisTheme.tokens
    Column(modifier = modifier.fillMaxWidth().testable(PartnershipTags.SECTION)) {
        CardShell(tag = PartnershipTags.OPTIONS) {
            Text(localizedString("partnership_queue.title"), style = CirisTheme.type.title, color = t.ink)
            Column(Modifier.fillMaxWidth().testable("state_consent_options", optionsState(options))) {
                when (options) {
                    null -> StateBlock(ListState.Loading, tag = "partnership_options_loading", inline = true)
                    is AgentRead.Ok -> {
                        val o = options.value
                        FieldRow(
                            label = localizedString("partnership_queue.always_covers"),
                            value = o.requiredCategories.joinToString(" · ").ifBlank { localizedString("partnership_queue.categories_none") },
                            tag = PartnershipTags.COVERS,
                        )
                        FieldRow(
                            label = localizedString("partnership_queue.may_add"),
                            value = o.optionalCategories.joinToString(" · ").ifBlank { localizedString("partnership_queue.categories_none") },
                            tag = PartnershipTags.MAY_ADD,
                        )
                        o.revocation?.let {
                            FieldRow(
                                label = localizedString("partnership_queue.ending"),
                                value = it,
                                gloss = localizedString("partnership_queue.ending_here"),
                                tag = PartnershipTags.OPTIONS_REVOCATION,
                            )
                        }
                    }
                    AgentRead.AdminOnly -> Unit // /options is open to everyone signed in; a 403 here says nothing to draw
                    is AgentRead.Failed -> ReadFailureBlock(
                        failure = options.failure,
                        tagPrefix = "partnership_options",
                        refusedTag = "state_consent_options__refused",
                        notOnThisNode = localizedString("partnership_queue.not_on_this_node"),
                        inline = true,
                    )
                }
            }
            FieldRow(
                label = localizedString("partnership_queue.signed_by_label"),
                value = localizedString("partnership_queue.signed_by_nobody"),
                tone = Tone.DIM,
                tag = PartnershipTags.UNSIGNED,
                divider = false,
            )
        }
    }
}

/** The options read's state, as CSD-054 names it. */
private fun optionsState(options: AgentRead<PartnershipOptionsDto>?): String = when (options) {
    null -> "loading"
    AgentRead.AdminOnly -> "refused"
    is AgentRead.Failed -> options.failure.stateWord()
    is AgentRead.Ok -> "populated"
}
