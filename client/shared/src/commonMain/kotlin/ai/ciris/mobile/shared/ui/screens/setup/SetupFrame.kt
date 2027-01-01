package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.CommunicationAdapter
import ai.ciris.mobile.shared.models.ConsentDisclosure
import ai.ciris.mobile.shared.models.ToolDisclosureReport
import ai.ciris.mobile.shared.models.ValidateLlmRequest
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.LocalFirstRunBand
import ai.ciris.mobile.shared.ui.primitives.SchoolBand
import ai.ciris.mobile.shared.ui.primitives.StepFlow
import ai.ciris.mobile.shared.ui.primitives.StepMissing
import ai.ciris.mobile.shared.ui.screens.HelpLink
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.LlmValidationResult
import ai.ciris.mobile.shared.viewmodels.OwnerSession
import ai.ciris.mobile.shared.viewmodels.SetupAnswer
import ai.ciris.mobile.shared.viewmodels.SetupUiState
import ai.ciris.mobile.shared.viewmodels.SetupViewModel
import ai.ciris.mobile.shared.viewmodels.WizardStep
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.offset
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * THE FIRST-RUN WIZARD's tags, in the CSD/5 grammar (`FSD/CSD5.md` §3), surface word `setup`.
 *
 * Every step is a [StepFlow] whose root is the step's own tag (`step_setup_you` ...) keyed by the step, so
 * the parts derive `step_setup_you.you`, `step_setup_you__next.you`, `step_setup_you__back.you` and
 * `step_setup_you__more.you`. Choices are `opt_setup_*`, fields `input_setup_*`, actions `btn_setup_*`,
 * review and apply rows `row_setup_review.<answer>` and `row_setup_apply.<item>`. No tag carries text.
 */
object SetupTags {
    const val STEP_YOU = "step_setup_you"
    const val STEP_SECURE = "step_setup_secure"
    const val STEP_PRIVATE = "step_setup_private"
    const val STEP_AGENT = "step_setup_agent"
    const val STEP_REVIEW = "step_setup_review"
    /** After Apply, where the node says to ask: CSD-150's question, not one of the wizard's steps. */
    const val STEP_ROUTER = "step_direct_connect_question"

    // You
    const val AGE = "opt_setup_you_age"
    const val PROVIDER_SIGNIN = "btn_setup_you_signin"
    /** The held browser sign-in (CIRISServer#980) where the platform has no native control: "Continue with Google". */
    const val PROVIDER_SIGNIN_WEB = "btn_setup_you_signin_web"
    const val PROVIDER_SIGNIN_WEB_APPLE = "btn_setup_you_signin_web_apple"
    const val PROVIDER_OTHER = "btn_setup_you_signin_other"
    const val USE_LOCAL = "btn_setup_you_local"
    const val USE_PROVIDER = "btn_setup_you_provider"
    const val ADD_DEVICE = "btn_setup_you_add_device"
    const val NEW_ID = "btn_setup_you_new_id"
    const val NAME = "input_setup_you_name"
    const val NAME_BEFORE = "txt_setup_you_name_before"
    const val USERNAME = "input_setup_you_username"
    const val PASSWORD = "input_setup_you_password"
    const val CONFIRM = "input_setup_you_confirm"
    /** The under-18 refusal on step 1: a card with a title and no control. */
    const val REFUSED = "card_setup_you_refused"
    const val REFUSED_TITLE = "card_setup_you_refused__title"
    const val REFUSED_HELP = "btn_setup_you_refused_help"
    const val CONTACT = "input_setup_you_contact"
    const val SIGNED_IN = "txt_setup_you_signed_in"
    const val SIGNIN_ERROR = "txt_setup_you_signin_error"
    /** The line Next draws beside an answer the parts do not mark themselves (a Choice or Field draws its own `__error`). */
    const val SIGNIN_MISSING = "txt_setup_you_signin_missing"
    const val CONTACT_MISSING = "txt_setup_you_contact_missing"

