package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.ClaimPinFile
import ai.ciris.mobile.shared.ui.primitives.ApplyStatus
import ai.ciris.mobile.shared.viewmodels.ApplyItem
import ai.ciris.mobile.shared.viewmodels.ItemOutcome
import ai.ciris.mobile.shared.viewmodels.SetupCompletePhase
import ai.ciris.mobile.shared.viewmodels.SetupUiState
import ai.ciris.mobile.shared.viewmodels.SetupViewModel
import androidx.compose.runtime.Composable

/** The key an Apply item goes by in `row_setup_apply.<key>`. */
internal val ApplyItem.key: String get() = name.lowercase()

/** What one Apply item does, in the person's words. */
@Composable
internal fun applyLabel(item: ApplyItem, s: SetupUiState): String = localizedString(
    when (item) {
        ApplyItem.IDENTITY -> if (s.changes.effectiveHardware.importDir != null) "mobile.setup_apply_identity_load" else "mobile.setup_apply_identity"
        ApplyItem.JOIN -> "mobile.setup_apply_join"
        ApplyItem.CLAIM -> "mobile.setup_apply_claim"
        ApplyItem.OWNER_SESSION -> "mobile.setup_apply_session"
        ApplyItem.SIGN_IN_LINK ->
            if (s.changes.signIn is ai.ciris.mobile.shared.viewmodels.SignInChoice.Local) "mobile.setup_apply_owner_password" else "mobile.setup_apply_link"
        ApplyItem.AGE -> "mobile.setup_apply_age"
        ApplyItem.VISIBILITY -> "mobile.setup_apply_visibility"
        ApplyItem.PRIVACY -> "mobile.setup_apply_privacy"
        ApplyItem.SCORING -> "mobile.setup_apply_scoring"
        ApplyItem.TRACES -> "mobile.setup_apply_traces"
        ApplyItem.AGENT_SETUP -> if (s.changes.agent.wantsAssistant == true) "mobile.setup_apply_agent" else "mobile.setup_apply_agent_plain"
        ApplyItem.ANCHOR -> "mobile.setup_apply_anchor"
    }
)

/** Where one item stands, for its line. Only a node's confirmation is drawn as done (#365). */
@Composable
internal fun applyStatus(item: ApplyItem, o: ItemOutcome, s: SetupUiState): ApplyStatus = when (o) {
    ItemOutcome.Waiting -> ApplyStatus.Waiting
    is ItemOutcome.Working -> ApplyStatus.Working
    is ItemOutcome.Done -> ApplyStatus.Done
    is ItemOutcome.Skipped -> ApplyStatus.Skipped(localizedString("mobile.setup_apply_skipped_no_agent"))
    is ItemOutcome.NotServed -> ApplyStatus.Skipped(localizedString("mobile.setup_apply_not_served"))
    is ItemOutcome.Refused -> ApplyStatus.Failed(agentReason(item, s) ?: linkReason(item, o.reasonId) ?: known(o.reasonId) ?: localizedString("mobile.setup_apply_refused"))
    is ItemOutcome.Failed -> ApplyStatus.Failed(agentReason(item, s) ?: failedReason(o.reasonId))
}

/**
 * The link's refusal in its own words (CIRISClient#436): never the node's `auth.*` entry for the same id, which is
 * written for another surface (`auth.owner_gate.not_owner` there is about contacts and chat).
 */
@Composable
private fun linkReason(item: ApplyItem, id: String?): String? {
    if (item != ApplyItem.SIGN_IN_LINK) return null
    val key = ai.ciris.mobile.shared.auth.OwnerLinkRefusal.key(id) ?: return localizedString("mobile.signin_link_refused")
    return localizedString(key)
}

/** The agent's own outcome, said plainly, when the item is its setup. */
@Composable
private fun agentReason(item: ApplyItem, s: SetupUiState): String? {
    if (item != ApplyItem.AGENT_SETUP) return null
    val key = when (s.apply.completion.phase) {
        SetupCompletePhase.HELD -> "mobile.setup_complete_held"
        SetupCompletePhase.NODE_UNCLAIMED -> "mobile.setup_complete_needs_owner"
        SetupCompletePhase.STOPPED_BY_OWNER -> "mobile.setup_complete_stopped"
        SetupCompletePhase.UNAVAILABLE -> "mobile.setup_complete_no_node"
        SetupCompletePhase.WAITING_STOPPED -> "mobile.setup_complete_waiting_stopped"
        SetupCompletePhase.NOT_KNOWN -> "mobile.setup_complete_not_known"
        SetupCompletePhase.FAILED -> "mobile.setup_complete_failed"
        else -> return null
    }
    return localizedString(key)
}

@Composable
private fun failedReason(id: String?): String = when (id) {
    SetupViewModel.NO_OWNER_SESSION -> localizedString("mobile.setup_step_reason_no_session")
    SetupViewModel.STEP_TIMED_OUT -> localizedString("mobile.setup_step_reason_timed_out")
    SetupViewModel.CLAIM_SETTLE_TIMEOUT -> localizedString("mobile.setup_claim_timed_out")
    SetupViewModel.CLAIM_NOT_KNOWN -> localizedString("mobile.setup_claim_not_known_still")
    ClaimPinFile.PIN_FILE_ABSENT -> localizedString("mobile.setup_claim_pin_file_absent")
    else -> known(id) ?: localizedString("mobile.setup_apply_no_answer")
}

/** A reason id the bundle has a sentence for, else null (an unknown id is never drawn raw). */
@Composable
private fun known(id: String?): String? {
    if (id.isNullOrBlank()) return null
    for (k in listOf(id, "mobile.$id", "mobile.${id.replace('.', '_')}")) {
        val v = localizedString(k)
        if (v != k && v.isNotBlank()) return v
    }
    return null
}
