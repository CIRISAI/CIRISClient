package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Runtime control screen: pause the AI assistant, walk it on one step at a time, and let it run again (CSD-024).
 * Based on ~/CIRISGUI-Standalone/apps/agui/app/runtime/page.tsx
 *
 * Features:
 * - Pause/Resume/Single-step runtime controls
 * - H3ERE Pipeline visualization (11 step points)
 * - Cognitive state display
 * - Queue depth monitoring
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RuntimeScreen(
    runtimeData: RuntimeData,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onSingleStep: () -> Unit,
    /** The sheet in front of a step opens: what the last press came to is no longer said. */
    onAskStep: () -> Unit,
    onRefresh: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // What the AI assistant said of itself. Nothing of it while a press is out: the press may be changing it.
    val answer = (runtimeData.read as? RuntimeRead.Answered)?.takeUnless { runtimeData.pressing }
    val steps = runtimeData.steps?.takeIf { answer?.paused == true }
    val nextStep = steps?.next ?: NextStep.Unseen

    // A step that carries out an action, or may, is asked about first. The question goes when it is no longer the case.
    val stepNeedsYes = answer?.paused == true && nextStep != NextStep.Thinking
    var askingStep by remember { mutableStateOf(false) }
    LaunchedEffect(stepNeedsYes) { if (!stepNeedsYes) askingStep = false }
    if (askingStep && stepNeedsYes) {
        StepSheet(
            nextStep = nextStep,
            onConfirm = {
                askingStep = false
                onSingleStep()
            },
            onDismiss = { askingStep = false }
        )
    }

    Scaffold(
        modifier = Modifier.testable("state_runtime_processor", runtimeData.stateWord()),
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_runtime_control")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation
                    // there to avoid the prior "back arrow + signet stacked"
                    // bug. Wider viewports (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testableClickable("btn_runtime_back") { onNavigateBack() }
                        ) {
                            Icon(
                                imageVector = CIRISIcons.arrowBack,
                                contentDescription = localizedString("mobile.common_back")
                            )
                        }
                    } else {
                        // Reserve the global signet/back overlay's footprint so the
                        // TopAppBar title doesn't slide underneath it on compact.
                        Spacer(Modifier.width(56.dp))
                    }
                },
                actions = {
                    RefreshAction("btn_runtime_refresh", reading = runtimeData.loading, onRefresh = onRefresh)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { paddingValues ->
        LazyColumn(
            // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
            state = rememberTestableLazyListState(name = "runtime_list"),
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // The AI assistant's state, or why there is none: one of them, and nothing of an earlier answer beside it.
            item {
                if (answer != null) {
                    Column(
                        modifier = Modifier.testable("state_runtime_processor__populated"),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        PipelineControlCard(
                            isPaused = answer.paused,
                            stepNeedsYes = stepNeedsYes,
                            onPause = onPause,
                            onResume = onResume,
                            onSingleStep = onSingleStep,
                            onAskStep = {
                                onAskStep()
                                askingStep = true
                            }
                        )
                        PipelineStatusCard(answer = answer, steps = steps)
                    }
                } else {
                    NoAnswerBlock(runtimeData)
                }
            }

            // What the last press came to, when the AI assistant did not confirm it
            runtimeData.actNote?.let { note ->
                item {
                    ActNoteCard(note)
                }
            }

            // H3ERE Pipeline Visualization
            item {
                H3EREPipelineCard(
                    currentStep = steps?.point,
                    completedSteps = steps?.passed.orEmpty()
                )
            }

            // Instructions
            item {
                InstructionsCard()
            }
        }
    }
}

