package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.components.AnchorDigestReveal
import ai.ciris.mobile.shared.ui.primitives.ApplyLine
import ai.ciris.mobile.shared.ui.primitives.ApplyStatus
import ai.ciris.mobile.shared.ui.primitives.CardShell
import ai.ciris.mobile.shared.ui.primitives.CirisButton
import ai.ciris.mobile.shared.ui.primitives.ReviewLine
import ai.ciris.mobile.shared.ui.screens.AddDeviceProgressBlock
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.AgeAnswer
import ai.ciris.mobile.shared.viewmodels.ApplyItem
import ai.ciris.mobile.shared.viewmodels.ApplyPhase
import ai.ciris.mobile.shared.viewmodels.ApplyState
import ai.ciris.mobile.shared.viewmodels.IdentityPath
import ai.ciris.mobile.shared.viewmodels.ItemOutcome
import ai.ciris.mobile.shared.viewmodels.LlmMode
import ai.ciris.mobile.shared.viewmodels.FREE_TOOL_TITLES
import ai.ciris.mobile.shared.viewmodels.LocalCommunityIntent
import ai.ciris.mobile.shared.viewmodels.placeKeptHere
import ai.ciris.mobile.shared.viewmodels.SETUP_LLM_PROVIDERS
import ai.ciris.mobile.shared.viewmodels.SetupUiState
import ai.ciris.mobile.shared.viewmodels.SignInChoice
import ai.ciris.mobile.shared.viewmodels.Visibility
import ai.ciris.mobile.shared.viewmodels.WizardStep
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Step 5, Review and apply. One line per answer with Change; the hardware controls when the box on Secure
 * was ticked; then Apply, the one press that writes to the node. While it runs, one line per item, each
 * with the outcome the node gave, and Try again on a failed one. Nothing moves on a timer: the app opens on
 * the node's answer ([ApplyPhase.FINISHED]).
 */
@Composable
internal fun ReviewStep(s: SetupUiState, env: SetupEnv) {
    if (s.apply.phase == ApplyPhase.NOT_STARTED) Review(s, env) else Applying(s, env)
}

