package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.getPlatform
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.Chip
import ai.ciris.mobile.shared.ui.primitives.ChipKind
import ai.ciris.mobile.shared.ui.primitives.ChipSpec
import ai.ciris.mobile.shared.ui.primitives.Choice
import ai.ciris.mobile.shared.ui.primitives.ChoiceOption
import ai.ciris.mobile.shared.ui.primitives.ChoiceYesNo
import ai.ciris.mobile.shared.ui.primitives.Disclosure
import ai.ciris.mobile.shared.ui.primitives.ErrorLine
import ai.ciris.mobile.shared.ui.primitives.Field
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.LOCAL_ON_DEVICE_PROVIDER_ID
import ai.ciris.mobile.shared.viewmodels.LlmAnswers
import ai.ciris.mobile.shared.viewmodels.LlmMode
import ai.ciris.mobile.shared.viewmodels.ON_DEVICE_INFERENCE_ENABLED
import ai.ciris.mobile.shared.viewmodels.ON_DEVICE_NOT_YET
import ai.ciris.mobile.shared.viewmodels.ReadStatus
import ai.ciris.mobile.shared.viewmodels.SETUP_LLM_PROVIDERS
import ai.ciris.mobile.shared.viewmodels.SetupUiState
import ai.ciris.mobile.shared.viewmodels.onDevice
import ai.ciris.mobile.shared.viewmodels.onDeviceModelOffered
import ai.ciris.mobile.shared.viewmodels.onDeviceNotYet
import ai.ciris.mobile.shared.viewmodels.refusesOnDevicePick
import ai.ciris.mobile.shared.viewmodels.withProvider
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** The providers shown as answers; the rest of [SETUP_LLM_PROVIDERS] sit behind "Another provider". */
internal fun topProviders(platform: Platform = getPlatform()): List<String> = buildList {
    add(if (onDeviceModelOffered(platform)) LOCAL_ON_DEVICE_PROVIDER_ID else "local")
    addAll(listOf("openai", "anthropic", "google", "openrouter"))
}

/** The card's name for the model on this device (CSD-083 `provider: on_device`). */
internal const val ON_DEVICE_MEMBER = "on_device"

/**
 * The card member a provider id answers as (CSD-083 `provider`). A tag names a card member; the
 * provider id is the app's business. The model on this device is the card's `on_device`: no key, no
 * address, no model to type. It is a different answer from `local`, a server the person runs (an
 * address and a model), and a device draws one of the two, never both. Every other id is its own key.
 */
internal fun providerMember(id: String): String = if (id == LOCAL_ON_DEVICE_PROVIDER_ID) ON_DEVICE_MEMBER else id

/** The provider id behind a picked answer: the one of [top] that answers as [member], else [member] itself. */
internal fun providerForMember(member: String, top: List<String>): String =
    top.firstOrNull { providerMember(it) == member } ?: member

private const val OTHER = "other_provider"

/** The words the provider question draws, by key (resolved where the question is composed). */
private val PROVIDER_TEXTS = listOf(
    "mobile.setup_agent_on_device", "mobile.setup_agent_on_device_cost", ON_DEVICE_NOT_YET,
    "mobile.setup_agent_ollama", "mobile.setup_agent_ollama_cost", "mobile.setup_agent_other_provider",
)

/**
 * The answers of the provider question (CSD-083 `agent_provider`), [text] resolving a key. The model on this device
 * stays an answer where the device runs one, and while [onDeviceEnabled] is false (the owner's ruling of 2026-12-13,
 * [ON_DEVICE_INFERENCE_ENABLED]) it is drawn disabled with its reason beside it (`txt_setup_agent_on_device_not_yet`).
 */
internal fun providerOptions(
    top: List<String>,
    names: Map<String, String>,
    text: (String) -> String,
    onDeviceEnabled: Boolean = ON_DEVICE_INFERENCE_ENABLED,
): List<ChoiceOption> = top.map { id ->
    when (id) {
        LOCAL_ON_DEVICE_PROVIDER_ID -> ChoiceOption(
            providerMember(id), text("mobile.setup_agent_on_device"), cost = text("mobile.setup_agent_on_device_cost"),
            unavailable = onDeviceNotYet(onDeviceEnabled)?.let(text), unavailableTag = SetupTags.ON_DEVICE_NOT_YET,
        )
        "local" -> ChoiceOption(id, text("mobile.setup_agent_ollama"), cost = text("mobile.setup_agent_ollama_cost"))
        else -> ChoiceOption(id, names[id] ?: id)
    }
} + ChoiceOption(OTHER, text("mobile.setup_agent_other_provider"))

