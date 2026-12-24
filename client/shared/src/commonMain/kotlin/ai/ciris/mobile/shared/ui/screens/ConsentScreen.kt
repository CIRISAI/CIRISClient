package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import androidx.compose.ui.unit.dp
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * Consent management screen for GDPR/privacy controls
 * Based on CIRISGUI-Standalone/apps/agui/app/consent/page.tsx
 *
 * Features:
 * - Current consent status display
 * - Consent stream selection (TEMPORARY, PARTNERED, ANONYMOUS)
 * - Impact dashboard for partnered/anonymous users
 * - Consent audit trail
 * - Partnership request flow
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConsentScreen(
    consentData: ConsentScreenData,
    isLoading: Boolean,
    onStreamSelect: (String) -> Unit,
    onRequestPartnership: () -> Unit,
    onRefresh: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    // The partnership queue (CSD-054 §7): requests waiting on this agent. Null
    // hides the section (a caller that has not wired it).
    partnershipQueue: ai.ciris.mobile.shared.models.PartnershipQueue? = null,
    partnershipOptions: ai.ciris.mobile.shared.models.AgentRead<ai.ciris.mobile.shared.models.PartnershipOptionsDto>? = null,
    partnershipHistories: Map<String, ai.ciris.mobile.shared.models.AgentRead<ai.ciris.mobile.shared.models.PartnershipHistoryDto>?> = emptyMap(),
    onTogglePartnershipHistory: (String) -> Unit = {},
) {
    var showStreamConfirmDialog by remember { mutableStateOf<String?>(null) }

    Scaffold(
        modifier = Modifier.testable("state_consent_record", recordState(consentData, isLoading)),
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_consent_management")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation
                    // there to avoid the prior "back arrow + signet stacked"
                    // bug. Wider viewports (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testableClickable("btn_consent_back") { onNavigateBack() }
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
                    IconButton(
                        onClick = onRefresh,
                        enabled = !isLoading,
                        modifier = Modifier.testableClickable("btn_consent_refresh", enabled = !isLoading) { onRefresh() }
                    ) {
                        Icon(
                            imageVector = CIRISIcons.refresh,
                            contentDescription = localizedString("mobile.common_refresh")
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { paddingValues ->
        if (isLoading && !consentData.hasConsent && consentData.readFailure == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .testable("consent_loading"),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
                state = rememberTestableLazyListState(name = "consent_list"),
                modifier = modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // A read that failed, or that this node has no route for, is
                // said ALONE. Nothing below may draw: "no consent record" is a
                // claim about the person, and nobody asked (CSD-054).
                consentData.readFailure?.let { failure ->
                    item {
                        ReadFailureBlock(
                            failure = failure,
                            tagPrefix = "consent",
                            refusedTag = "state_consent_record__refused",
                            notOnThisNode = localizedString("mobile.consent_not_on_this_node"),
                        )
                    }
                    return@LazyColumn
                }

                // Current status banner
                item {
                    CurrentConsentBanner(
                        currentStream = consentData.currentStream,
                        expiresAt = consentData.expiresAt,
                        partnershipPending = consentData.partnershipPending,
                        modifier = Modifier.testable("card_consent_status"),
                    )
                }

                // No consent notice
                if (!consentData.hasConsent) {
                    item {
                        Box(modifier = Modifier.testable("consent_none")) {
                            NoConsentNotice()
                        }
                    }
                }

                // Partnership pending notice
                if (consentData.partnershipPending) {
                    item {
                        PartnershipPendingBanner(Modifier.testable("txt_consent_pending", localizedString("consent_pending_title")))
                    }
                }

                // Consent notes
                item {
                    ConsentInfoCard()
                }

                // Stream selection
                item {
                    Text(
                        text = localizedString("consent_choose_stream"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                items(consentData.availableStreams) { stream ->
                    StreamCard(
                        stream = stream,
                        isActive = stream.id == consentData.currentStream,
                        onSelect = {
                            if (stream.id == "partnered") {
                                onRequestPartnership()
                            } else {
                                showStreamConfirmDialog = stream.id
                            }
                        },
                        modifier = Modifier.testable("row_consent_stream.${stream.id}", stream.name),
                    )
                }

                // Impact dashboard (for partnered/anonymous users)
                if (consentData.currentStream in listOf("partnered", "anonymous") && consentData.impactData != null) {
                    item {
                        ImpactDashboardCard(impact = consentData.impactData, modifier = Modifier.testable("card_consent_impact"))
                    }
                }

                // Audit trail
                if (consentData.auditEntries.isNotEmpty()) {
                    item {
                        Text(
                            text = localizedString("consent_history"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    item {
                        AuditTrailCard(entries = consentData.auditEntries)
                    }
                }

                // The partnership queue (CSD-054 §7) — who is waiting on this
                // agent's answer, and why nobody here gives it for the agent.
                partnershipQueue?.let { queue ->
                    item {
                        ConsentPartnershipSection(
                            options = partnershipOptions,
                            queue = queue,
                            histories = partnershipHistories,
                            onToggleHistory = onTogglePartnershipHistory,
                        )
                    }
                }

                // Privacy notice
                item {
                    Text(
                        text = localizedString("consent_view_only"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp)
                    )
                }
            }
        }
    }

    // Changing the stream is an outward act, and leaving PARTNERED is not an
    // undo: the agent severs the identity at once and lets what it learned
    // fade over 90 days (routes/consent.py:293-297). Three facts, two buttons
    // (CSD-054 §7): who, what changes, who signs — and nobody signs, because
    // the agent files an unsigned record under a sign-in id (CIRISServer#423).
    // tagPrefix "stream" keeps btn_stream_confirm / btn_stream_cancel.
    showStreamConfirmDialog?.let { streamId ->
        val stream = consentData.availableStreams.find { it.id == streamId }
        val leavingPartnered = consentData.currentStream == "partnered"
        ConfirmSheet(
            title = localizedString("consent_change_title"),
            facts = listOf(
                ConfirmFact(
                    localizedString("mobile.consent_stream_fact_who"),
                    localizedString(
                        "mobile.consent_stream_fact_who_value",
                        mapOf("from" to (consentData.currentStream ?: localizedString("mobile.consent_stream_none")).uppercase()),
                    ),
                ),
                ConfirmFact(
                    localizedString("mobile.consent_stream_fact_changes"),
                    when {
                        leavingPartnered -> localizedString(
                            "mobile.consent_stream_leave_partnered",
                            mapOf("stream" to (stream?.name ?: streamId)),
                        )
                        streamId == "anonymous" -> localizedString("mobile.consent_switch_anonymous")
                        streamId == "temporary" -> localizedString("mobile.consent_switch_temporary")
                        else -> localizedString("mobile.consent_switch_stream", mapOf("stream" to (stream?.name ?: streamId)))
                    },
                ),
                ConfirmFact(
                    localizedString("mobile.consent_stream_fact_signs"),
                    localizedString("mobile.consent_stream_fact_signs_value"),
                ),
            ),
            confirmLabel = localizedString("consent_switch_stream_button"),
            onConfirm = {
                onStreamSelect(streamId)
                showStreamConfirmDialog = null
            },
            onDismiss = { showStreamConfirmDialog = null },
            destructive = leavingPartnered,
            tagPrefix = "stream",
        )
    }
}

/**
 * The consent record's state, as CSD-054 names it. The screen is told one flag for a read, a stream change and a
 * request, so each is `loading`. An answer always lists the streams: none means nothing has answered yet.
 */
private fun recordState(data: ConsentScreenData, isLoading: Boolean): String = when {
    isLoading -> "loading"
    data.readFailure != null -> data.readFailure.stateWord()
    data.hasConsent -> "populated"
    data.availableStreams.isEmpty() -> "idle"
    else -> "empty"
}

@Composable
private fun CurrentConsentBanner(
    currentStream: String?,
    expiresAt: String?,
    partnershipPending: Boolean,
    modifier: Modifier = Modifier
) {
    val streamColor = getStreamColor(currentStream)
    val streamIcon = getStreamIcon(currentStream)

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = streamColor.copy(alpha = 0.15f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                streamIcon,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
                tint = streamColor
            )

            Spacer(modifier = Modifier.width(16.dp))

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = (currentStream?.uppercase() ?: "NONE") + " Mode",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = streamColor
                )

                if (currentStream == "temporary" && expiresAt != null) {
                    Text(
                        text = localizedString("consent_expires", mapOf("date" to expiresAt)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (partnershipPending) {
                    Text(
                        text = localizedString("consent_partnership_pending"),
                        style = MaterialTheme.typography.bodySmall,
                        color = SemanticColors.Default.warning
                    )
                }
            }
        }
    }
}

@Composable
private fun NoConsentNotice(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = SemanticColors.Default.surfaceWarning
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = localizedString("consent_not_created"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = SemanticColors.Default.onWarning
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = localizedString("consent_not_created_desc"),
                style = MaterialTheme.typography.bodyMedium,
                color = SemanticColors.Default.onWarning
            )
        }
    }
}

@Composable
private fun PartnershipPendingBanner(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = SemanticColors.Default.surfaceSuccess
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = localizedString("consent_pending_title"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = SemanticColors.Default.onSuccess
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = localizedString("consent_pending_desc"),
                style = MaterialTheme.typography.bodyMedium,
                color = SemanticColors.Default.onSuccess
            )
        }
    }
}

@Composable
private fun ConsentInfoCard(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = localizedString("consent_about_title"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = localizedString("consent_about_desc"),
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = localizedString("consent_streams_desc"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StreamCard(
    stream: ConsentStreamInfo,
    isActive: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (isActive) MaterialTheme.colorScheme.primary else Color.Transparent

    Card(
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = if (isActive) 2.dp else 0.dp,
                color = borderColor,
                shape = RoundedCornerShape(12.dp)
            ),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive)
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
            else
                MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                getStreamIcon(stream.id),
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = getStreamColor(stream.id)
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stream.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = stream.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp)
            )

            // Benefits list
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                stream.benefits.forEach { benefit ->
                    Text(
                        text = benefit,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            // Duration info
            stream.durationDays?.let { days ->
                Text(
                    text = localizedString("consent_duration", mapOf("days" to days.toString())),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (stream.requiresApproval) {
                Text(
                    text = localizedString("consent_requires_approval"),
                    style = MaterialTheme.typography.labelSmall,
                    color = SemanticColors.Default.warning
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onSelect,
                enabled = !isActive,
                modifier = Modifier
                    .fillMaxWidth()
                    .testableClickable("btn_stream_${stream.id}", enabled = !isActive) { onSelect() },
                colors = if (isActive) {
                    ButtonDefaults.buttonColors(
                        containerColor = Color.Gray,
                        contentColor = Color.White
                    )
                } else {
                    ButtonDefaults.buttonColors()
                }
            ) {
                Text(
                    when {
                        isActive -> localizedString("consent_current_stream")
                        stream.id == "partnered" -> localizedString("consent_request_partnership")
                        else -> localizedString("consent_switch_stream_button")
                    }
                )
            }
        }
    }
}

@Composable
private fun ImpactDashboardCard(
    impact: ConsentImpactData,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = localizedString("consent_impact"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                val interactionsLabel = localizedString("consent_interactions")
                val patternsLabel = localizedString("consent_patterns")
                val usersHelpedLabel = localizedString("consent_users_helped")
                val scoreLabel = localizedString("consent_score")

                ImpactMetric(
                    value = impact.totalInteractions.toString(),
                    label = interactionsLabel,
                    color = MaterialTheme.colorScheme.primary,
                    tag = "stat_consent_interactions"
                )
                ImpactMetric(
                    value = impact.patternsContributed.toString(),
                    label = patternsLabel,
                    color = SemanticColors.Default.success,
                    tag = "stat_consent_patterns"
                )
                ImpactMetric(
                    value = impact.usersHelped.toString(),
                    label = usersHelpedLabel,
                    color = SemanticColors.Default.info,
                    tag = "stat_consent_helped"
                )
                ImpactMetric(
                    value = "${((impact.impactScore * 10).toInt() / 10.0)}",
                    label = scoreLabel,
                    color = SemanticColors.Default.accentSecondary,
                    tag = "stat_consent_score"
                )
            }
        }
    }
}

@Composable
private fun ImpactMetric(
    value: String,
    label: String,
    color: Color,
    tag: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.testable(tag, value),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AuditTrailCard(
    entries: List<ConsentAuditEntryData>,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            entries.forEach { entry ->
                val change = "${entry.previousStream} -> ${entry.newStream}"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("row_consent_audit.${entry.entryId}", change)
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = change,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = entry.reason ?: localizedString("consent_reason_none"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = entry.timestamp,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = localizedString("consent_by", mapOf("user" to entry.initiatedBy)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (entry != entries.last()) {
                    HorizontalDivider()
                }
            }
        }
    }
}

// Helper functions
private fun getStreamColor(stream: String?): Color {
    return when (stream?.lowercase()) {
        "temporary" -> SemanticColors.Default.warning // Yellow/Amber
        "partnered" -> SemanticColors.Default.success // Green
        "anonymous" -> SemanticColors.Default.info // Blue
        else -> SemanticColors.Default.inactive // Gray
    }
}

private fun getStreamIcon(stream: String?): ImageVector {
    return when (stream?.lowercase()) {
        "temporary" -> CIRISIcons.shield      // Shield
        "partnered" -> CIRISIcons.trust       // Partnership/handshake
        "anonymous" -> CIRISIcons.person      // Person silhouette
        else -> CIRISIcons.task               // Clipboard/task
    }
}

// Data classes

data class ConsentScreenData(
    /** Why the consent read produced no answer; null after a success (CSD-054). */
    val readFailure: ReadFailure? = null,
    val hasConsent: Boolean = false,
    val currentStream: String? = null,
    val expiresAt: String? = null,
    val partnershipPending: Boolean = false,
    val availableStreams: List<ConsentStreamInfo> = emptyList(),
    val impactData: ConsentImpactData? = null,
    val auditEntries: List<ConsentAuditEntryData> = emptyList()
)

data class ConsentStreamInfo(
    val id: String,
    val name: String,
    val description: String,
    val durationDays: Int? = null,
    val autoForget: Boolean = false,
    val learningEnabled: Boolean = false,
    val identityRemoved: Boolean = false,
    val requiresApproval: Boolean = false,
    val benefits: List<String> = emptyList()
)

data class ConsentImpactData(
    val totalInteractions: Int = 0,
    val patternsContributed: Int = 0,
    val usersHelped: Int = 0,
    val impactScore: Double = 0.0
)

data class ConsentAuditEntryData(
    val entryId: String,
    val timestamp: String,
    val previousStream: String,
    val newStream: String,
    val initiatedBy: String,
    val reason: String? = null
)
