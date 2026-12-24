package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.api.DeferralData
import ai.ciris.mobile.shared.api.WAStatusData
import ai.ciris.mobile.shared.approvals.ApprovalKind
import ai.ciris.mobile.shared.approvals.DeferralListMeta
import ai.ciris.mobile.shared.approvals.ResolveSubject
import ai.ciris.mobile.shared.approvals.baseLinkDeferral
import ai.ciris.mobile.shared.approvals.identityChangeOf
import ai.ciris.mobile.shared.ceg.messageTime
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.viewmodels.ApprovalsReads
import ai.ciris.mobile.shared.viewmodels.IdentityResolveOutcome
import ai.ciris.mobile.shared.viewmodels.ProposalDecision
import ai.ciris.mobile.shared.approvals.BudgetCapability
import ai.ciris.mobile.shared.approvals.PendingApproval
import ai.ciris.mobile.shared.approvals.TicketBudgetState
import ai.ciris.mobile.shared.approvals.TOOL_APPROVAL_RENDERED_KEYS
import ai.ciris.mobile.shared.approvals.ToolApprovalDetail
import ai.ciris.mobile.shared.approvals.parseToolApprovalDetail
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.ToolCapabilityFlags
import ai.ciris.mobile.shared.ui.components.LabelledLine
import ai.ciris.mobile.shared.ui.components.PendingApprovalsCard
import ai.ciris.mobile.shared.ui.components.ProposalApprovalDialog
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * Wise Authority screen — the human-in-the-loop approval surface.
 *
 * Features:
 * - "The agent is blocked waiting on you" card, top of the screen, listing
 *   every pending human decision from both sources (deferrals + agent ticket
 *   proposals) with the requested amount surfaced for budget approvals
 * - WA service status overview
 * - Pending deferrals list
 * - Deferral details and resolution
 * - Budget issuance (#938/#939) for proposals that ask for money
 * - Auto-refresh every 10 seconds while visible; a slower session-wide watch in
 *   the ViewModel keeps the nav badge and notifications live off-screen
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WiseAuthorityScreen(
    waStatus: WAStatusData?,
    deferrals: List<DeferralData>,
    isLoading: Boolean,
    isResolving: Boolean,
    onResolveDeferral: (deferralId: String, resolution: String, guidance: String) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    /** What of the lists here is an answer. Defaulted to "all of it", for a caller that holds nothing else. */
    reads: ApprovalsReads = ApprovalsReads(listRead = true, proposalsRead = true),
    /** Unified pending approvals: deferrals + unapproved agent proposals. */
    approvals: List<PendingApproval> = emptyList(),
    /** Whether this server exposes budget issuance. Degrades the dialog when not. */
    budgetCapability: BudgetCapability = BudgetCapability.UNKNOWN,
    /**
     * Approval alerts are suppressed because the OS denied notification
     * permission. Defaulted false so every existing caller is unaffected; when
     * true this screen is the ONLY way the operator learns the agent is blocked,
     * so it says so.
     */
    notificationsBlocked: Boolean = false,
    /**
     * Freshly-read budget state for the approval currently open — grant, spend
     * ledger and remaining trust envelope. Loaded on open via [onApprovalOpened].
     */
    selectedBudgetState: TicketBudgetState? = null,
    /** Fired when a proposal dialog opens, so headroom can be fetched for it. */
    onApprovalOpened: (approvalId: String) -> Unit = {},
    /** Fired when the proposal dialog closes, so loaded state can be dropped. */
    onApprovalClosed: () -> Unit = {},
    onGrantBudget: (
        approvalId: String,
        amount: String,
        currency: String,
        expiryHours: Int,
        reason: String,
        promote: Boolean,
        overGrantConfirmed: Boolean,
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onPromoteProposal: (approvalId: String, note: String) -> Unit = { _, _ -> },
    onRejectProposal: (approvalId: String, reason: String) -> Unit = { _, _ -> },
    /** "Not now" — record why, issue nothing, leave the agent fail-closed. */
    onDeferProposal: (approvalId: String, note: String) -> Unit = { _, _ -> },
    /**
     * The list's identity `profile` and `capabilities` (CIRISAgent v2.23.1-stable).
     * NONE — every existing caller, and an older agent — keeps the plain view.
     */
    deferralMeta: DeferralListMeta = DeferralListMeta.NONE,
    /** What the last resolve did, of either dialog; shown above the list until dismissed. */
    identityOutcome: IdentityResolveOutcome? = null,
    /** What the last decision on a proposal came to, when it did not land. */
    proposalDecision: ProposalDecision? = null,
    onResolveIdentity: (deferralId: String, resolution: String, guidance: String, subject: ResolveSubject?) -> Unit =
        { _, _, _, _ -> },
    onIdentityOutcomeSeen: () -> Unit = {},
) {
    var selectedDeferral by remember { mutableStateOf<DeferralData?>(null) }
    var showResolveDialog by remember { mutableStateOf(false) }
    var selectedProposal by remember { mutableStateOf<PendingApproval?>(null) }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_human_deferrals")) },
                actions = {
                    RefreshAction("btn_wise_authority_refresh", reading = isLoading, onRefresh = onRefresh)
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
        // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
        val listState = rememberTestableLazyListState(name = "wise_authority_list")
        // What came of a decision stands at the top: brought into view, however far down the person had scrolled.
        LaunchedEffect(identityOutcome, proposalDecision) {
            if (identityOutcome != null || proposalDecision != null) listState.animateScrollToItem(0)
        }
        LazyColumn(
            state = listState,
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp)
                .testable("wa_deferrals_list")
                .testable("state_wise_authority_deferrals", deferralListState(isLoading, reads, deferrals)),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Alerts are off at the OS level, so the ONLY way the operator learns
            // the agent is blocked is by opening this screen. Say so here rather
            // than letting silence read as "nothing needed you".
            item {
                if (notificationsBlocked) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth().testable("wa_alerts_blocked"),
                    ) {
                        Text(
                            localizedString("mobile.approvals_alerts_off"),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }

            identityOutcome?.let { outcome ->
                item { IdentityOutcomeNotice(outcome, onDismiss = onIdentityOutcomeSeen) }
            }
            proposalDecision?.let { decision ->
                item { ProposalDecisionNotice(decision) }
            }

            // "The agent is blocked waiting on you" — first thing on the screen,
            // above service status, because a stuck agent is more urgent than a
            // health readout. Renders nothing when nothing is pending, and nothing
            // while one of the two lists it is made of has not answered.
            item {
                PendingApprovalsCard(
                    approvals = approvals.filter {
                        reads.listRead && reads.proposalsRead && (it.kind == ApprovalKind.DEFERRAL || reads.proposalsFailure == null)
                    },
                    onApprovalClick = { approval ->
                        when (approval.kind) {
                            ApprovalKind.TICKET_PROPOSAL -> {
                                selectedProposal = approval
                                onApprovalOpened(approval.id)
                            }
                            ApprovalKind.DEFERRAL -> {
                                deferrals.firstOrNull { it.deferralId == approval.id }?.let {
                                    selectedDeferral = it
                                    showResolveDialog = true
                                }
                            }
                        }
                    },
                )
            }

            // Why no proposal is listed, where the requests among them would stand: without it a request for money
            // that waits is gone without a word, and the badge still counts it.
            reads.proposalsFailure?.let { failure ->
                item { ProposalsFailure(failure.servedEverywhere()) }
            }

            // The agent's identity is not anchored to its template (or does not
            // match it): no amendment counts until its base link is approved.
            if (reads.listRead) item {
                val baseLink = remember(deferrals, deferralMeta) { baseLinkDeferral(deferrals, deferralMeta) }
                IdentityProfileBanner(
                    meta = deferralMeta,
                    onOpenBaseLink = baseLink?.let { d -> { selectedDeferral = d; showResolveDialog = true } },
                )
            }

            // WA Status Overview, of an answer only: "Offline" is a claim about the service, not about a read
            if (waStatus != null) item {
                WAStatusCard(waStatus = waStatus)
            }

            // Deferrals Section Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = localizedString("mobile.wa_pending"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp).testable("wa_loading"),
                            strokeWidth = 2.dp
                        )
                    }
                }
            }

            // Deferrals List: of the last answer, or why there is none
            if (!reads.listRead) {
                reads.listFailure?.takeIf { !isLoading }?.let { failure ->
                    item {
                        ReadFailureBlock(
                            failure,
                            tagPrefix = "state_wise_authority_deferrals_",
                            refusedTag = "state_wise_authority_deferrals__refused",
                        )
                    }
                }
            } else if (deferrals.isEmpty()) {
                item {
                    val none = localizedString("mobile.wa_no_pending")
                    Card(
                        modifier = Modifier.fillMaxWidth().testable("wa_deferrals_empty", none),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = none,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(deferrals) { deferral ->
                    DeferralCard(
                        deferral = deferral,
                        onClick = {
                            selectedDeferral = deferral
                            showResolveDialog = true
                        }
                    )
                }
            }
        }
    }

    // Resolve Deferral Dialog. The deferral is taken once: a second press before the dialog is gone decides nothing.
    val identityChange = selectedDeferral?.let { d ->
        remember(d.deferralId, d.context, deferralMeta) { identityChangeOf(d, deferralMeta) }
    }
    if (showResolveDialog && selectedDeferral != null && identityChange != null) {
        IdentityChangeDialog(
            deferral = selectedDeferral!!,
            change = identityChange,
            meta = deferralMeta,
            isResolving = isResolving,
            onDismiss = {
                showResolveDialog = false
                selectedDeferral = null
            },
            onResolve = { resolution, guidance, subject ->
                selectedDeferral?.let { onResolveIdentity(it.deferralId, resolution, guidance, subject) }
                showResolveDialog = false
                selectedDeferral = null
            },
        )
    } else if (showResolveDialog && selectedDeferral != null) {
        ResolveDeferralDialog(
            deferral = selectedDeferral!!,
            isResolving = isResolving,
            onDismiss = {
                showResolveDialog = false
                selectedDeferral = null
            },
            onResolve = { resolution, guidance ->
                selectedDeferral?.let { onResolveDeferral(it.deferralId, resolution, guidance) }
                showResolveDialog = false
                selectedDeferral = null
            }
        )
    }

    // Proposal / budget-issuance dialog. This is the #938/#939 path: the
    // human's approval is the issuance event for the budget envelope.
    selectedProposal?.let { proposal ->
        val close = {
            selectedProposal = null
            onApprovalClosed()
        }
        // As for a deferral: one press decides.
        val once = { send: () -> Unit ->
            if (selectedProposal != null) {
                send()
                close()
            }
        }
        ProposalApprovalDialog(
            approval = proposal,
            capability = budgetCapability,
            isSubmitting = isResolving,
            budgetState = selectedBudgetState?.takeIf { it.ticketId == proposal.id },
            onDismiss = close,
            onApprove = { amount, expiryHours, reason, promote, overGrantConfirmed ->
                once {
                    if (amount != null && proposal.requestedBudget != null) {
                        onGrantBudget(
                            proposal.id,
                            amount,
                            proposal.requestedBudget.requestedCurrency,
                            expiryHours,
                            reason,
                            promote,
                            overGrantConfirmed,
                        )
                    } else {
                        onPromoteProposal(proposal.id, reason)
                    }
                }
            },
            onReject = { reason -> once { onRejectProposal(proposal.id, reason) } },
            // "Not now" leaves the ticket blocked and records why. Nothing
            // is issued and the work does not start — the agent stays
            // fail-closed, which is the correct default.
            onDefer = { reason -> once { onDeferProposal(proposal.id, reason) } },
        )
    }
}