/**
 * The provider answers after [member] is picked, or null when the pick is refused: the model on this device while it
 * is closed ([refusesOnDevicePick]; first run has nothing running yet).
 */
internal fun pickProvider(
    llm: LlmAnswers,
    member: String,
    top: List<String>,
    onDeviceEnabled: Boolean = ON_DEVICE_INFERENCE_ENABLED,
): LlmAnswers? {
    val id = providerForMember(member, top)
    if (refusesOnDevicePick(id, running = null, enabled = onDeviceEnabled)) return null
    return if (id == LOCAL_ON_DEVICE_PROVIDER_ID) llm.onDevice() else llm.withProvider(id)
}

/** Providers that take an address (a server you run, or one that is not a known cloud). */
private val NEEDS_URL = setOf("local", "local_inference", "openai_compatible", "other", "azure")

/**
 * Step 4, Your agent (only on a build that can run one). Want an assistant? If yes: CIRIS hosted AI, only
 * for an owner who signed in with Apple or Google (a local login reads one sentence saying why it is
 * absent), else their own provider and key. Then the traces question. Under Advanced: what it can use.
 */
@Composable
internal fun AgentStep(s: SetupUiState, env: SetupEnv) {
    val vm = env.vm
    val agent = s.changes.agent
    SetupStep(
        s = s, env = env, tag = SetupTags.STEP_AGENT,
        eyebrow = localizedString("mobile.setup_agent_eyebrow"),
        title = localizedString("mobile.setup_agent_title"),
        lead = localizedString("mobile.setup_agent_lead"),
        missing = firstMissing(s, AGENT_ORDER),
    ) {
        ChoiceYesNo(
            tag = SetupTags.WANT,
            question = localizedString("mobile.setup_agent_want"),
            value = agent.wantsAssistant,
            onChange = { v ->
                vm.edit { c ->
                    val llm = if (v && !s.hostedAiOffered && c.agent.llm.mode == null) c.agent.llm.copy(mode = LlmMode.OWN) else c.agent.llm
                    c.copy(agent = c.agent.copy(wantsAssistant = v, llm = llm))
                }
            },
            detail = localizedString(if (agent.wantsAssistant == false) "mobile.setup_agent_want_no" else "mobile.setup_agent_want_detail"),
        )
        if (agent.wantsAssistant == true) {
            if (s.hostedAiOffered) {
                val p = providerName((s.changes.signIn as? ai.ciris.mobile.shared.viewmodels.SignInChoice.Provider)?.provider)
                Choice(
                    tag = SetupTags.MODE,
                    question = localizedString("mobile.setup_agent_mode"),
                    options = listOf(
                        ChoiceOption("hosted", localizedString("mobile.setup_agent_hosted"), cost = localizedString("mobile.setup_agent_hosted_cost", mapOf("provider" to p))),
                        ChoiceOption("own", localizedString("mobile.setup_agent_own"), cost = localizedString("mobile.setup_agent_own_cost")),
                    ),
                    selected = when (agent.llm.mode) {
                        LlmMode.HOSTED -> "hosted"
                        LlmMode.OWN -> "own"
                        null -> null
                    },
                    onSelect = { k ->
                        vm.edit { c -> c.copy(agent = c.agent.copy(llm = c.agent.llm.copy(mode = if (k == "hosted") LlmMode.HOSTED else LlmMode.OWN))) }
                    },
                )
            } else {
                val line = localizedString("mobile.setup_agent_hosted_absent")
                StepNote(line, Modifier.testable(SetupTags.HOSTED_ABSENT, line))
            }
            if (agent.llm.mode == LlmMode.OWN || (!s.hostedAiOffered && agent.llm.mode == null)) OwnProvider(s, env)
        }
        if (s.reads.traceQuestionOffered) TracesQuestions(s, env, onAgent = true)
        Disclosure(tag = SetupTags.AGENT_ADVANCED, summary = adaptersSummary(s)) { Adapters(s, env) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OwnProvider(s: SetupUiState, env: SetupEnv) {
    val vm = env.vm
    val llm = s.changes.agent.llm
    val top = remember { topProviders() }
    var more by remember { mutableStateOf(llm.provider.isNotBlank() && llm.provider !in top) }
    val names = SETUP_LLM_PROVIDERS.toMap()
    val resolved = PROVIDER_TEXTS.associateWith { localizedString(it) }
    val text: (String) -> String = { resolved[it] ?: it }
    Choice(
        tag = SetupTags.LLM_PROVIDER,
        question = localizedString("mobile.setup_agent_provider"),
        options = providerOptions(top, names, text),
        selected = when {
            more -> OTHER
            llm.provider.isBlank() -> null
            else -> providerMember(llm.provider)
        },
        onSelect = { k ->
            if (k == OTHER) {
                more = true
                vm.edit { c -> c.copy(agent = c.agent.copy(llm = c.agent.llm.copy(mode = LlmMode.OWN, provider = ""))) }
            } else {
                // A disabled answer is never picked (L5): the part refuses the press, and so does this.
                if (pickProvider(llm, k, top) == null) return@Choice
                more = false
                vm.edit { c -> c.copy(agent = c.agent.copy(llm = pickProvider(c.agent.llm, k, top) ?: c.agent.llm)) }
            }
        },
    )
    if (more) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SETUP_LLM_PROVIDERS.filter { it.first !in top }.forEach { (id, label) ->
                Chip(
                    ChipSpec(
                        label = label,
                        tag = "${SetupTags.MORE_PROVIDERS}.$id",
                        kind = ChipKind.CHOICE,
                        selected = llm.provider == id,
                        onClick = { vm.edit { c -> c.copy(agent = c.agent.copy(llm = c.agent.llm.withProvider(id))) } },
                    )
                )
            }
        }
    }
    if (llm.provider.isBlank()) return
    if (!llm.keyless) {
        Field(
            tag = SetupTags.API_KEY,
            label = localizedString("mobile.setup_agent_key"),
            value = llm.apiKey,
            onValueChange = { v -> vm.edit { c -> c.copy(agent = c.agent.copy(llm = c.agent.llm.copy(apiKey = v.trim()))) } },
            password = true,
            hint = localizedString("mobile.setup_agent_key_hint"),
        )
    }
    if (llm.provider in NEEDS_URL) {
        Field(
            tag = SetupTags.BASE_URL,
            label = localizedString("mobile.setup_agent_base_url"),
            value = llm.baseUrl,
            onValueChange = { v -> vm.edit { c -> c.copy(agent = c.agent.copy(llm = c.agent.llm.copy(baseUrl = v.trim()))) } },
            optional = true,
        )
    }
    if (llm.provider != LOCAL_ON_DEVICE_PROVIDER_ID) {
        Field(
            tag = SetupTags.MODEL,
            label = localizedString("mobile.setup_agent_model"),
            value = llm.model,
            onValueChange = { v -> vm.edit { c -> c.copy(agent = c.agent.copy(llm = c.agent.llm.copy(model = v.trim()))) } },
            optional = true,
            hint = localizedString("mobile.setup_agent_model_hint"),
        )
    }
    val validate = env.sources.validateLlm ?: return
    val scope = rememberCoroutineScope()
    Column {
        SecondaryLink(
            localizedString(if (s.reads.llmValidating) "mobile.setup_testing" else "mobile.setup_agent_test"),
            SetupTags.TEST,
            enabled = !s.reads.llmValidating,
        ) {
            scope.launch {
                try { vm.validateLlmConfiguration(validate) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { }
            }
        }
        s.reads.llmValidation?.let { r ->
            if (r.valid) {
                val line = localizedString("mobile.setup_agent_test_ok")
                Text(line, style = CirisTheme.type.body, color = CirisTheme.tokens.ok, modifier = Modifier.testable(SetupTags.TEST_RESULT, line))
            } else {
                ErrorLine(localizedString("mobile.setup_agent_test_failed"), tag = SetupTags.TEST_RESULT)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Adapters(s: SetupUiState, env: SetupEnv) {
    val r = s.reads
    when (r.adaptersRead) {
        ReadStatus.IDLE, ReadStatus.LOADING -> StepNote(localizedString("mobile.setup_privacy_loading"))
        ReadStatus.FAILED -> StepNote(localizedString("mobile.setup_adapters_error"))
        ReadStatus.OK -> {
            val offered = r.adapters.filter { it.id != "api" }
            if (offered.isEmpty()) return StepNote(localizedString("mobile.setup_adapters_empty"))
            Text(localizedString("mobile.setup_agent_adapters"), style = CirisTheme.type.body, color = CirisTheme.tokens.ink)
            StepNote(localizedString("mobile.setup_agent_adapters_detail"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                offered.forEach { a ->
                    val on = a.id in s.changes.agent.enabledAdapterIds
                    Chip(
                        ChipSpec(
                            label = a.name,
                            tag = "${SetupTags.ADAPTERS}.${a.id}",
                            kind = ChipKind.FILTER,
                            selected = on,
                            onClick = { env.vm.toggleAdapter(a.id, !on) },
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun adaptersSummary(s: SetupUiState): String {
    val on = s.reads.adapters.filter { it.id != "api" && it.id in s.changes.agent.enabledAdapterIds }.map { it.name }
    return if (on.isEmpty()) localizedString("mobile.setup_agent_adapters_none") else on.joinToString(", ")
}
