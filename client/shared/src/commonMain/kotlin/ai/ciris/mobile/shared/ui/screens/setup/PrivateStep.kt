package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.ui.primitives.Choice
import ai.ciris.mobile.shared.ui.primitives.ChoiceOption
import ai.ciris.mobile.shared.ui.primitives.ChoiceYesNo
import ai.ciris.mobile.shared.ui.primitives.Disclosure
import ai.ciris.mobile.shared.viewmodels.LocalCommunityIntent
import ai.ciris.mobile.shared.viewmodels.PrivacyRead
import ai.ciris.mobile.shared.viewmodels.SetupUiState
import ai.ciris.mobile.shared.viewmodels.TraceAnswers
import ai.ciris.mobile.shared.viewmodels.Visibility
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable

/**
 * Step 3, Private: one question, who can find and reach you. Visible is on and recommended (CC 4.5.13; Eric
 * 2026-12-05), and each answer says what it gives and costs. Not asked under 18. Under Advanced: hide when
 * I'm active (the node's own choices and its suggestion), rough location, helping others connect, and the
 * traces question on a build with no agent step.
 */
@Composable
internal fun PrivateStep(s: SetupUiState, env: SetupEnv) {
    val vm = env.vm
    val c = s.changes
    SetupStep(
        s = s, env = env, tag = SetupTags.STEP_PRIVATE,
        eyebrow = localizedString("mobile.setup_private_eyebrow"),
        title = localizedString("mobile.setup_private_title"),
        lead = localizedString(if (s.visibilityOffered) "mobile.setup_private_lead" else "mobile.setup_private_lead_minor"),
        missing = null,
    ) {
        if (s.visibilityOffered) {
            Choice(
                tag = SetupTags.VISIBILITY,
                question = localizedString("mobile.setup_private_question"),
                options = listOf(
                    ChoiceOption(
                        "visible", localizedString("mobile.setup_private_visible"), recommended = true,
                        cost = localizedString("mobile.setup_private_visible_cost"),
                    ),
                    ChoiceOption(
                        "only_added", localizedString("mobile.setup_private_only_added"),
                        cost = localizedString("mobile.setup_private_only_added_cost"),
                    ),
                ),
                selected = if (c.visibility == Visibility.VISIBLE) "visible" else "only_added",
                onSelect = { k -> vm.edit { it.copy(visibility = if (k == "visible") Visibility.VISIBLE else Visibility.NOT_VISIBLE) } },
            )
        }
        Disclosure(tag = SetupTags.PRIVATE_ADVANCED, summary = privateSummary(s)) {
            Shaping(s, env)
            ChoiceYesNo(
                tag = SetupTags.LOCATION,
                question = localizedString("mobile.setup_private_location"),
                value = when (c.privacy.localCommunity) {
                    LocalCommunityIntent.YES -> true
                    LocalCommunityIntent.NO -> false
                    LocalCommunityIntent.UNANSWERED -> null
                },
                onChange = { v ->
                    vm.edit { it.copy(privacy = it.privacy.copy(localCommunity = if (v) LocalCommunityIntent.YES else LocalCommunityIntent.NO)) }
                },
                detail = localizedString("mobile.setup_place_kept_here"),
            )
            val p = s.privacy
            if (p.relayDrawn(s.privacyAdult)) {
                ChoiceYesNo(
                    tag = SetupTags.RELAY,
                    question = localizedString("mobile.setup_privacy_relay_label"),
                    value = !c.privacy.relayOff,
                    onChange = { v -> vm.edit { it.copy(privacy = it.privacy.copy(relayOff = !v)) } },
                    detail = localizedString("mobile.setup_privacy_relay_gives") + " " + localizedString("mobile.setup_privacy_relay_costs"),
                )
            } else if (p.relayFact(s.privacyAdult)) {
                StepNote(localizedString("mobile.setup_privacy_relay_fact"))
            }
            if (s.tracesOnPrivate && s.reads.traceQuestionOffered) TracesQuestions(s, env, onAgent = false)
        }
    }
}

/** "Hide when I'm active": the node's positions for this device, its suggestion marked. Nothing is drawn as an answer the node did not send. */
@Composable
private fun Shaping(s: SetupUiState, env: SetupEnv) {
    val p = s.privacy
    when (p.read) {
        PrivacyRead.IDLE, PrivacyRead.LOADING -> StepNote(localizedString("mobile.setup_privacy_loading"))
        PrivacyRead.FAILED -> Column {
            StepNote(localizedString("mobile.setup_privacy_error"))
            SecondaryLink(localizedString("mobile.common_try_again"), SetupTags.PRIVACY_RETRY) { env.vm.loadPrivacyOptions() }
        }
        PrivacyRead.OK -> {
            val shaping = p.options?.shaping ?: return
            val known = shaping.positions.filter { it in SHAPING_POSITIONS }
            if (known.isEmpty()) return
            Choice(
                tag = SetupTags.SHAPING,
                question = localizedString("mobile.setup_private_shaping"),
                options = known.map { pos ->
                    ChoiceOption(
                        key = pos,
                        label = localizedString("mobile.setup_privacy_${pos}_label"),
                        cost = localizedString("mobile.setup_privacy_${pos}_gives") + " " + localizedString("mobile.setup_privacy_${pos}_costs"),
                        recommended = pos == shaping.defaultPosition,
                    )
                },
                selected = p.shapingPosition,
                onSelect = { k -> env.vm.edit { it.copy(privacy = it.privacy.copy(shapingPick = k)) } },
            )
        }
    }
}

/** The positions this client has words for (`GET /v1/setup/options` `shaping.positions`). */
private val SHAPING_POSITIONS = setOf("off", "offering", "shaped_only")

@Composable
private fun privateSummary(s: SetupUiState): String {
    val pos = s.privacy.shapingPosition?.takeIf { it in SHAPING_POSITIONS }
    val shaping = pos?.let { localizedString("mobile.setup_private_summary_shaping", mapOf("choice" to localizedString("mobile.setup_privacy_${it}_label"))) }
    val place = when (s.changes.privacy.localCommunity) {
        LocalCommunityIntent.YES -> localizedString("mobile.setup_private_summary_location")
        else -> localizedString("mobile.setup_private_summary_no_location")
    }
    return listOfNotNull(shaping, place).joinToString(" · ")
}

/**
 * "Share its traces?" starts unanswered; "be scored" is asked only after a yes. On the agent step, or under
 * Private's Advanced where there is no agent step.
 */
@Composable
internal fun TracesQuestions(s: SetupUiState, env: SetupEnv, onAgent: Boolean) {
    val t = s.changes.traces
    ChoiceYesNo(
        tag = if (onAgent) SetupTags.AGENT_TRACES else SetupTags.PRIVATE_TRACES,
        question = localizedString("mobile.setup_traces_question"),
        value = t.share,
        onChange = { v -> env.vm.edit { it.copy(traces = TraceAnswers(share = v, beScored = if (v) it.traces.beScored else null)) } },
        detail = localizedString("mobile.setup_traces_detail"),
    )
    if (t.share == true) {
        ChoiceYesNo(
            tag = if (onAgent) SetupTags.AGENT_SCORED else SetupTags.PRIVATE_SCORED,
            question = localizedString("mobile.setup_traces_scored"),
            value = t.beScored,
            onChange = { v -> env.vm.edit { it.copy(traces = it.traces.copy(beScored = v)) } },
            detail = localizedString("mobile.setup_traces_scored_detail"),
        )
    }
}