    // Secure
    const val REQUIRE_SIGNIN = "opt_setup_secure_signin"
    const val SECURE_ADVANCED = "btn_setup_secure_advanced"
    const val DEVICE_NAME = "input_setup_secure_device_name"
    const val HARDWARE = "opt_setup_secure_hardware"

    // Private
    const val VISIBILITY = "opt_setup_private_visibility"
    const val PRIVATE_ADVANCED = "btn_setup_private_advanced"
    const val SHAPING = "opt_setup_private_shaping"
    const val PRIVACY_RETRY = "btn_setup_private_retry"
    const val PLACE = "input_setup_private_place"
    /** The city search under it: that it is out, found nothing or failed; the cities; and the one that was picked. */
    const val PLACE_SEARCH = "txt_setup_private_place_search"
    fun placeFound(at: String) = "btn_setup_private_place_found.$at"
    const val PLACE_PICKED = "txt_setup_private_place_picked"
    /** What a place gets the person: "waiting" until one is given, then "on". */
    const val PLACE_GETS = "state_setup_private_place_gets"
    fun placeGets(id: String) = "row_setup_private_place_gets.$id"
    fun placeTool(id: String) = "opt_setup_private_place_tool.$id"
    const val LOCATION = "opt_setup_private_location"
    const val RELAY = "opt_setup_private_relay"

    // Your agent
    const val WANT = "opt_setup_agent_want"
    const val MODE = "opt_setup_agent_mode"
    const val HOSTED_ABSENT = "txt_setup_agent_hosted_absent"
    /** Beside "On this device" while it is closed: why it cannot be picked (CSD-083 `agent_on_device_not_yet`). */
    const val ON_DEVICE_NOT_YET = "txt_setup_agent_on_device_not_yet"
    const val LLM_PROVIDER = "opt_setup_agent_provider"
    const val MORE_PROVIDERS = "chip_setup_agent_providers"
    const val API_KEY = "input_setup_agent_key"
    const val BASE_URL = "input_setup_agent_base_url"
    const val MODEL = "input_setup_agent_model"
    const val TEST = "btn_setup_agent_test"
    const val TEST_RESULT = "txt_setup_agent_test_result"
    /** The check Next runs (CIRISClient#600): its wait with the bound, Stop waiting, a refusal by reason, no answer. */
    const val CHECK_WAIT = "txt_setup_agent_check_wait"
    const val CHECK_STOP = "btn_setup_agent_check_stop"
    const val CHECK_REFUSED = "txt_setup_agent_check_refused"
    const val CHECK_FAILED = "txt_setup_agent_check_failed"
    /** The provider's models, offered under the model field after a valid key (one chip per model id). */
    const val MODELS = "chip_setup_agent_models"
    /** The assistant's free tools, one switch each by the tool's id; and that their list couldn't be read. */
    fun tool(id: String) = "opt_setup_agent_tool.$id"
    const val TOOLS_UNREAD = "txt_setup_agent_tools_unread"
    const val AGENT_ADVANCED = "btn_setup_agent_advanced"
    const val ADAPTERS = "chip_setup_agent_adapters"
    /** Which of the chosen ones ask questions of their own, after setup. */
    const val ADAPTERS_LATER = "txt_setup_agent_adapters_later"
    /** Step 1, on a device whose former owner released it. */
    const val RELEASED = "txt_setup_you_released"
    /** Review, for an owner who sets up the assistant alone: what stays as it is. */
    const val UNCHANGED = "txt_setup_review_unchanged"

    /** Traces, on the agent step or (no agent) under Private's Advanced; scoring only where there is an agent to score. */
    const val AGENT_TRACES = "opt_setup_agent_traces"
    const val PRIVATE_TRACES = "opt_setup_private_traces"
    const val AGENT_SCORED = "opt_setup_agent_scored"
    fun traces(onAgent: Boolean) = if (onAgent) AGENT_TRACES else PRIVATE_TRACES

