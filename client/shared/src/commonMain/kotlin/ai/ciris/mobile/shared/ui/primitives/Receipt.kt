package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.ceg.Dimension
import ai.ciris.mobile.shared.ui.nav.CohortScope
import androidx.compose.runtime.Immutable

/**
 * WHAT PROVES A RECORD, in the five facts that travel with it (CSD-006).
 *
 * | a person's words       | envelope member     |
 * |------------------------|---------------------|
 * | Who it is about        | `subject_key_ids`   |
 * | Who sent it            | `attesting_key_id`  |
 * | Who can see it         | `cohort_scope`      |
 * | What it is             | `dimension`         |
 * | The rule it follows    | `consent:scope`     |
 *
 * A fact was SENT ([Fact.Wire]); or the constitution FIXES it for this kind of record, so it is true without being sent
 * ([Fact.ByRule], with the section); or it was not sent ([Fact.NotSent], and [Fact.InOurWords] where the app has a line of
 * its own); or it was not sent and HAS to be there ([Fact.Missing]). Never a guess. The sheet says in words what it can;
 * every value as it came, and the name of every one that did not come, stand under "For support".
 */
sealed interface Fact {
    /**
     * Sent by the node. [gloss] says what the value IS when the plain label
     * alone would mislead (a contact grant's attester is the person who
     * consented, not the node that relays it). [says] is the value in a person's words, where whoever builds the receipt
     * knows them better than the names this device holds for a key (the member of a private room).
     */
    data class Wire(val value: String, val gloss: String? = null, val says: String? = null) : Fact
    data class ByRule(val value: String, val ccRef: String) : Fact
    /** Not sent, and nothing follows from that: no line of its own, named once under "For support". */
    data object NotSent : Fact

    /** Not sent although a record of this kind can't be without it (nobody signed a signed record): said on its own line, in red. */
    data object Missing : Fact

    /** Not sent either. [words] are this app's own about the record, and are never drawn as a value that was sent. */
    data class InOurWords(val words: String) : Fact
}

@Immutable
data class ReceiptAct(
    val label: String,
    val tag: String,
    /**
     * Why this act cannot be taken yet, when it exists in the model but not on
     * any node (e.g. a file takedown waiting on CIRISPersist#1160). The chip is
     * drawn dim and tapping it says why; it never acts.
     */
    val unavailable: String? = null,
    val onAct: () -> Unit = {},
)

@Immutable
data class Receipt(
    /** What the tags hang off: `btn_receipt_<id>`, `btn_receipt_act_<id>`. */
    val id: String,
    val subject: Fact,
    val attester: Fact,
    /** A wire `cohort_scope`, named by [circleSent]. */
    val scope: Fact,
    val dimension: Dimension,
    /** The bound wire dimension, e.g. `consent:replication:v1`. */
    val dimensionValue: Fact,
    val rule: Fact,
    /**
     * Which of MY agents the claim is for (`for_key_id`). Not one of the five —
     * most records have no such member, and for them this is null and the row
     * is not drawn. When non-null it renders like any other fact.
     */
    val forAgent: Fact? = null,
    val acts: List<ReceiptAct> = emptyList(),
    /** One sentence the sheet adds under the scope row when the honest answer surprises. */
    val scopeNote: String? = null,
) {
    /** How many of the five facts came off the wire. */
    val wireFacts: Int get() = listOf(subject, attester, scope, dimensionValue, rule).count { it is Fact.Wire }
}

/**
 * The circle a record was sent at, by the bundle key of its name, with the pill it wears (CSD-006). It names what the node
 * sent: `community` and `affiliations` are two circles, though they share a place in the app's own list of circles
 * ([ai.ciris.mobile.shared.ceg.cohortScopeOf]). `species` and `biosphere` have no circle of their own and are said in words,
 * without a pill (CIRISConstitution#292). Null for any other token: that is drawn as it was sent.
 */
fun circleSent(wire: String): Pair<CohortScope?, String>? = when (wire.trim().lowercase()) {
    "self" -> CohortScope.AGENT to "nav.circle.agent"
    "family" -> CohortScope.FAMILY to "nav.circle.family"
    "community" -> CohortScope.GLOBAL_COMMUNITIES to "nav.surface.community_chats"
    "affiliations" -> CohortScope.GLOBAL_COMMUNITIES to "nav.surface.layer_affiliations"
    "federation" -> CohortScope.GLOBAL_COMMONS to "nav.circle.global_commons"
    "species" -> null to "mobile.claim_node_cohort_species"
    "biosphere" -> null to "mobile.claim_node_cohort_biosphere"
    else -> null
}