/** What `state_wise_authority_deferrals` says (CSD-041): the read of the deferral list, whoever asked for it. */
private fun deferralListState(isLoading: Boolean, reads: ApprovalsReads, deferrals: List<DeferralData>): String = when {
    isLoading -> "loading"
    reads.listFailure != null -> reads.listFailure.stateWord()
    !reads.listRead -> "idle"
    deferrals.isEmpty() -> "empty"
    else -> "populated"
}

/**
 * The AI assistant's proposals gave no list (CSD-041): what could not be read, and why. Not the shared block: a device
 * without their route has none (`CIRISApprovalsApi.fetchProposals`), so "not on this device" is never said of them.
 */
@Composable
private fun ProposalsFailure(failure: ReadFailure) {
    val why = (failure as? ReadFailure.Refused)?.textKey ?: (failure as? ReadFailure.Failed)?.because
    Column(
        modifier = Modifier.fillMaxWidth().testable("state_wise_authority_proposals", failure.stateWord()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = localizedString("mobile.wa_proposals"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        StateBlock(
            failure.listState(
                notOnThisNode = "",
                failedTitle = localizedString("mobile.state_read_failed"),
                failedBody = localizedString("mobile.state_read_failed_body"),
                said = why?.let { localizedString(it) }.orEmpty()
            ),
            tag = if (failure is ReadFailure.Refused) "state_wise_authority_proposals__refused" else "state_wise_authority_proposals__error"
        )
    }
}

/** What a decision on a proposal came to, when it did not land: said on the page, because its dialog is gone (#688). */
@Composable
private fun ProposalDecisionNotice(decision: ProposalDecision) {
    val (tag, said) = when (decision) {
        is ProposalDecision.Declined -> "txt_wise_authority_decision_declined" to
            (decision.textKey?.let { localizedString(it, decision.args) } ?: decision.said.orEmpty())
        is ProposalDecision.NotKnown -> "txt_wise_authority_decision_unknown" to localizedString(decision.textKey)
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth().testable(tag, said),
    ) {
        Text(said, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
    }
}

@Composable
private fun WAStatusCard(
    waStatus: WAStatusData,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth().testable("card_wise_authority_status"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            // Header with health indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = localizedString("wa_service_status"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f)
                )
                val health = if (waStatus.serviceHealthy) localizedString("telemetry_online") else localizedString("status_offline")
                Row(
                    modifier = Modifier.testableResting("chip_wise_authority_health", health),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(
                                if (waStatus.serviceHealthy)
                                    SemanticColors.Default.success
                                else
                                    SemanticColors.Default.error
                            )
                    )
                    Text(
                        text = health,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Stats Grid. No "last 24 hours": the agent sends its pending count under that name (CIRISAgent#1206).
            // Each number has half the width: on a phone the first one's words left the second none.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatItem(
                    label = localizedString("mobile.wa_active"),
                    value = waStatus.activeWAs.toString(),
                    color = SemanticColors.Default.info,
                    modifier = Modifier.weight(1f).testable("stat_wise_authority_active_was", waStatus.activeWAs.toString())
                )
                StatItem(
                    label = localizedString("status_pending"),
                    value = waStatus.pendingDeferrals.toString(),
                    color = if (waStatus.pendingDeferrals > 0)
                        SemanticColors.Default.warning
                    else
                        SemanticColors.Default.success,
                    modifier = Modifier.weight(1f).testable("stat_wise_authority_pending", waStatus.pendingDeferrals.toString())
                )
            }

            if (waStatus.averageResolutionTimeMinutes > 0) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = localizedString("mobile.wa_avg_resolution", mapOf("time" to ((waStatus.averageResolutionTimeMinutes * 10).toInt() / 10.0).toString())),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                )
            }

            // Subscribers Section
            if (waStatus.subscribers.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f))
                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = localizedString("wa_bus_subscribers"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Display subscribers as chips in a flow row
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.testable("txt_wise_authority_subscribers", waStatus.subscribers.joinToString()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    waStatus.subscribers.forEach { subscriber ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = subscriber,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatItem(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun DeferralCard(
    deferral: DeferralData,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val priorityColor = when (deferral.priority.lowercase()) {
        "high", "critical" -> SemanticColors.Default.error
        "medium" -> SemanticColors.Default.warning
        else -> SemanticColors.Default.success
    }

    val from = localizedString("mobile.wa_from", mapOf("user" to deferral.deferredBy))
    val at = messageTime(deferral.createdAt)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testableClickable("btn_wise_authority_open_deferral.${deferral.deferralId}") { onClick() }
            .testable("row_wise_authority_deferral.${deferral.deferralId}", "$from, $at"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            // Header row with priority badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = deferral.deferralId.take(12) + "...",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = priorityColor.copy(alpha = 0.2f),
                    modifier = Modifier.testableResting("chip_wise_authority_priority.${deferral.deferralId}", deferral.priority.uppercase())
                ) {
                    Text(
                        text = deferral.priority.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = priorityColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Question or Reason
            Text(
                text = deferral.question ?: deferral.reason,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testable("txt_wise_authority_question.${deferral.deferralId}", deferral.question ?: deferral.reason)
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Metadata row. It wraps: with large text the two don't fit side by side.
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = from,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Text(
                    text = at,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Status row
            if (deferral.status != "pending") {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = localizedString("mobile.wa_status", mapOf("status" to deferral.status)),
                    style = MaterialTheme.typography.bodySmall,
                    color = when (deferral.status) {
                        "resolved" -> SemanticColors.Default.success
                        "rejected" -> SemanticColors.Default.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

@Composable
private fun ResolveDeferralDialog(
    deferral: DeferralData,
    isResolving: Boolean,
    onDismiss: () -> Unit,
    onResolve: (resolution: String, guidance: String) -> Unit
) {
    var guidance by remember { mutableStateOf("") }
    var selectedResolution by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isResolving) onDismiss() },
        modifier = Modifier.testable("card_wise_authority_resolve_dialog"),
        title = {
            Text(localizedString("wa_resolve"))
        },
        text = {
            Column(
                modifier = Modifier
                    .testableVerticalScroll()
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Question/Reason
                Text(
                    text = deferral.question ?: deferral.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.testable("txt_wise_authority_ask", deferral.question ?: deferral.reason)
                )

                // What is actually being approved, when this deferral is a
                // tool-approval request (CIRISAgent#942). Rendered above the
                // generic context dump because it is the decision.
                val toolApproval = remember(deferral.context) {
                    parseToolApprovalDetail(deferral.context)
                }
                toolApproval?.let { ToolApprovalCard(it) }

                // Context if available
                deferral.context?.let { context ->
                    // Keys the tool-approval card already rendered are not
                    // repeated as raw key/value lines below it.
                    val remaining = if (toolApproval != null) {
                        context.filterKeys { it !in TOOL_APPROVAL_RENDERED_KEYS }
                    } else {
                        context
                    }
                    if (remaining.isNotEmpty()) {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Text(
                                    text = localizedString("wa_context"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                remaining.forEach { (key, value) ->
                                    Text(
                                        text = "$key: $value",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                // Guidance input FIRST (so buttons stay visible when keyboard opens)
                Text(
                    text = localizedString("wa_guidance"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )

                rememberTextInputDriver("input_wisdom_guidance", guidance, enabled = !isResolving) { guidance = it }
                OutlinedTextField(
                    value = guidance,
                    onValueChange = { guidance = it },
                    placeholder = { Text(localizedString("wa_guidance_placeholder")) },
                    modifier = Modifier.fillMaxWidth().testable("input_wisdom_guidance", guidance),
                    minLines = 2,
                    maxLines = 4,
                    enabled = !isResolving
                )

                HorizontalDivider()

                // Resolution options - NOW BELOW text field
                Text(
                    text = localizedString("wa_decision"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )

                // Use Column instead of Row for better visibility
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                if (guidance.isNotBlank()) {
                                    onResolve("approve", guidance)
                                }
                            },
                            enabled = guidance.isNotBlank() && !isResolving,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SemanticColors.Default.success
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testableClickable("btn_resolution_approve", enabled = guidance.isNotBlank() && !isResolving) {
                                    onResolve("approve", guidance)
                                }
                        ) {
                            Icon(CIRISIcons.check, contentDescription = null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(localizedString("wa_approve"))
                        }
                        Button(
                            onClick = {
                                if (guidance.isNotBlank()) {
                                    onResolve("reject", guidance)
                                }
                            },
                            enabled = guidance.isNotBlank() && !isResolving,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SemanticColors.Default.error
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testableClickable("btn_resolution_reject", enabled = guidance.isNotBlank() && !isResolving) {
                                    onResolve("reject", guidance)
                                }
                        ) {
                            Icon(CIRISIcons.close, contentDescription = null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(localizedString("wa_reject"))
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            if (guidance.isNotBlank()) {
                                onResolve("modify", guidance)
                            }
                        },
                        enabled = guidance.isNotBlank() && !isResolving,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testableClickable("btn_resolution_modify", enabled = guidance.isNotBlank() && !isResolving) {
                                onResolve("modify", guidance)
                            }
                    ) {
                        Text(localizedString("wa_modify"))
                    }
                }

                if (isResolving) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp
                        )
                    }
                }
            }
        },
        confirmButton = {
            // Empty - buttons are now inline
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isResolving,
                modifier = Modifier.testableClickable("btn_resolve_cancel", enabled = !isResolving) { onDismiss() }
            ) {
                Text(localizedString("mobile.common_cancel"))
            }
        }
    )
}

// Helper function to format timestamp
/**
 * What the human is approving, when a deferral is a tool-approval request
 * (CIRISAgent#942).
 *
 * Follows the budget-approval card in [ProposalApprovalDialog]: a
 * `surfaceVariant` Surface block, a section title, the subject rendered
 * prominently, then structured [LabelledLine] rows — rather than a second,
 * differently-shaped approval idiom.
 *
 * Capability flags reuse `ToolCapabilityFlags.localizationKey`, the same
 * mapping the first-run consent wizard uses, so a tool is described to the
 * operator in the identical words they consented in. An unknown flag from a
 * newer server renders its raw key instead of being dropped.
 */
@Composable
private fun ToolApprovalCard(detail: ToolApprovalDetail) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().testable("card_tool_approval"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = localizedString("approval_tool_title"),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = detail.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = SemanticColors.Default.warning,
                modifier = Modifier.testable("txt_tool_approval_name"),
            )

            detail.tool?.description?.takeIf { it.isNotBlank() }?.let { description ->
                Text(text = description, style = MaterialTheme.typography.bodySmall)
            }

            val flags = detail.orderedCapabilityFlags
            if (flags.isNotEmpty()) {
                Text(
                    text = localizedString("approval_tool_capabilities"),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                flags.forEach { flag ->
                    Row(modifier = Modifier.testable("row_tool_cap_$flag")) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodySmall,
                            color = SemanticColors.Default.warning,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                        Text(
                            text = localizedString(ToolCapabilityFlags.localizationKey(flag)),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            if (detail.parameters.isNotEmpty()) {
                HorizontalDivider()
                Text(
                    text = localizedString("approval_tool_arguments"),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(
                    modifier = Modifier.testable("list_tool_approval_arguments"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    detail.parameters.forEach { (name, value) ->
                        LabelledLine(name, value)
                    }
                }
            } else if (detail.argumentsWereOmitted) {
                Text(
                    text = localizedString("approval_tool_arguments_omitted"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable("txt_tool_approval_args_omitted"),
                )
            }

            // The honest bound. Approving grants the TOOL for the follow-up
            // task; the agent re-reasons and may pass different values. Saying
            // so here stops the argument list above from reading as a contract.
            Text(
                text = localizedString("approval_tool_scope_note"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testable("txt_tool_approval_scope_note"),
            )
        }
    }
}
