package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.approvals.ClaimAnchor
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.OwnClaimRefusal
import ai.ciris.mobile.shared.models.OwnedNodeClaim
import ai.ciris.mobile.shared.platform.ClaimPinFile
import ai.ciris.mobile.shared.ui.primitives.ApplyStatus
import ai.ciris.mobile.shared.viewmodels.ANALYSIS_EDITION_UNKNOWN
import ai.ciris.mobile.shared.viewmodels.ANALYSIS_NOT_GRANTED
import ai.ciris.mobile.shared.viewmodels.ANCHOR_STILL_PENDING
import ai.ciris.mobile.shared.viewmodels.ApplyItem
import ai.ciris.mobile.shared.viewmodels.ItemOutcome
import ai.ciris.mobile.shared.viewmodels.SetupApplyRunner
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
    is ItemOutcome.Refused -> ApplyStatus.Failed(agentReason(item, s) ?: linkReason(item, o.reasonId) ?: claimReason(item, o.reasonId) ?: heldReason(item, o) ?: sessionReason(item, o.reasonId) ?: anchorReason(item, o.reasonId) ?: known(o.reasonId) ?: localizedString("mobile.setup_apply_refused"))
    is ItemOutcome.Failed -> ApplyStatus.Failed(
        agentReason(item, s) ?: claimReason(item, o.reasonId) ?: known(o.reasonId)
            // A reason is an answer: with no sentence for it, the line does not say that none came back.
            ?: localizedString(if (o.reasonId == null) "mobile.setup_apply_no_answer" else "mobile.setup_apply_refused")
    )
}

/**
 * The link's refusal in its own words (CIRISClient#436): never the shared `auth.*` entry for the same id, which is
 * written for any act (`auth.owner_gate.not_owner` there does not say that the sign-in was not linked).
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

/** A name whose key this device holds and cannot claim with: which fact decided it, and what to do (`heldKeyVerdict`). */
@Composable
private fun heldReason(item: ApplyItem, o: ItemOutcome.Refused): String? =
    if (item == ApplyItem.IDENTITY && o.reasonId == SetupViewModel.ALIAS_HELD) known(o.detailId) else null

/** A claim refusal in this device's own words (CIRISClient#642): the shared `claim.*` sentences speak of another device. */
@Composable
private fun claimReason(item: ApplyItem, id: String?): String? =
    if (item == ApplyItem.CLAIM) OwnClaimRefusal.key(id)?.let { localizedString(it) } else null

/** A sign-in the device turned away for its name or password: the sign-in page's own sentence for it. */
@Composable
private fun sessionReason(item: ApplyItem, id: String?): String? =
    if (item == ApplyItem.OWNER_SESSION && id == "auth.login.invalid_credentials") localizedString("mobile.login_error_invalid_credentials") else null

/** Why the AI assistant turned the base link's approval down, in the claim page's words for the same four reasons. */
@Composable
private fun anchorReason(item: ApplyItem, id: String?): String? =
    if (item == ApplyItem.ANCHOR) ClaimAnchor.reasonKey(id)?.let { localizedString(it) } else null

/**
 * The key for an id the APP made, for an outcome it determined itself. The bundle has no server text to fall back on
 * for these, so each one is here or in the bundle under its id: ApplyOwnReasonsTest fails on one that is in neither.
 */
internal fun ownReasonKey(id: String?): String? = when (id) {
    SetupViewModel.NO_OWNER_SESSION -> "mobile.setup_step_reason_no_session"
    SetupViewModel.STEP_TIMED_OUT -> "mobile.setup_step_reason_timed_out"
    SetupViewModel.CLAIM_SETTLE_TIMEOUT -> "mobile.setup_claim_timed_out"
    SetupViewModel.CLAIM_NOT_KNOWN -> "mobile.setup_claim_not_known_still"
    ClaimPinFile.PIN_FILE_ABSENT -> "mobile.setup_claim_pin_file_absent"
    // The device answered the claim and named no owner's role.
    SetupApplyRunner.CLAIM_NOT_CONFIRMED -> "mobile.setup_apply_refused"
    SetupApplyRunner.CLAIM_WAITS -> "mobile.setup_claim_waits"
    SetupApplyRunner.JOIN_NO_CONTACT -> "mobile.setup_missing_contact"
    ANCHOR_STILL_PENDING -> "mobile.setup_step_anchor_still_pending"
    // The edition read got no answer, so nothing was sent.
    ANALYSIS_EDITION_UNKNOWN -> "mobile.setup_apply_no_answer"
    // The write got no answer, and the device, read back, doesn't have it.
    SetupApplyRunner.DID_NOT_HAPPEN, ANALYSIS_NOT_GRANTED -> "mobile.setup_apply_did_not_happen"
    else -> OwnedNodeClaim.messageKey(id)
}

/** The sentence for a reason id, the app's own or the bundle's, else null (an unknown id is never drawn raw). */
@Composable
private fun known(id: String?): String? {
    if (id.isNullOrBlank()) return null
    ownReasonKey(id)?.let { return localizedString(it) }
    for (k in listOf(id, "mobile.$id", "mobile.${id.replace('.', '_')}")) {
        val v = localizedString(k)
        if (v != k && v.isNotBlank()) return v
    }
    return null
}