    // Review and apply
    const val REVIEW = "row_setup_review_answer"
    const val APPLY = "row_setup_apply"
    const val BACKEND = "opt_setup_review_backend"
    const val SECOND_FACTOR = "opt_setup_review_second_factor"
    const val LINK_KEY = "input_setup_review_link_key"
    const val IMPORT_DIR = "input_setup_review_import_dir"
    const val INSPECT = "btn_setup_review_inspect"
    const val KEYSET = "txt_setup_review_keyset"
    const val FINISH_UNCLAIMED = "btn_setup_review_finish_unclaimed"
    const val OWNER_SIGN_IN = "btn_setup_review_owner_sign_in"
    const val APPLY_NOTE = "txt_setup_review_apply_note"
    /** What making the CIRIS ID signs, before Apply (CSD-147 `review_mint_impact`). */
    const val MINT_IMPACT = "txt_setup_review_mint_impact"
    /** The template the base link is approved for, and its full digest one tap away. */
    const val ANCHOR_TEMPLATE = "txt_setup_review_anchor_template"
    const val ANCHOR_DIGEST = "txt_setup_review_anchor_digest"
    const val ANCHOR_DIGEST_SHOW = "btn_setup_review_anchor_digest_show"
    const val ANCHOR_DIGEST_COPY = "btn_setup_review_anchor_digest_copy"

    fun step(step: WizardStep): String = when (step) {
        WizardStep.YOU -> STEP_YOU
        WizardStep.SECURE -> STEP_SECURE
        WizardStep.PRIVATE -> STEP_PRIVATE
        WizardStep.AGENT -> STEP_AGENT
        WizardStep.REVIEW -> STEP_REVIEW
    }
}

/** The key a step goes by in the bar's position and in its derived tags. */
internal val WizardStep.key: String
    get() = when (this) {
        WizardStep.YOU -> "you"
        WizardStep.SECURE -> "secure"
        WizardStep.PRIVATE -> "private"
        WizardStep.AGENT -> "agent"
        WizardStep.REVIEW -> "review"
    }

/**
 * Provider sign-in on this device: the platform's own control (Apple on iOS, Google on Android). [start]
 * runs it and reports back: [ProviderSignInResult.Held] once the wizard holds the token, a sentence on
 * failure, or nothing when the person cancelled.
 */
class ProviderSignIn(
    /** `apple` or `google`: the id the node lists in `GET /v1/auth/signin-state` `providers`. */
    val provider: String,
    /** Draw Apple's own control (iOS: App Review requires it). */
    val nativeApple: Boolean,
    val start: (done: (ProviderSignInResult) -> Unit) -> Unit,
)

sealed interface ProviderSignInResult {
    data object Held : ProviderSignInResult
    data object Cancelled : ProviderSignInResult
    data class Failed(val message: String) : ProviderSignInResult
}

/**
 * The reads the steps make that are not the view model's own (the agent's lists, a test call). Each is a
 * read: nothing here writes but [putPortMapping]. Null = this build cannot make that read, and the step says nothing of it.
 */
class SetupSources(
    val consentDisclosure: (suspend () -> ConsentDisclosure)? = null,
    val adapters: (suspend () -> List<CommunicationAdapter>)? = null,
    val toolDisclosure: (suspend () -> ToolDisclosureReport)? = null,
    /** `GET /v1/setup/free-tools`, read when Your agent opens. */
    val freeTools: (suspend () -> ai.ciris.mobile.shared.viewmodels.FreeToolList)? = null,
    val validateLlm: (suspend (ValidateLlmRequest) -> LlmValidationResult)? = null,
    /** `POST /v1/setup/list-models`, read once after a valid key (CIRISClient#600). */
    val listModels: (suspend (ValidateLlmRequest) -> ai.ciris.mobile.shared.api.CIRISApiClient.ModelListResult)? = null,
    /** `GET /v1/self/network/port-mapping`, read once Apply is done: whether this device's node says to put its question. */
    val portMapping: (suspend () -> ai.ciris.mobile.shared.models.PortMapping)? = null,
    /** The one write here, and only from that question's two answers (CSD-150): `PUT` of the same route. */
    val putPortMapping: (suspend (Boolean) -> ai.ciris.mobile.shared.models.PortMapping)? = null,
)