/** Why nothing of the AI assistant is drawn: a read or a press is out, it would not say, or it was not reached. */
@Composable
private fun NoAnswerBlock(data: RuntimeData) {
    val read = data.read
    when {
        data.pressing -> StateBlock(ListState.Loading, tag = "state_runtime_processor__loading") {
            Text(
                text = localizedString("mobile.files_act_working"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        read == RuntimeRead.Pending -> StateBlock(ListState.Loading, tag = "state_runtime_processor__loading")
        read == RuntimeRead.Forbidden -> RefusedBlock("txt_runtime_forbidden", localizedString("mobile.interact_runtime_unreadable"))
        read == RuntimeRead.Held -> RefusedBlock("txt_runtime_held", localizedString("notice.stop.text"))
        read is RuntimeRead.Lapsed ->
            StateBlock(ListState.Empty(localizedString(read.textKey), glyph = GlyphName.LOCK), tag = "state_runtime_processor__lapsed")
        read is RuntimeRead.NotRead -> ReadFailureBlock(
            failure = read.failure,
            tagPrefix = "state_runtime_processor_",
            refusedTag = "state_runtime_processor__refused",
            notOnThisNode = localizedString("mobile.runtime_not_on_this_node"),
        )
    }
}

/** The AI assistant answered, and would not say. [tag] is the line that says why. */
@Composable
private fun RefusedBlock(tag: String, words: String) {
    Column(modifier = Modifier.testable("state_runtime_processor__refused")) {
        StateBlock(ListState.Empty(words, glyph = GlyphName.LOCK), tag = tag)
    }
}

/** What the last press came to: a no with its reason, or that nobody knows. */
@Composable
private fun ActNoteCard(note: RuntimeActNote) {
    val words = when (note) {
        RuntimeActNote.Unconfirmed -> localizedString("mobile.interact_runtime_unconfirmed")
        is RuntimeActNote.Declined -> {
            val mayNot = (note.why as? AnsweredError)?.status == 403
            localizedString(
                when (note.act) {
                    RuntimeAct.PAUSE -> "mobile.interact_pause_refused"
                    RuntimeAct.RESUME -> "mobile.interact_resume_refused"
                    RuntimeAct.STEP -> "mobile.runtime_step_refused"
                },
                "reason", if (mayNot) localizedString("mobile.interact_runtime_unreadable") else declinedReason(note.why)
            )
        }
    }
    val colors = SemanticColors.Default
    Card(
        modifier = Modifier.fillMaxWidth().testable("txt_runtime_act_note", words),
        colors = CardDefaults.cardColors(
            containerColor = colors.warning.copy(alpha = 0.1f)
        )
    ) {
        Text(
            text = words,
            modifier = Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

/** Asked before a step that carries out an action, or may: nothing takes an action back. */
@Composable
private fun StepSheet(nextStep: NextStep, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmSheet(
        title = localizedString("mobile.runtime_step_sheet_title"),
        facts = listOf(
            ConfirmFact(
                localizedString("mobile.runtime_next_action"),
                if (nextStep is NextStep.Action) actionName(nextStep.action) else localizedString("mobile.runtime_next_action_unseen")
            ),
            ConfirmFact(localizedString("mobile.adapter_remove_fact_what"), localizedString("mobile.runtime_step_sheet_what")),
            ConfirmFact(localizedString("mobile.adapter_remove_fact_who"), localizedString("mobile.runtime_step_sheet_who"))
        ),
        confirmLabel = localizedString("mobile.runtime_step"),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        tagPrefix = "runtime_step_sheet",
        note = localizedString("mobile.data_no_undo")
    )
}

@Composable
private fun PipelineControlCard(
    isPaused: Boolean,
    stepNeedsYes: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onSingleStep: () -> Unit,
    onAskStep: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = localizedString("mobile.runtime_pipeline_control"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                // Status indicator
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val colors = SemanticColors.Default
                    val color = if (isPaused) colors.warning else colors.success
                    val word = localizedString(if (isPaused) "mobile.runtime_paused" else "mobile.runtime_running")
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(color)
                    )
                    Text(
                        text = word,
                        modifier = Modifier.testableResting(tag = "chip_runtime_processor_state", text = word),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = color
                    )
                }
            }

            // Control buttons: only those that apply to what the AI assistant said
            val colors = SemanticColors.Default
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isPaused) {
                    Button(
                        onClick = onPause,
                        modifier = Modifier
                            .weight(1f)
                            .testableWithHandler("btn_runtime_pause") { onPause() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.warning
                        )
                    ) {
                        Text(localizedString("mobile.runtime_pause"))
                    }
                } else {
                    Button(
                        onClick = onResume,
                        modifier = Modifier
                            .weight(1f)
                            .testableWithHandler("btn_runtime_resume") { onResume() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.success
                        )
                    ) {
                        Text(localizedString("mobile.runtime_resume"))
                    }

                    val onStep = if (stepNeedsYes) onAskStep else onSingleStep
                    Button(
                        onClick = onStep,
                        modifier = Modifier
                            .weight(1f)
                            .testableWithHandler(if (stepNeedsYes) "btn_runtime_step_ask" else "btn_runtime_step") { onStep() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.info
                        )
                    ) {
                        Icon(
                            imageVector = CIRISIcons.play,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(localizedString("mobile.runtime_step"))
                    }
                }
            }
        }
    }
}

@Composable
private fun PipelineStatusCard(
    answer: RuntimeRead.Answered,
    steps: StepsTaken?,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = localizedString("mobile.runtime_pipeline_status"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            val colors = SemanticColors.Default
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                // Cognitive State
                StatusMetric(
                    label = localizedString("system.system_cognitive_state"),
                    value = cognitiveStateWord(answer.cognitiveState),
                    color = getCognitiveStateColor(answer.cognitiveState),
                    tag = "txt_runtime_cognitive_state",
                )

                // Queue Depth
                StatusMetric(
                    label = localizedString("system.system_queue_depth"),
                    value = answer.queueDepth?.toString() ?: NOT_READ,
                    color = MaterialTheme.colorScheme.onSurface,
                    tag = "stat_runtime_queue_depth",
                )
            }

            // Where the last step of this visit stopped, and what it cost; an AI assistant that did not say gets a dash
            if (steps != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    // Current Step
                    StatusMetric(
                        label = localizedString("mobile.runtime_current_step"),
                        value = steps.point?.let { point -> pipelineSteps().toMap()[point] ?: point } ?: NOT_READ,
                        color = colors.info,
                        tag = "txt_runtime_step_point",
                    )

                    // Step Time
                    StatusMetric(
                        label = localizedString("mobile.runtime_step_time"),
                        value = steps.timeMs?.let { localizedString("mobile.runtime_time", mapOf("ms" to it.toString())) } ?: NOT_READ,
                        color = colors.success,
                        tag = "txt_runtime_step_time",
                    )

                    // The action the next step carries out
                    if (steps.next is NextStep.Action) {
                        StatusMetric(
                            label = localizedString("mobile.runtime_next_action"),
                            value = actionName(steps.next.action),
                            color = colors.warning,
                            tag = "txt_runtime_next_action",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusMetric(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
    tag: String? = null,
) {
    Column(
        modifier = if (tag != null) modifier.testable(tag, value) else modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun H3EREPipelineCard(
    currentStep: String?,
    completedSteps: Set<String>,
    modifier: Modifier = Modifier
) {
    val colors = SemanticColors.Default
    Card(modifier = modifier.fillMaxWidth().testable("card_runtime_pipeline")) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = localizedString("mobile.runtime_h3ere"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            // Pipeline steps visualization - 11 step points
            // H3ERE: 7 core steps + 2 optional recursive + setup + completion
            val steps = pipelineSteps()

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                steps.forEach { (stepKey, stepName) ->
                    val isCurrent = currentStep == stepKey
                    val isCompleted = completedSteps.contains(stepKey)
                    val isRecursive = stepKey.contains("RECURSIVE")

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isCurrent) colors.info.copy(alpha = 0.2f)
                                else if (isCompleted) colors.success.copy(alpha = 0.1f)
                                else Color.Transparent,
                                shape = RoundedCornerShape(4.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Status indicator
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isCurrent -> colors.info
                                        isCompleted -> colors.success
                                        else -> colors.inactive
                                    }
                                )
                        )

                        // Step name
                        Text(
                            text = stepName,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                            color = when {
                                isCurrent -> colors.info
                                isCompleted -> colors.success
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )

                        // Conditional badge for recursive steps
                        if (isRecursive) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = colors.warning.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = localizedString("mobile.runtime_conditional"),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.warning
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = localizedString("mobile.runtime_note"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun InstructionsCard(
    modifier: Modifier = Modifier
) {
    val colors = SemanticColors.Default
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = colors.info.copy(alpha = 0.1f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = localizedString("mobile.runtime_how_to"),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = colors.info
            )

            val instructions = listOf(
                localizedString("mobile.runtime_instruction_2"),
                localizedString("mobile.runtime_instruction_4")
            )

            instructions.forEachIndexed { index, instruction ->
                Text(
                    text = "${index + 1}. $instruction",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.info.copy(alpha = 0.8f)
                )
            }
        }
    }
}

// Helper functions

private fun getCognitiveStateColor(state: String?): Color {
    val colors = SemanticColors.Default
    return when (state?.uppercase()) {
        "WORK" -> colors.success
        "PLAY" -> colors.info
        "SOLITUDE", "DREAM" -> colors.warning
        "WAKEUP", "SHUTDOWN" -> colors.warning
        else -> colors.inactive
    }
}

/** The AI assistant's step points in their order, each with its name in the person's language. */
@Composable
private fun pipelineSteps(): List<Pair<String, String>> = listOf(
    "START_ROUND" to localizedString("mobile.step_start_round"),
    "GATHER_CONTEXT" to localizedString("mobile.step_gather_context"),
    "PERFORM_DMAS" to localizedString("mobile.step_perform_dmas"),
    "PERFORM_ASPDMA" to localizedString("mobile.step_perform_aspdma"),
    "CONSCIENCE_EXECUTION" to localizedString("mobile.step_conscience_execution"),
    "RECURSIVE_ASPDMA" to localizedString("mobile.step_recursive_aspdma"),
    "RECURSIVE_CONSCIENCE" to localizedString("mobile.step_recursive_conscience"),
    "FINALIZE_ACTION" to localizedString("mobile.step_finalize_action"),
    "PERFORM_ACTION" to localizedString("mobile.step_perform_action"),
    "ACTION_COMPLETE" to localizedString("mobile.step_action_complete"),
    "ROUND_COMPLETE" to localizedString("mobile.step_round_complete")
)

/** The name of an action the AI assistant chose; one this app has no word for is said as it was sent. */
@Composable
private fun actionName(action: String): String = when (action) {
    "observe" -> localizedString("mobile.interact_action_observe")
    "speak" -> localizedString("mobile.interact_action_speak")
    "tool" -> localizedString("mobile.interact_action_tool")
    "reject" -> localizedString("mobile.interact_action_reject")
    "ponder" -> localizedString("mobile.interact_action_ponder")
    "defer" -> localizedString("mobile.interact_action_defer")
    "memorize" -> localizedString("mobile.interact_action_memorize")
    "recall" -> localizedString("mobile.interact_action_recall")
    "forget" -> localizedString("mobile.interact_action_forget")
    "task_complete" -> localizedString("mobile.interact_action_task_complete")
    else -> action
}

// Data classes

/** What the last read of the AI assistant's runtime came to: exactly one of these (CSD-024). */
sealed interface RuntimeRead {
    /** Not asked yet. */
    data object Idle : RuntimeRead

    /** Asked, and not answered yet. */
    data object Pending : RuntimeRead

    data class Answered(
        val paused: Boolean,
        /** Null when the answer named none: never a default "WORK". */
        val cognitiveState: String?,
        /** Null when the answer carried none: never a default 0. */
        val queueDepth: Int?,
    ) : RuntimeRead

    /** This sign-in may neither see nor change it (a 403). */
    data object Forbidden : RuntimeRead

    /** The owner's stop stands (a 423). */
    data object Held : RuntimeRead

    /** The session ended (a 401). [textKey] is the sentence that says so. */
    data class Lapsed(val textKey: String) : RuntimeRead

    /** No answer about the runtime, and why. */
    data class NotRead(val failure: ReadFailure) : RuntimeRead

    /** Any answer but "paused" ends what the steps of this visit left. No answer, or "asked too often", ends nothing. */
    val endsSteps: Boolean
        get() = when (this) {
            Idle, Pending -> false
            is Answered -> !paused
            is NotRead -> failure is ReadFailure.NotOnThisNode
            Forbidden, Held, is Lapsed -> true
        }
}

/** What a person can press. */
enum class RuntimeAct { PAUSE, RESUME, STEP }

/** What the last press came to, when the AI assistant did not confirm it. */
sealed interface RuntimeActNote {
    /** It said no. [why] is its answer. */
    data class Declined(val act: RuntimeAct, val why: Throwable) : RuntimeActNote

    /** No answer: it may have been done. */
    data object Unconfirmed : RuntimeActNote
}

/** What the next step does, as the last step's answer said it. */
sealed interface NextStep {
    /** Nothing says: no step was answered yet, or the answer did not say where it stopped. It may carry out an action. */
    data object Unseen : NextStep

    /** It only thinks. */
    data object Thinking : NextStep

    /** It carries out [action], the word the AI assistant gave. */
    data class Action(val action: String) : NextStep
}

/** Where the steps of this visit left the AI assistant, for as long as it is read as paused. */
data class StepsTaken(
    /** Where the last one stopped; null when its answer did not say. */
    val point: String?,
    val timeMs: Long?,
    /** Every step point named so far. */
    val passed: Set<String>,
    val next: NextStep,
)

/**
 * Runtime data model: what one visit of the page has read and pressed.
 */
data class RuntimeData(
    val read: RuntimeRead = RuntimeRead.Idle,
    val steps: StepsTaken? = null,
    val actNote: RuntimeActNote? = null,
    /** A press is on its way. */
    val pressing: Boolean = false,
) {
    /** A read is out, or a press, which may be changing what was read. */
    val loading: Boolean get() = pressing || read == RuntimeRead.Pending

    /** What the page's own tag says, by CSD-024's names. */
    fun stateWord(): String = when {
        loading -> "loading"
        read is RuntimeRead.Answered -> "populated"
        read == RuntimeRead.Forbidden || read == RuntimeRead.Held -> "refused"
        read is RuntimeRead.Lapsed -> "lapsed"
        read is RuntimeRead.NotRead -> read.failure.stateWord()
        else -> "idle"
    }
}
