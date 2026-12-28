package ai.ciris.mobile.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import ai.ciris.mobile.shared.viewmodels.TransitionOutcome
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * Sessions screen for cognitive session management
 * Based on SessionsFragment.kt
 *
 * Features:
 * - Current cognitive state display
 * - Initiate DREAM, PLAY, SOLITUDE sessions
 * - Return to WORK state
 * - Real-time state monitoring
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionsScreen(
    currentState: CognitiveStateReading,
    /** The state is being read, or a request to change it is out: nothing of a state is drawn, and none can be asked for. */
    isLoading: Boolean,
    onInitiateSession: (String) -> Unit,
    onRefresh: () -> Unit,
    /** What the last request came to, when the AI assistant did not take it. */
    transition: TransitionOutcome? = null,
    modifier: Modifier = Modifier
) {
    var showConfirmDialog by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_cognitive_sessions")) },
                // No arrow of its own: the shell's leaves this screen (CSD-149, CIRISClient#734).
                actions = { RefreshAction("btn_sessions_refresh", isLoading, onRefresh) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { paddingValues ->
        val block = agentStateBlock(currentState, isLoading)
        val state = currentState.state.takeIf { block == "populated" }
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .testable("state_sessions_agent_state", block)
                .testableVerticalScroll()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // The state, or why there is none: one of the four, and never a
            // seeded "WORK" about an agent nobody reached (CSD-011, CSD/3 §2.2).
            val failure = currentState.failure
            when {
                block == "loading" ->
                    StateBlock(ListState.Loading, tag = "state_sessions_agent_state__loading", inline = true)
                failure != null -> ReadFailureBlock(failure = failure, tagPrefix = "sessions", refusedTag = null)
                state != null -> CurrentStateBanner(currentState = state)
                else -> {
                    val notNamed = localizedString("mobile.sessions_state_not_named")
                    Text(notNamed, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testable("sessions_state_unknown", notNamed))
                }
            }

            when (transition) {
                is TransitionOutcome.Declined -> {
                    val why = localizedString(transition.textKey)
                    Text(why, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testable("txt_sessions_transition_declined", why))
                }
                TransitionOutcome.Unknown -> {
                    val notKnown = localizedString("mobile.data_act_no_answer")
                    Text(notKnown, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testable("txt_sessions_transition_unknown", notKnown))
                }
                null -> Unit
            }

            // Experimental warning
            val semantic = SemanticColors.Default
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = semantic.surfaceWarning
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = "!",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = semantic.warning
                    )
                    Column {
                        Text(
                            text = localizedString("mobile.sessions_experimental"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = semantic.onWarning
                        )
                        Text(
                            text = localizedString("mobile.sessions_warning"),
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.onWarning
                        )
                    }
                }
            }

            // Session cards
            Text(
                text = localizedString("mobile.sessions_available"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            SessionCard(
                session = "dream",
                title = localizedString("mobile.interact_state_dream"),
                description = localizedString("mobile.sessions_dream_desc"),
                isActive = state == "DREAM",
                isEnabled = state == "WORK",
                onInitiate = { showConfirmDialog = "DREAM" }
            )

            SessionCard(
                session = "play",
                title = localizedString("mobile.interact_state_play"),
                description = localizedString("mobile.sessions_play_desc"),
                isActive = state == "PLAY",
                isEnabled = state == "WORK",
                onInitiate = { showConfirmDialog = "PLAY" }
            )

            SessionCard(
                session = "solitude",
                title = localizedString("mobile.interact_state_solitude"),
                description = localizedString("mobile.sessions_solitude_desc"),
                isActive = state == "SOLITUDE",
                isEnabled = state == "WORK",
                onInitiate = { showConfirmDialog = "SOLITUDE" }
            )

            // Return to work button, from the three it brings the AI assistant back from
            if (state in SESSION_STATES) {
                Button(
                    onClick = { showConfirmDialog = "WORK" },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testableClickable("btn_return_to_work") { showConfirmDialog = "WORK" },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary
                    )
                ) {
                    Text(localizedString("mobile.sessions_return_work"))
                }
            }
        }
    }

    // Confirmation dialog
    showConfirmDialog?.let { targetState ->
        ConfirmSessionDialog(
            targetState = targetState,
            onConfirm = {
                onInitiateSession(targetState)
                showConfirmDialog = null
            },
            onDismiss = { showConfirmDialog = null }
        )
    }
}