@Composable
private fun Review(s: SetupUiState, env: SetupEnv) {
    SetupStep(
        s = s, env = env, tag = SetupTags.STEP_REVIEW,
        eyebrow = localizedString("mobile.setup_review_eyebrow"),
        title = localizedString("mobile.setup_review_title"),
        lead = localizedString("mobile.setup_review_lead"),
        missing = null,
        hero = true,
        nextLabel = localizedString("mobile.setup_review_apply"),
        onNext = { env.vm.apply(env.claimPin, env.nodeCode) },
    ) {
        Column { ReviewLines(s, env) }
        if (s.changes.path == IdentityPath.OWNER) {
            val line = localizedString("mobile.setup_review_owner_unchanged")
            StepNote(line, Modifier.testable(SetupTags.UNCHANGED, line))
        }
        if (s.hardwareControlsShown) HardwareControls(s, env)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(localizedString("mobile.setup_review_what_happens"), style = CirisTheme.type.title, color = CirisTheme.tokens.ink)
            StepNote(localizedString("mobile.setup_review_what_happens_lead"))
            Column {
                s.applyPreview.forEach { item ->
                    ApplyLine(SetupTags.APPLY, item.key, applyLabel(item, s), ApplyStatus.Waiting, onRetry = null)
                    // The press below signs it, so what it makes, who gets it and whether it goes away again is said here (CC 4.5.13).
                    if (item == ApplyItem.IDENTITY) {
                        val facts = localizedString("mobile.setup_review_mint_impact")
                        StepNote(facts, Modifier.padding(start = 34.dp, bottom = 10.dp).testable(SetupTags.MINT_IMPACT, facts))
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewLines(s: SetupUiState, env: SetupEnv) {
    val c = s.changes
    val go = { step: WizardStep -> { env.vm.goTo(step) } }
    val lines = buildList<Triple<String, Pair<String, String>, WizardStep>> {
        if (c.path == IdentityPath.OWNER) {
            // Only the assistant's own lines, below.
        } else if (c.path == IdentityPath.EXISTING) {
            add(Triple("join", localizedString("mobile.setup_review_join") to localizedString("mobile.setup_review_join_value"), WizardStep.YOU))
        } else {
            add(Triple("name", localizedString("mobile.setup_you_name") to c.name.trim(), WizardStep.YOU))
            add(Triple("sign_in", localizedString("mobile.setup_review_sign_in") to signInValue(c.signIn), WizardStep.YOU))
            add(Triple("age", localizedString("mobile.setup_review_age") to ageValue(c.age), WizardStep.YOU))
        }
        if (c.path != IdentityPath.OWNER) add(
            Triple(
                "require_sign_in",
                localizedString("mobile.signin_lock_title") to localizedString(if (s.requireSignInEveryTime) "mobile.setup_review_every_time" else "mobile.setup_review_once"),
                WizardStep.SECURE,
            )
        )
        if (c.deviceName.isNotBlank()) add(Triple("device_name", localizedString("mobile.setup_secure_device_name") to c.deviceName.trim(), WizardStep.SECURE))
        if (c.useHardwareOrStoredIdentity) add(Triple("hardware", localizedString("mobile.setup_review_hardware") to localizedString("mobile.setup_review_hardware_value"), WizardStep.SECURE))
        if (c.path != IdentityPath.OWNER) add(
            Triple(
                "visibility",
                localizedString("mobile.setup_review_visibility") to localizedString(
                    if (c.visibility == Visibility.VISIBLE) "mobile.setup_private_visible" else "mobile.setup_private_only_added"
                ),
                WizardStep.PRIVATE,
            )
        )
        if (c.path != IdentityPath.OWNER) {
            add(Triple("place", localizedString("mobile.setup_review_place") to placeValue(s), WizardStep.PRIVATE))
            add(Triple("share_place", localizedString("mobile.setup_review_share_place") to sharePlaceValue(c.privacy.localCommunity), WizardStep.PRIVATE))
        }
        if (WizardStep.AGENT in s.steps) add(Triple("assistant", localizedString("mobile.setup_review_assistant") to assistantValue(s), WizardStep.AGENT))
        if (WizardStep.AGENT in s.steps && c.agent.wantsAssistant == true) {
            c.agent.freeTools?.tools.orEmpty().forEach { tool ->
                val on = localizedString(if (c.agent.isOn(tool)) "mobile.common_yes" else "mobile.common_no")
                add(Triple(tool.id, localizedString(FREE_TOOL_TITLES.getValue(tool.id)) to on, WizardStep.AGENT))
            }
        }
        if (s.reads.traceQuestionOffered) {
            add(
                Triple(
                    "traces",
                    localizedString("mobile.setup_review_traces") to localizedString(
                        when {
                            c.traces.share == null -> "mobile.setup_review_not_answered"
                            c.traces.share == false -> "mobile.common_no"
                            c.traces.scored -> "mobile.setup_review_traces_scored"
                            else -> "mobile.common_yes"
                        }
                    ),
                    if (s.tracesOnPrivate) WizardStep.PRIVATE else WizardStep.AGENT,
                )
            )
        }
    }
    lines.forEachIndexed { i, (key, lv, step) ->
        ReviewLine(SetupTags.REVIEW, key, lv.first, lv.second, onChange = go(step), divider = i < lines.lastIndex)
    }
}

@Composable
private fun signInValue(c: SignInChoice): String = when (c) {
    is SignInChoice.Provider -> localizedString("mobile.setup_review_sign_in_provider", mapOf("provider" to providerName(c.provider)))
    is SignInChoice.Local -> localizedString("mobile.setup_review_sign_in_local", mapOf("username" to c.username))
    SignInChoice.External -> localizedString("mobile.setup_review_sign_in_external")
    SignInChoice.None -> localizedString("mobile.setup_review_not_answered")
}

/** The place setup will keep: a picked one, or a typed one where there is no list. A name typed and not picked counts for nothing. */
@Composable
private fun placeValue(s: SetupUiState): String =
    s.changes.place.found?.displayName ?: placeKeptHere(s.build, s.changes) ?: localizedString("mobile.setup_review_not_answered")

@Composable
private fun sharePlaceValue(a: LocalCommunityIntent): String = localizedString(
    when (a) {
        LocalCommunityIntent.YES -> "mobile.setup_review_share_place_yes"
        LocalCommunityIntent.NO -> "mobile.common_no"
        LocalCommunityIntent.UNANSWERED -> "mobile.setup_review_not_answered"
    }
)

@Composable
private fun ageValue(a: AgeAnswer?): String = localizedString(
    when (a) {
        AgeAnswer.ADULT -> "mobile.age_range_adult"
        AgeAnswer.UNDER_18 -> "mobile.age_range_minor"
        null -> "mobile.setup_review_not_answered"
    }
)

@Composable
private fun assistantValue(s: SetupUiState): String {
    val a = s.changes.agent
    return when {
        a.wantsAssistant == null -> localizedString("mobile.setup_review_not_answered")
        a.wantsAssistant == false -> localizedString("mobile.setup_review_no_assistant")
        a.llm.mode == LlmMode.HOSTED -> localizedString("mobile.setup_agent_hosted")
        a.llm.provider == ai.ciris.mobile.shared.viewmodels.LOCAL_ON_DEVICE_PROVIDER_ID -> localizedString("mobile.setup_agent_on_device")
        else -> SETUP_LLM_PROVIDERS.toMap()[a.llm.provider] ?: a.llm.provider
    }
}

/**
 * Which template the base link is approved for, from just before the approval is sent (CC 2.7.11): a line to read, not a
 * question (CIRISClient#410). Its short digest is in the line; the full one, exactly as sent, is a tap away.
 */
@Composable
private fun AnchorFacts(a: ApplyState) {
    val template = a.anchorTemplate ?: return
    val line = when (a.outcome(ApplyItem.ANCHOR)) {
        is ItemOutcome.Working -> localizedString("mobile.setup_step_anchor_approving", mapOf("template" to template))
        is ItemOutcome.Done -> localizedString("mobile.setup_step_anchor_done", mapOf("template" to template))
        // It didn't go through, and the line above says why: this one only names what it was about.
        else -> localizedString("mobile.wa_identity_template_name") + ": " + template
    }
    Column(Modifier.padding(start = 34.dp, bottom = 10.dp)) {
        StepNote(line, Modifier.testable(SetupTags.ANCHOR_TEMPLATE, line))
        AnchorDigestReveal(a.anchorDigest, SetupTags.ANCHOR_DIGEST, toggleTag = SetupTags.ANCHOR_DIGEST_SHOW, copyTag = SetupTags.ANCHOR_DIGEST_COPY)
    }
}

/**
 * Apply in flight, stopped, or done. The bar keeps no Back while the node is being written to, nor after, but for a
 * CIRIS ID that was refused ([ApplyState.identityRefused]), where it leads to the name, and for a request to the other
 * device that ended ([ApplyState.joinEnded]), where it leads to the code.
 */
@Composable
private fun Applying(s: SetupUiState, env: SetupEnv) {
    val a = s.apply
    val allDone = a.items.isNotEmpty() && a.items.all { a.outcome(it) is ItemOutcome.Done }
    // The node confirmed everything: the app opens now, on that answer, with the session Apply holds.
    LaunchedEffect(a.phase, allDone) {
        if (a.phase == ApplyPhase.FINISHED && allDone) env.onFinished(env.vm.takeOwnerSession())
    }
    val lead = when (a.phase) {
        ApplyPhase.RUNNING -> "mobile.setup_apply_running"
        ApplyPhase.STOPPED -> "mobile.setup_apply_stopped"
        ApplyPhase.OWNER_SIGN_IN -> "mobile.setup_apply_owned"
        else -> if (allDone) "mobile.setup_apply_done" else "mobile.setup_apply_partial"
    }
    val finished = a.phase == ApplyPhase.FINISHED
    SetupStep(
        s = s, env = env, tag = SetupTags.STEP_REVIEW,
        eyebrow = localizedString("mobile.setup_review_eyebrow"),
        title = localizedString(
            when {
                finished && allDone -> "mobile.setup_apply_title_done"
                finished -> "mobile.setup_apply_title_partial"
                else -> "mobile.setup_apply_title"
            }
        ),
        // "Try it again" is not the advice for a name that is taken; its line says what is.
        lead = if (a.nameTaken) null else localizedString(lead),
        missing = null,
        hero = true,
        nextLabel = localizedString("mobile.setup_apply_open"),
        showNext = finished,
        onNext = { env.onFinished(env.vm.takeOwnerSession()) },
        backEnabled = a.identityRefused || a.joinEnded,
    ) {
        Column {
            a.items.forEach { item ->
                val o = a.outcome(item)
                ApplyLine(
                    SetupTags.APPLY, item.key, applyLabel(item, s), applyStatus(item, o, s),
                    onRetry = if (o.retryable && a.phase != ApplyPhase.RUNNING) ({ env.vm.retry(item) }) else null,
                )
                // The digits and words both screens show, for as long as this device waits for the other one (CSD-093).
                // Only while the request is alive: an end is the line's own, with the one Try again there is.
                if (item == ApplyItem.JOIN && o is ItemOutcome.Working && s.addDevice.pathLocked) {
                    Column(Modifier.padding(start = 34.dp, bottom = 10.dp)) { AddDeviceProgressBlock(s.addDevice, onNewRequest = {}) }
                }
            }
            // The last item there is, so this stands under its line.
            if (ApplyItem.ANCHOR in a.items) AnchorFacts(a)
        }
        if (a.phase == ApplyPhase.STOPPED && !a.claimed) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StepNote(localizedString("mobile.setup_apply_finish_unclaimed_note"))
                SecondaryLink(localizedString("mobile.setup_finish_unclaimed"), SetupTags.FINISH_UNCLAIMED) { env.vm.finishWithoutClaim() }
            }
        }
        if (a.phase == ApplyPhase.OWNER_SIGN_IN) {
            CardShell(tag = "card_setup_review_owned") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(localizedString("mobile.setup_claim_owned_title"), style = CirisTheme.type.title, color = CirisTheme.tokens.ink)
                    StepNote(localizedString("mobile.setup_apply_owned_body"))
                    CirisButton(localizedString("mobile.setup_owner_sign_in"), tag = SetupTags.OWNER_SIGN_IN, onClick = { env.onOwnerSignIn?.invoke() })
                }
            }
        }
        if (a.phase == ApplyPhase.RUNNING) {
            val line = localizedString("mobile.setup_apply_leave_open")
            StepNote(line, Modifier.testable(SetupTags.APPLY_NOTE, line))
        }
    }
}
