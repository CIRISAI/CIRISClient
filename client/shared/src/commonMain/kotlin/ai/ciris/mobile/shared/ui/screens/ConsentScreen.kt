package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.primitives.OffReason
import ai.ciris.mobile.shared.ui.primitives.OutcomeLine
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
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
import ai.ciris.mobile.shared.ceg.messageTime
import ai.ciris.mobile.shared.viewmodels.ConsentWriteOutcome
import ai.ciris.mobile.shared.viewmodels.partnershipCategories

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
    /** What the last change or request came to when it was not done; null when it was. */
    writeOutcome: ConsentWriteOutcome? = null,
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
                    RefreshAction("btn_consent_refresh", reading = isLoading, onRefresh = onRefresh)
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
        // While a read or a write is out nothing of the last answer is drawn: the block says that it is loading (CSD5 L3).
        val state = recordState(consentData, isLoading)
        val answered = state == "populated" || state == "empty"
        LazyColumn(
            // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
            state = rememberTestableLazyListState(name = "consent_list"),
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // What the last act came to stands first: the list starts at its top again once the act is over.
            writeOutcome?.let { item { WriteOutcomeLine(it) } }

            if (state == "loading") {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 64.dp)
                            .testable("consent_loading"),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            // A read that failed, or that this node has no route for, is
            // said ALONE. Nothing below may draw: "no consent record" is a
            // claim about the person, and nobody asked (CSD-054).
            consentData.readFailure?.takeIf { !isLoading }?.let { failure ->
                item {
                    ReadFailureBlock(
                        failure = failure,
                        tagPrefix = "consent",
                        refusedTag = "state_consent_record__refused",
                        notOnThisNode = localizedString("mobile.consent_not_on_this_node"),
                    )
                }
            }
            if (!answered) return@LazyColumn

            // The current stream, only where there is a record; without one the true empty says so.
            if (consentData.hasConsent) {
                item {
                    val stream = streamName(consentData, consentData.currentStream)
                    val expires = consentData.expiresAt?.let { localizedString("mobile.consent_expires", mapOf("date" to messageTime(it))) }
                    // No day it is so since: the one the AI assistant sends is the first consent's and stays through a change
                    // of stream. The history below dates each change.
                    CurrentConsentBanner(
                        currentStream = consentData.currentStream,
                        streamName = stream,
                        expires = expires,
                        partnershipPending = consentData.partnershipPending,
                        modifier = Modifier.testable("card_consent_status", listOfNotNull(stream, expires).joinToString("\n")),
                    )
                }
            } else {
                item {
                    Box(modifier = Modifier.testable("consent_none")) {
                        NoConsentNotice()
                    }
                }
            }

            // The person's own partnership request: waiting, answered, or not known.
            if (consentData.partnershipPending) {
                item {
                    PartnershipPendingBanner(Modifier.testable("txt_consent_pending", localizedString("mobile.consent_pending_title")))
                }
            }
            when (consentData.partnership) {
                PartnershipAnswer.NONE, PartnershipAnswer.PENDING -> null
                PartnershipAnswer.ACCEPTED -> "mobile.consent_partnership_accepted"
                PartnershipAnswer.DECLINED -> "mobile.consent_partnership_declined"
                PartnershipAnswer.UNDECIDED -> "mobile.consent_partnership_undecided"
            }?.let { key -> item { OutcomeLine(localizedString(key), "txt_consent_partnership_answer") } }
            if (consentData.partnershipUnread != null) {
                item { OutcomeLine(localizedString("mobile.consent_partnership_unread"), "txt_consent_partnership_unread") }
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
                // A request names the categories the AI assistant itself says a partnership covers: none, no request.
                val unnamed = stream.id == "partnered" && partnershipCategories(partnershipOptions) == null
                StreamCard(
                    stream = stream,
                    name = streamName(consentData, stream.id),
                    isActive = stream.id == consentData.currentStream,
                    noRequest = when {
                        !unnamed -> null
                        partnershipOptions == null -> localizedString("mobile.state_loading")
                        else -> localizedString("mobile.consent_partner_unread")
                    },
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
            consentData.impactUnread?.let {
                item { NotReadPart(localizedString("consent_impact"), it, "txt_consent_impact_unread") }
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
                    AuditTrailCard(entries = consentData.auditEntries, nameOf = { streamName(consentData, it) })
                }
            }
            consentData.auditUnread?.let {
                item { NotReadPart(localizedString("consent_history"), it, "txt_consent_audit_unread") }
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
                    text = localizedString("mobile.consent_view_only"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp)
                )
            }
        }
    }

    // Leaving PARTNERED is not an undo: being partnered again takes a new
    // request that the agent accepts. The change itself deletes nothing and
    // starts no decay; only POST /v1/consent/revoke does, and this page never
    // calls it (CSD-054 §2.1). Three facts, two buttons: who, what changes,
    // who signs — and nobody signs, because the agent files an unsigned
    // record under a sign-in id (CIRISServer#423).
    // tagPrefix "stream" keeps btn_stream_confirm / btn_stream_cancel.
    showStreamConfirmDialog?.let { streamId ->
        val name = streamName(consentData, streamId)
        val leavingPartnered = consentData.currentStream == "partnered"
        ConfirmSheet(
            title = localizedString("consent_change_title"),
            facts = listOf(
                ConfirmFact(
                    localizedString("mobile.consent_stream_fact_who"),
                    localizedString(
                        "mobile.consent_stream_fact_who_value",
                        mapOf("from" to streamName(consentData, consentData.currentStream)),
                    ),
                ),
                ConfirmFact(
                    localizedString("mobile.consent_stream_fact_changes"),
                    when {
                        leavingPartnered -> localizedString(
                            "mobile.consent_leave_partnered",
                            mapOf("stream" to name),
                        )
                        streamId == "anonymous" -> localizedString("mobile.consent_switch_anonymous")
                        streamId == "temporary" -> localizedString("mobile.consent_switch_temporary")
                        else -> localizedString("mobile.consent_switch_stream", mapOf("stream" to name))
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

/** A stream's name in the person's language. One the app doesn't know keeps the name the AI assistant gave it. */
@Composable
private fun streamName(data: ConsentScreenData, id: String?): String = when (id?.lowercase()) {
    null -> localizedString("mobile.consent_stream_none")
    "temporary" -> localizedString("mobile.consent_stream_temporary")
    "partnered" -> localizedString("mobile.consent_stream_partnered")
    "anonymous" -> localizedString("mobile.consent_stream_anonymous")
    else -> data.availableStreams.find { it.id == id }?.name ?: id
}

/** What a stream means for the person, by the flags the AI assistant sends with it, as bundle keys. */
internal fun streamFacts(stream: ConsentStreamInfo): List<String> = listOfNotNull(
    if (stream.learningEnabled) "mobile.consent_learns" else "mobile.consent_learns_not",
    "mobile.consent_forgets".takeIf { stream.autoForget },
    "mobile.consent_no_identity".takeIf { stream.identityRemoved },
)

/** A change or a request that was not done, or that nobody knows of. */
@Composable
private fun WriteOutcomeLine(outcome: ConsentWriteOutcome) = when (outcome) {
    is ConsentWriteOutcome.Refused ->
        OutcomeLine(listOfNotNull(localizedString("mobile.consent_write_refused"), outcome.because).joinToString("\n"), "txt_consent_write_refused")
    ConsentWriteOutcome.NotKnown -> OutcomeLine(localizedString("mobile.data_act_no_answer"), "txt_consent_write_failed")
}

/** A part whose own read was refused or failed: its heading stays, because its absence would say that there is none. */
@Composable
private fun NotReadPart(title: String, failure: ReadFailure, tag: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        OutcomeLine(localizedString((failure as? ReadFailure.Refused)?.textKey ?: "mobile.state_read_failed"), tag)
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
    streamName: String,
    expires: String?,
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
                    text = localizedString("consent_current_stream"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = streamName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = streamColor
                )

                if (expires != null) {
                    Text(
                        text = expires,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (partnershipPending) {
                    Text(
                        text = localizedString("mobile.consent_partnership_pending"),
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
                text = localizedString("mobile.consent_not_created"),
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
                text = localizedString("mobile.consent_pending_title"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = SemanticColors.Default.onSuccess
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = localizedString("mobile.consent_pending_desc"),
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
    name: String,
    isActive: Boolean,
    /** Why no partnership can be asked for now, on the partnered card; null when it can, and on the other two. */
    noRequest: String?,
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
                text = name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = stream.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp)
            )

            // What it means, by the flags the AI assistant sent
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                streamFacts(stream).forEach { fact ->
                    Text(
                        text = localizedString(fact),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            // Duration info
            stream.durationDays?.let { days ->
                Text(
                    text = localizedString("mobile.consent_duration", mapOf("days" to days.toString())),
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

            val on = !isActive && noRequest == null
            if (noRequest != null) OffReason("btn_stream_partnered", off = !isActive, reason = noRequest, maxLines = 4)
            Button(
                onClick = onSelect,
                enabled = on,
                modifier = Modifier
                    .fillMaxWidth()
                    .testableClickable("btn_stream_${stream.id}", enabled = on) { onSelect() },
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
    nameOf: @Composable (String) -> String,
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
                val change = localizedString("mobile.consent_history_row", mapOf("from" to nameOf(entry.previousStream), "to" to nameOf(entry.newStream)))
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
                            text = messageTime(entry.timestamp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = localizedString("mobile.consent_by", mapOf("user" to entry.initiatedBy)),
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

/** What the AI assistant says of the person's own partnership request. An answer that ends one it says once, and then forgets. */
enum class PartnershipAnswer {
    NONE, PENDING, ACCEPTED, DECLINED,

    /** Put off, or broken off: the request is over and nothing was decided. */
    UNDECIDED,
}

data class ConsentScreenData(
    /** Why the consent read produced no answer; null after a success (CSD-054). */
    val readFailure: ReadFailure? = null,
    val hasConsent: Boolean = false,
    val currentStream: String? = null,
    val expiresAt: String? = null,
    val partnership: PartnershipAnswer = PartnershipAnswer.NONE,
    val availableStreams: List<ConsentStreamInfo> = emptyList(),
    val impactData: ConsentImpactData? = null,
    val auditEntries: List<ConsentAuditEntryData> = emptyList(),
    /** Why one of the three was not read although the record was. Its absence then says nothing about it. */
    val partnershipUnread: ReadFailure? = null,
    val impactUnread: ReadFailure? = null,
    val auditUnread: ReadFailure? = null,
) {
    val partnershipPending: Boolean get() = partnership == PartnershipAnswer.PENDING
}

data class ConsentStreamInfo(
    val id: String,
    val name: String,
    val description: String,
    val durationDays: Int? = null,
    val autoForget: Boolean = false,
    val learningEnabled: Boolean = false,
    val identityRemoved: Boolean = false,
    val requiresApproval: Boolean = false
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
