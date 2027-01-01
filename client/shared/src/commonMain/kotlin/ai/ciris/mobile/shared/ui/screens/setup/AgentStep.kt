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
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import ai.ciris.mobile.shared.viewmodels.lineKey
import androidx.compose.ui.Alignment
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import ai.ciris.mobile.shared.viewmodels.refusalReason
import ai.ciris.mobile.shared.viewmodels.passes
import ai.ciris.mobile.shared.viewmodels.detailLine
import ai.ciris.mobile.shared.viewmodels.LLM_CHECK_MARGIN_S
import ai.ciris.mobile.shared.viewmodels.HOSTED_BOUND_S
import ai.ciris.mobile.shared.viewmodels.IdentityPath
import ai.ciris.mobile.shared.viewmodels.LlmCheckReason
import ai.ciris.mobile.shared.viewmodels.LlmMode
import ai.ciris.mobile.shared.viewmodels.OTHER_PROVIDER_ID
import ai.ciris.mobile.shared.viewmodels.FREE_TOOL_TITLES
import ai.ciris.mobile.shared.viewmodels.FreeTool
import ai.ciris.mobile.shared.viewmodels.ToolSends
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
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The providers shown as answers; the rest of [SETUP_LLM_PROVIDERS] sit behind "Another provider". */
internal fun topProviders(platform: Platform = getPlatform()): List<String> = buildList {
    if (!onDeviceModelOffered(platform)) add("local")
    addAll(listOf("openai", "anthropic", "google", "openrouter"))
    if (onDeviceModelOffered(platform)) add(LOCAL_ON_DEVICE_PROVIDER_ID)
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
 * [ON_DEVICE_INFERENCE_ENABLED]) it is drawn disabled with its reason beside it (`txt_setup_agent_on_device_not_yet`)
 * and without what it would give and cost: praise under a closed answer reads as an offer. It is always the last one, after
 * "Another provider" (Eric, 2026-12-26).
 */
internal fun providerOptions(
    top: List<String>,
    names: Map<String, String>,
    text: (String) -> String,
    onDeviceEnabled: Boolean = ON_DEVICE_INFERENCE_ENABLED,
): List<ChoiceOption> = top.filter { it != LOCAL_ON_DEVICE_PROVIDER_ID }.map { id ->
    when (id) {
        "local" -> ChoiceOption(id, text("mobile.setup_agent_ollama"), cost = text("mobile.setup_agent_ollama_cost"))
        else -> ChoiceOption(id, names[id] ?: id)
    }
} + ChoiceOption(OTHER, text("mobile.setup_agent_other_provider")) + listOfNotNull(
    onDeviceNotYet(onDeviceEnabled).let { closed ->
        ChoiceOption(
            ON_DEVICE_MEMBER, text("mobile.setup_agent_on_device"), cost = if (closed == null) text("mobile.setup_agent_on_device_cost") else null,
            unavailable = closed?.let(text), unavailableTag = SetupTags.ON_DEVICE_NOT_YET,
        )
    }.takeIf { LOCAL_ON_DEVICE_PROVIDER_ID in top },
)

/**
 * "Another provider" picked (CSD-083 `other_provider`): the agent's `other`, unless a provider behind it is already chosen
 * (a chip), which stays.
 */
internal fun anotherProvider(llm: LlmAnswers, top: List<String>): LlmAnswers =
    if (llm.provider.isBlank() || llm.provider in top) llm.withProvider(OTHER_PROVIDER_ID) else llm.copy(mode = LlmMode.OWN)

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
        // Next runs the check of the person's own provider and goes on only on a valid answer (CIRISClient#600).
        onNext = { vm.nextOnAgent(env.sources.validateLlm, env.sources.listModels) },
    ) {
        // An owner opened these steps for the assistant itself, and leaves them by Back.
        if (s.changes.path != IdentityPath.OWNER) ChoiceYesNo(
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
            FreeTools(s, env)
        }
        if (s.reads.traceQuestionOffered) TracesQuestions(s, env, onAgent = true)
        Disclosure(tag = SetupTags.AGENT_ADVANCED, summary = adaptersSummary(s)) { Adapters(s, env) }
    }
}

/** One switch per free tool of the assistant's list, each naming the services it asks and what it sends them. */
@Composable
private fun FreeTools(s: SetupUiState, env: SetupEnv) {
    LaunchedEffect(env) { env.sources.freeTools?.let { env.vm.readFreeTools(it) } }
    val list = s.changes.agent.freeTools ?: return StepNote(localizedString("mobile.setup_privacy_loading"))
    if (!list.readable) {
        val line = localizedString("mobile.setup_tools_unread")
        StepNote(line, Modifier.testable(SetupTags.TOOLS_UNREAD, line))
    }
    list.tools.forEach { tool ->
        ChoiceYesNo(
            tag = SetupTags.tool(tool.id),
            question = localizedString(FREE_TOOL_TITLES.getValue(tool.id)),
            value = s.changes.agent.isOn(tool),
            onChange = { v -> env.vm.answerTool(tool.id, v) },
            detail = toolLine(tool),
        )
    }
}