/** What the steps are handed besides the view model and its state. */
internal class SetupEnv(
    val vm: SetupViewModel,
    val sources: SetupSources,
    val providerSignIn: ProviderSignIn?,
    val claimPin: suspend () -> String?,
    val nodeCode: suspend () -> String?,
    val onFinished: (OwnerSession?) -> Unit,
    val onOwnerSignIn: (() -> Unit)?,
    /** Opens an address in the system browser (the held sign-in); false when no browser took it. */
    val openBrowser: (String) -> Boolean = { ai.ciris.mobile.shared.platform.openUrlInBrowser(it) },
    /** Back from the first step, where there is somewhere to go back to: an owner who opened the assistant's steps. */
    val onLeave: (() -> Unit)? = null,
)

/** One step of the wizard: the shared [StepFlow] with this wizard's bar, keys and tags. */
@Composable
internal fun SetupStep(
    s: SetupUiState,
    env: SetupEnv,
    /** The step's own tag, one of [SetupTags]' `STEP_*` (each step file passes its constant, so the tag scan reads it). */
    tag: String,
    title: String,
    eyebrow: String,
    lead: String?,
    missing: StepMissing?,
    hero: Boolean = false,
    nextLabel: String = localizedString("mobile.common_next"),
    showNext: Boolean = true,
    onNext: () -> Unit = { env.vm.next() },
    backEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Whether the band was already on the screen: each step is its own composition, so the app's FirstRunBand says
    // what the step drawn last drew. The review and the apply step both draw it, and it then stays as it is.
    val band = LocalFirstRunBand.current
    val bandContinues = hero && band?.shownLast == true
    SideEffect { band?.shownLast = hero }
    StepFlow(
        tag = tag,
        steps = s.steps.map { it.key },
        current = s.step.key,
        title = title,
        eyebrow = eyebrow,
        lead = lead,
        missing = missing,
        // The view model's answers as they are now, not as last drawn (StepFlow's `stillMissing`).
        stillMissing = { env.vm.state.value.missing.isNotEmpty() },
        onNext = onNext,
        onBack = if (!backEnabled) null else if (s.isFirst) env.onLeave else ({ env.vm.back() }),
        nextLabel = nextLabel,
        showNext = showNext,
        hero = if (hero) ({ SchoolBand() }) else null,
        heroContinues = bandContinues,
        content = {
            content()
            HelpLink()
        },
    )
}

/**
 * The first missing answer in the order the screen draws them, as a mark for [StepFlow]. The view
 * model lists them in its own order; the screen puts age near the top, so the screen's order decides
 * which one Next scrolls to.
 */
@Composable
internal fun firstMissing(s: SetupUiState, order: List<SetupAnswer>): StepMissing? {
    val first = order.firstOrNull { it in s.missing } ?: s.missing.firstOrNull() ?: return null
    return StepMissing(missingTag(first, s), localizedString(missingKey(first)))
}

/** The screen order of step 1's answers: age first, then how you sign in, then the form. */
internal val YOU_ORDER = listOf(
    SetupAnswer.ADD_DEVICE_CONTACT,
    SetupAnswer.AGE,
    SetupAnswer.ADULT_REQUIRED,
    SetupAnswer.SIGN_IN,
    SetupAnswer.NAME,
    SetupAnswer.NAME_GENERIC,
    SetupAnswer.USERNAME,
    SetupAnswer.USERNAME_RESERVED,
    SetupAnswer.PASSWORD,
    SetupAnswer.PASSWORD_SHORT,
    SetupAnswer.PASSWORD_MISMATCH,
)