@Composable
private fun CurrentStateBanner(
    currentState: String,
    modifier: Modifier = Modifier
) {
    val says = cognitiveStateWord(currentState)
    Card(
        modifier = modifier.fillMaxWidth().testable("txt_sessions_current_state", says),
        colors = CardDefaults.cardColors(
            containerColor = getCurrentStateColor(currentState).copy(alpha = 0.2f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(getCurrentStateColor(currentState))
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = localizedString("mobile.sessions_current"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                )
                Text(
                    text = says,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = getCurrentStateColor(currentState),
                )
            }
        }
    }
}

@Composable
private fun SessionCard(
    session: String,
    title: String,
    description: String,
    isActive: Boolean,
    isEnabled: Boolean,
    onInitiate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = SemanticColors.Default
    Card(
        modifier = modifier.fillMaxWidth().testable("card_sessions_$session", title),
        colors = if (isActive) {
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        } else {
            CardDefaults.cardColors()
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                // Status dot
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(
                            if (isActive) semantic.online else semantic.inactive
                        )
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (isActive) {
                            Surface(
                                color = semantic.success,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.testableResting("chip_sessions_${session}_active", localizedString("mobile.sessions_active"))
                            ) {
                                Text(
                                    text = localizedString("mobile.sessions_active"),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.onSuccess
                                )
                            }
                        }
                    }
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Button(
                onClick = onInitiate,
                enabled = isEnabled,
                modifier = Modifier.testableClickable("btn_sessions_start_$session", enabled = isEnabled) { onInitiate() }
            ) {
                Text(localizedString("mobile.sessions_initiate"))
            }
        }
        if (!isEnabled) {
            val why = localizedString("mobile.sessions_start_needs_work")
            Text(
                text = why,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                    .testable("btn_sessions_start_${session}__reason", why)
            )
        }
    }
}

@Composable
private fun ConfirmSessionDialog(
    targetState: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val (titleKey, messageKey) = when (targetState) {
        "DREAM" -> "mobile.sessions_dialog_dream_title" to "mobile.sessions_dialog_dream_message"
        "PLAY" -> "mobile.sessions_dialog_play_title" to "mobile.sessions_dialog_play_message"
        "SOLITUDE" -> "mobile.sessions_dialog_solitude_title" to "mobile.sessions_dialog_solitude_message"
        "WORK" -> "mobile.sessions_dialog_work_title" to "mobile.sessions_dialog_work_message"
        else -> "mobile.sessions_dialog_change_title" to "mobile.sessions_dialog_change_message"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(localizedString(titleKey)) },
        text = {
            Text(
                if (titleKey == "mobile.sessions_dialog_change_title") {
                    localizedString(messageKey, "state", targetState)
                } else {
                    localizedString(messageKey)
                }
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.testableClickable("btn_confirm_session") { onConfirm() }
            ) {
                Text(localizedString("mobile.common_confirm"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testableClickable("btn_cancel_session") { onDismiss() }
            ) {
                Text(localizedString("mobile.common_cancel"))
            }
        }
    )
}

// Helper functions

/** The three sessions: a start puts the AI assistant into one, and Return to Work brings it back (CSD-011). */
internal val SESSION_STATES = listOf("DREAM", "PLAY", "SOLITUDE")

/**
 * Which state the AI assistant's state is in on this page (CSD-011). The read is asked as the page opens, so a page that holds neither an
 * answer nor a failure has it out. `unknown` is an answer that names no state, and nothing else.
 */
private fun agentStateBlock(reading: CognitiveStateReading, isLoading: Boolean): String = when {
    isLoading || (!reading.answered && reading.failure == null) -> "loading"
    reading.failure != null -> "error"
    reading.state == null -> "unknown"
    else -> "populated"
}

private fun getCurrentStateColor(state: String): Color {
    val semantic = SemanticColors.Default
    return when (state.uppercase()) {
        "WORK" -> semantic.info           // Blue (info)
        "DREAM" -> semantic.accentTertiary // Purple (theme tertiary)
        "PLAY" -> semantic.warning         // Amber/Yellow
        "SOLITUDE" -> semantic.accentSecondary // Cyan (theme secondary)
        "WAKEUP" -> semantic.pending       // Orange/Amber
        "SHUTDOWN" -> semantic.error       // Red
        else -> semantic.inactive
    }
}

/**
 * The agent's cognitive state as last READ, or why it could not be.
 *
 * [state] is null until a read succeeds and again after one fails — the view
 * model used to seed "WORK", so a screen that never reached the agent drew a
 * confident WORK (CSD-011). [answered] with no [state] is an answer that names
 * none. [toString] keeps the caller's log line readable.
 */
data class CognitiveStateReading(
    val state: String? = null,
    val failure: ReadFailure? = null,
    val answered: Boolean = false,
) {
    override fun toString(): String = state ?: (failure?.let { "unread ($it)" } ?: "unread")
}