/** Whom a tool asks and what it sends. One whose word for that this app doesn't know says only whom it asks. */
@Composable
internal fun toolLine(tool: FreeTool): String? {
    val asks = when {
        tool.asks.isNotEmpty() -> localizedString("mobile.setup_tool_asks", mapOf("services" to tool.asks.joinToString(", ")))
        tool.sends == ToolSends.NOTHING -> localizedString("mobile.setup_tool_asks_nobody")
        else -> null
    }
    val sends = when (tool.sends) {
        ToolSends.PLACE_ROUGH -> localizedString("mobile.setup_tool_sends_place_rough")
        ToolSends.PLACE_EXACT -> localizedString("mobile.setup_tool_sends_place_exact")
        ToolSends.QUESTION -> localizedString("mobile.setup_tool_sends_question")
        ToolSends.NOTHING, ToolSends.UNKNOWN -> null
    }
    return listOfNotNull(asks, sends).joinToString(" ").ifEmpty { null }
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
                // "Another provider" is itself an answer: the agent's `other`, an endpoint the person names, so the key,
                // address and model are drawn at once (CSD-083 `other_provider`). A chip beside it picks a named one.
                vm.edit { c -> c.copy(agent = c.agent.copy(llm = anotherProvider(c.agent.llm, top))) }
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
    // "Another provider" asks in screen order, one field at a time: the key, then its address, then the model (CSD-083
    // `agent_base_url`, `agent_model`). Every other provider draws its fields at once, and an address only where it has none
    // of its own.
    val oneByOne = llm.needsBaseUrl && !llm.keyless
    val addressDrawn = llm.needsBaseUrl && (!oneByOne || llm.apiKey.isNotEmpty())
    val modelDrawn = !oneByOne || (addressDrawn && llm.baseUrl.isNotEmpty())
    if (addressDrawn) {
        Field(
            tag = SetupTags.BASE_URL,
            label = localizedString("mobile.setup_agent_base_url"),
            value = llm.baseUrl,
            onValueChange = { v -> vm.edit { c -> c.copy(agent = c.agent.copy(llm = c.agent.llm.copy(baseUrl = v.trim()))) } },
        )
    }
    if (llm.provider != LOCAL_ON_DEVICE_PROVIDER_ID && modelDrawn) {
        Field(
            tag = SetupTags.MODEL,
            label = localizedString("mobile.setup_agent_model"),
            value = llm.model,
            onValueChange = { v -> vm.edit { c -> c.copy(agent = c.agent.copy(llm = c.agent.llm.copy(model = v.trim()))) } },
            optional = true,
            hint = localizedString("mobile.setup_agent_model_hint"),
        )
    }
    // The provider's models, read as soon as the key is typed (or, for a server the person runs, at its address), and
    // offered under the field, which stays editable while they load (CIRISClient#600). A short wait lets typing settle.
    // With a typed address and a key they come with Test: an address that is half typed is somebody else's.
    val listModels = env.sources.listModels
    LaunchedEffect(llm.provider, llm.apiKey, llm.baseUrl) {
        delay(MODELS_READ_SETTLE_MS)
        vm.readProviderModels(listModels)
    }
    if (modelDrawn) ModelChoices(s, env)
    val validate = env.sources.validateLlm ?: return
    Column {
        SecondaryLink(
            localizedString(if (s.reads.llmValidating) "mobile.setup_testing" else "mobile.setup_agent_test"),
            SetupTags.TEST,
            enabled = !s.reads.llmValidating,
        ) { vm.testLlm(validate, env.sources.listModels) }
        LlmCheckLines(s, env)
    }
}

/**
 * What the check says at the step (CSD-083 `agent_check_wait`, `agent_test_result`, `agent_check_refused`,
 * `agent_check_failed`): the wait with its bound and Stop waiting, valid, a refusal by its reason with the provider's
 * words under it, or no answer. Under every answer that is not valid, the way through without an assistant.
 */