internal val AGENT_ORDER = listOf(
    SetupAnswer.WANTS_ASSISTANT,
    SetupAnswer.LLM_MODE,
    SetupAnswer.HOSTED_NEEDS_TOKEN,
    SetupAnswer.LLM_PROVIDER,
    SetupAnswer.LLM_API_KEY,
    SetupAnswer.LLM_BASE_URL,
    SetupAnswer.LLM_MODEL,
)

internal fun missingTag(a: SetupAnswer, s: SetupUiState): String = when (a) {
    SetupAnswer.SIGN_IN -> if (s.webHoldProvider != null) SetupTags.PROVIDER_SIGNIN_WEB else SetupTags.PROVIDER_SIGNIN
    SetupAnswer.NAME, SetupAnswer.NAME_GENERIC -> SetupTags.NAME
    SetupAnswer.AGE -> SetupTags.AGE
    SetupAnswer.ADULT_REQUIRED -> SetupTags.REFUSED
    SetupAnswer.USERNAME, SetupAnswer.USERNAME_RESERVED -> SetupTags.USERNAME
    SetupAnswer.PASSWORD, SetupAnswer.PASSWORD_SHORT -> SetupTags.PASSWORD
    SetupAnswer.PASSWORD_MISMATCH -> SetupTags.CONFIRM
    SetupAnswer.ADD_DEVICE_CONTACT -> SetupTags.CONTACT
    SetupAnswer.WANTS_ASSISTANT -> SetupTags.WANT
    SetupAnswer.LLM_MODE, SetupAnswer.HOSTED_NEEDS_TOKEN -> if (s.hostedAiOffered) SetupTags.MODE else SetupTags.LLM_PROVIDER
    SetupAnswer.LLM_PROVIDER -> SetupTags.LLM_PROVIDER
    SetupAnswer.LLM_API_KEY -> SetupTags.API_KEY
    SetupAnswer.LLM_BASE_URL -> SetupTags.BASE_URL
    SetupAnswer.LLM_MODEL -> SetupTags.MODEL
}

internal fun missingKey(a: SetupAnswer): String = if (a == SetupAnswer.ADULT_REQUIRED) REFUSED_TITLE_KEY else "mobile.setup_missing_" + when (a) {
    SetupAnswer.SIGN_IN -> "sign_in"
    SetupAnswer.NAME -> "name"
    SetupAnswer.NAME_GENERIC -> "name_generic"
    SetupAnswer.AGE -> "choose"
    SetupAnswer.ADULT_REQUIRED -> ""
    SetupAnswer.USERNAME -> "username"
    SetupAnswer.USERNAME_RESERVED -> "username_reserved"
    SetupAnswer.PASSWORD -> "password"
    SetupAnswer.PASSWORD_SHORT -> "password_short"
    SetupAnswer.PASSWORD_MISMATCH -> "password_mismatch"
    SetupAnswer.ADD_DEVICE_CONTACT -> "contact"
    SetupAnswer.WANTS_ASSISTANT -> "choose"
    SetupAnswer.LLM_MODE -> "llm_mode"
    SetupAnswer.HOSTED_NEEDS_TOKEN -> "hosted_token"
    SetupAnswer.LLM_PROVIDER -> "llm_provider"
    SetupAnswer.LLM_API_KEY -> "api_key"
    SetupAnswer.LLM_BASE_URL -> "base_url"
    SetupAnswer.LLM_MODEL -> "model"
}

/** The refusal is not a missing answer: Next scrolls to its card, which already carries these words, and draws no line of its own. */
private const val REFUSED_TITLE_KEY = "mobile.adult_steward_refused_title"

/** A quiet secondary action: a text button whose word lines up with the text above it. */
@Composable
internal fun SecondaryLink(label: String, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.offset(x = (-12).dp)) {
        CirisTextButton(label, tag = tag, onClick = onClick, enabled = enabled)
    }
}

/** One plain sentence in the dim ink, for what a step says beside its answers. */
@Composable
internal fun StepNote(text: String, modifier: Modifier = Modifier) {
    Text(text, style = CirisTheme.type.body, color = CirisTheme.tokens.dim, modifier = modifier)
}