@Composable
private fun LlmCheckLines(s: SetupUiState, env: SetupEnv) {
    val r = s.reads
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    if (r.llmValidating) {
        val line = localizedString("mobile.setup_agent_check_wait", mapOf("seconds" to r.llmCheckBoundS.toString()))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(color = t.brand, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            Text(line, style = type.body, color = t.dim, modifier = Modifier.weight(1f).testable(SetupTags.CHECK_WAIT, line))
        }
        SecondaryLink(localizedString("mobile.setup_agent_check_stop"), SetupTags.CHECK_STOP) { env.vm.stopLlmCheck() }
        return
    }
    val result = r.llmValidation ?: return
    if (result.passes) {
        val line = localizedString("mobile.setup_agent_test_ok")
        Text(line, style = type.body, color = t.ok, modifier = Modifier.testable(SetupTags.TEST_RESULT, line))
        return
    }
    if (!result.answered) {
        val waited = result.waitedS ?: ((r.llmCheckBoundS.takeIf { it > 0 } ?: HOSTED_BOUND_S) + LLM_CHECK_MARGIN_S)
        ErrorLine(localizedString("mobile.setup_agent_check_failed", mapOf("seconds" to waited.toString())), tag = SetupTags.CHECK_FAILED)
    } else {
        val reason = result.refusalReason() ?: LlmCheckReason.OTHER
        val host = result.host?.takeIf { it.isNotBlank() } ?: s.changes.agent.llm.baseUrl.ifBlank { providerLabel(s.changes.agent.llm.provider) }
        val line = localizedString(reason.lineKey(s.changes.agent.llm), mapOf("host" to host))
        val detail = result.detailLine()
        ErrorLine(line, tag = SetupTags.CHECK_REFUSED)
        // The provider's own words, under the reason (the key scrubbed by the agent).
        detail?.let { Text(it, style = type.body, color = t.mute) }
    }
    if (s.changes.path != IdentityPath.OWNER) StepNote(localizedString("mobile.setup_agent_check_way_through"))
}

/** A provider's name as the step draws it, for a line that names it when the agent sent no host. */
private fun providerLabel(id: String): String = SETUP_LLM_PROVIDERS.toMap()[id] ?: id

/** The provider's models after a valid key, under the model field: the field keeps what was typed; a pick fills it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelChoices(s: SetupUiState, env: SetupEnv) {
    val r = s.reads
    when (r.llmModelsRead) {
        ReadStatus.IDLE -> Unit
        // No list: say so, and the field takes a typed name.
        ReadStatus.FAILED -> StepNote(localizedString("mobile.setup_agent_models_failed"))
        ReadStatus.LOADING -> StepNote(localizedString("mobile.setup_agent_models_loading"))
        ReadStatus.OK -> {
            val list = r.llmModels ?: return
            // A saved list comes back for a wrong key too (CIRISAgent#1484): it says so, with the provider's words, and
            // only the check says whether the key works.
            if (!list.isLive) StepNote(listOfNotNull(localizedString("mobile.setup_agent_models_cached"), list.error?.takeIf { it.isNotBlank() }).joinToString(" "))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                list.models.filter { it.id.isNotBlank() }.take(MODELS_SHOWN).forEach { m ->
                    Chip(
                        ChipSpec(
                            label = m.displayName.ifBlank { m.id },
                            tag = "${SetupTags.MODELS}.${m.id}",
                            kind = ChipKind.CHOICE,
                            selected = s.changes.agent.llm.model == m.id,
                            onClick = { env.vm.pickModel(m.id) },
                        )
                    )
                }
            }
        }
    }
}

/** How long the key or address must stand before the model list is asked for it. */
private const val MODELS_READ_SETTLE_MS = 600L

/** How many of the provider's models are offered as chips; the field takes any other. */
private const val MODELS_SHOWN = 12

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Adapters(s: SetupUiState, env: SetupEnv) {
    val r = s.reads
    when (r.adaptersRead) {
        ReadStatus.IDLE, ReadStatus.LOADING -> StepNote(localizedString("mobile.setup_privacy_loading"))
        ReadStatus.FAILED -> StepNote(localizedString("mobile.setup_adapters_error"))
        ReadStatus.OK -> {
            val offered = r.adapters.filter { it.id != "api" && it.id !in s.changes.agent.askedApart }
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
            // One with questions of its own does nothing before they are answered, and setup doesn't ask them: Adapters does.
            offered.filter { it.requires_config && it.id in s.changes.agent.enabledAdapterIds }.takeIf { it.isNotEmpty() }?.let { later ->
                val line = "${later.joinToString(", ") { it.name }}: ${localizedString("setup.adapters_later")}"
                StepNote(line, Modifier.testable(SetupTags.ADAPTERS_LATER, line))
            }
        }
    }
}

@Composable
private fun adaptersSummary(s: SetupUiState): String {
    val on = s.reads.adapters.filter { it.id != "api" && it.id !in s.changes.agent.askedApart && it.id in s.changes.agent.enabledAdapterIds }.map { it.name }
    return if (on.isEmpty()) localizedString("mobile.setup_agent_adapters_none") else on.joinToString(", ")
}
