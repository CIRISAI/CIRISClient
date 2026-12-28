package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.AdapterDetailsData
import ai.ciris.mobile.shared.models.collectedSummary
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.utils.DisplayNames
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh as RefreshIcon
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Adapters screen for managing communication adapters
 * Based on AdaptersFragment.kt
 *
 * Features:
 * - List of active adapters
 * - Adapter status (running/stopped)
 * - Reload/remove adapters
 * - Add new adapters (platform-specific implementation)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdaptersScreen(
    adapters: List<AdapterItem>,
    /** The list was asked for and has not answered. */
    isLoading: Boolean,
    expandedAdapterIds: Set<String>,
    adapterDetails: Map<String, AdapterDetailRead>,
    onReloadAdapter: (String) -> Unit,
    /** The sheet in front of a removal opens: what the last reload or removal came to is no longer said. */
    onAskRemove: () -> Unit,
    onRemoveAdapter: (String) -> Unit,
    onToggleExpanded: (String) -> Unit,
    onEditConfig: (String) -> Unit,
    onReauthAdapter: (adapterType: String, authStepId: String?) -> Unit = { _, _ -> },  // Re-authenticate adapter (OAuth flow)
    onAddAdapter: () -> Unit,
    onImportSkill: () -> Unit = {},
    onSkillStudio: () -> Unit = {},
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    // Connectors (CSD-020 §7): the database credentials handed to the SQL
    // adapter through /v1/connectors, drawn under the adapter list.
    connectorsSection: (@Composable () -> Unit)? = null,
    /**
     * Why the last `GET /v1/system/adapters` produced no list: the route is not
     * on this host, or the read failed. Never drawn as "No adapters yet" (CSD-020 §2).
     */
    listFailure: ReadFailure? = null,
    /** A reload or a removal is out. */
    isActing: Boolean = false,
    /** What the last reload or removal came to, when it was not done. */
    actNote: AdapterActNote? = null,
) {
    var showRemoveDialog by remember { mutableStateOf<AdapterItem?>(null) }
    var showAddMenu by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.nav_adapters")) },
                actions = {
                    RefreshAction("btn_adapters_refresh", reading = isLoading || isActing, onRefresh = onRefresh)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        floatingActionButton = {
            // "+" asks the agent what can be loaded; a host without the adapter
            // routes has no answer, so it is not offered there.
            if (listFailure !is ReadFailure.NotOnThisNode) FloatingActionButton(
                onClick = { showAddMenu = true },
                containerColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testableWithHandler("btn_add_menu") { showAddMenu = true }
            ) {
                Icon(
                    imageVector = CIRISIcons.add,
                    contentDescription = localizedString("mobile.adapter_tap_add")
                )
            }
        }
    ) { paddingValues ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .testable("state_adapters_list", adaptersListState(adapters.size, isLoading, listFailure))
                .padding(paddingValues)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            AdaptersCount(adapters.size.takeIf { !isLoading && listFailure == null })
            actNote?.let { AdapterActLine(it) }

            // Adapter list — four bodies, and a failed read is never the empty one.
            when (val body = adaptersBody(adapters.size, isLoading, listFailure)) {
                AdaptersBody.LOADING -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testable("adapters_loading"),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
                else -> {
                    // A poll that failed after a good read: the list stays, and
                    // the failure is said above it rather than hidden.
                    listFailure?.takeIf { body == AdaptersBody.LIST }
                        ?.let { ReadFailureBlock(it, tagPrefix = "adapters_refresh", refusedTag = "state_adapters_list__refused", inline = true) }
                    // One list for every answer: the connectors stand under it, and all of them can be scrolled to.
                    LazyColumn(
                        // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
                        state = rememberTestableLazyListState(name = "adapters_list"),
                        modifier = Modifier.fillMaxWidth().then(if (body == AdaptersBody.LIST) Modifier.testable("adapters_list") else Modifier),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        when (body) {
                            AdaptersBody.LIST -> items(adapters) { adapter ->
                                AdapterCard(
                                    modifier = Modifier.testable("row_adapters_adapter.${adapter.id}"),
                                    adapter = adapter,
                                    isExpanded = adapter.id in expandedAdapterIds,
                                    details = adapterDetails[adapter.id],
                                    onToggleExpand = { onToggleExpanded(adapter.id) },
                                    onReload = { onReloadAdapter(adapter.id) },
                                    onRemove = { onAskRemove(); showRemoveDialog = adapter },
                                    onEditConfig = { onEditConfig(adapter.type.lowercase()) },
                                    onReauth = { onReauthAdapter(adapter.type.lowercase(), adapter.authStepId) }
                                )
                            }
                            // The agent was asked and has none.
                            AdaptersBody.EMPTY -> item { NoAdaptersCard() }
                            else -> item {
                                ReadFailureBlock(listFailure!!, tagPrefix = "adapters", refusedTag = "state_adapters_list__refused", modifier = Modifier.fillMaxWidth())
                            }
                        }
                        connectorsSection?.let { section -> item { section() } }
                    }
                }
            }
        }
    }

    // Remove — irreversible for this run of the agent, so three facts first:
    // which adapter, what changes, who signs (CSD-020 §2).
    showRemoveDialog?.let { adapter ->
        ConfirmSheet(
            title = localizedString("mobile.adapter_remove_title"),
            facts = listOf(
                ConfirmFact(localizedString("mobile.adapter_remove_fact_adapter"), "${adapter.name} · ${adapter.id}"),
                ConfirmFact(localizedString("mobile.adapter_remove_fact_what"), localizedString("mobile.adapter_remove_what", mapOf("name" to adapter.name))),
                ConfirmFact(localizedString("mobile.adapter_remove_fact_who"), localizedString("mobile.adapter_remove_who_signs")),
            ),
            confirmLabel = localizedString("mobile.common_remove"),
            onConfirm = {
                onRemoveAdapter(adapter.id)
                showRemoveDialog = null
            },
            onDismiss = { showRemoveDialog = null },
            destructive = true,
            tagPrefix = "adapter_remove",
        )
    }

    // Add menu dialog
    if (showAddMenu) {
        AlertDialog(
            onDismissRequest = { showAddMenu = false },
            modifier = Modifier.testable("card_adapters_add_menu"),
            title = { Text(localizedString("mobile.adapter_tap_add")) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Skill Studio - Visual SKILL.md editor
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testableClickable("btn_skill_studio") {
                                showAddMenu = false
                                onSkillStudio()
                            },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                CIRISIcons.edit,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Column {
                                Text(
                                    text = localizedString("mobile.skill_studio"),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = localizedString("mobile.skill_studio_desc"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }

                    // Import Skill - Paste existing SKILL.md
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testableClickable("btn_import_skill") {
                                showAddMenu = false
                                onImportSkill()
                            },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                CIRISIcons.add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Column {
                                Text(
                                    text = localizedString("mobile.skill_import"),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = localizedString("mobile.skill_import_desc"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }

                    // Add Adapter option
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testableClickable("btn_add_adapter") {
                                showAddMenu = false
                                onAddAdapter()
                            },
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                CIRISIcons.add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Column {
                                Text(
                                    text = localizedString("mobile.adapter_add"),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = localizedString("mobile.adapter_select_type"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { showAddMenu = false },
                    modifier = Modifier.testableWithHandler("btn_add_menu_cancel") { showAddMenu = false }
                ) {
                    Text(localizedString("mobile.common_cancel"))
                }
            }
        )
    }
}

/** How many adapters the AI assistant listed: a dash while it is asked, and after a read that brought no list. */
@Composable
private fun AdaptersCount(listed: Int?) {
    val count = listed?.toString() ?: NOT_READ
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = localizedString("mobile.nav_adapters"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = count,
                modifier = Modifier.testable("stat_adapters_count", count),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** What the last reload or removal came to: it stays until the next reload, the question before a removal, or a refresh. */
@Composable
private fun AdapterActLine(note: AdapterActNote) {
    val named = mapOf("name" to note.adapter)
    val unknown = localizedString("mobile.invites_no_answer")
    when (note.act) {
        AdapterAct.RELOAD -> NotDoneLine(
            note.came, localizedString("mobile.adapter_reload_declined", named), unknown,
            declinedTag = "txt_adapters_reload_declined", unknownTag = "txt_adapters_reload_unknown",
        )
        AdapterAct.REMOVE -> NotDoneLine(
            note.came, localizedString("mobile.adapter_remove_declined", named), unknown,
            declinedTag = "txt_adapters_remove_declined", unknownTag = "txt_adapters_remove_unknown",
        )
    }
}

@Composable
private fun NoAdaptersCard() {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testable("adapters_empty")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = localizedString("mobile.adapter_no_adapters"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = localizedString("mobile.adapter_tap_add"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdapterCard(
    adapter: AdapterItem,
    isExpanded: Boolean,
    details: AdapterDetailRead?,
    onToggleExpand: () -> Unit,
    onReload: () -> Unit,
    onRemove: () -> Unit,
    onEditConfig: () -> Unit,
    onReauth: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val rotationAngle by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        label = "chevron_rotation"
    )
    // Every control drivable, keyed like the row: by the adapter, as two of one type can be loaded.
    val key = adapter.id

    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            // Header (clickable to expand/collapse)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 72.dp)  // Minimum touch target height
                    .testableClickable("btn_adapters_expand.$key") { onToggleExpand() }
                    .padding(20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    adapter.needsReauth -> SemanticColors.Default.warning
                                    adapter.isHealthy -> SemanticColors.Default.success
                                    else -> SemanticColors.Default.error
                                }
                            )
                    )

                    Column {
                        Text(
                            text = adapter.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = adapter.type,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val stateWord = localizedString(
                        when {
                            adapter.needsReauth -> "mobile.adapter_sign_in_needed"
                            adapter.isHealthy -> "mobile.adapter_state_running"
                            else -> "mobile.adapter_state_stopped"
                        }
                    )
                    Text(
                        text = stateWord,
                        modifier = Modifier.testableResting("chip_adapters_adapter_state.$key", stateWord),
                        style = MaterialTheme.typography.bodyMedium,
                        color = when {
                            adapter.needsReauth -> SemanticColors.Default.warning
                            adapter.isHealthy -> SemanticColors.Default.success
                            else -> SemanticColors.Default.error
                        }
                    )
                    Icon(
                        imageVector = CIRISIcons.arrowDown,
                        contentDescription = localizedString(if (isExpanded) "mobile.common_collapse" else "mobile.common_expand"),
                        modifier = Modifier.rotate(rotationAngle),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Re-authentication warning banner
            if (adapter.needsReauth) {
                val needed = localizedString("mobile.adapter_reauth_required")
                // The adapter says why in its own words, which are not in the person's language.
                val why = adapter.reauthReason?.let { localizedString("mobile.adapter_own_words", mapOf("words" to it)) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("txt_adapters_reauth_needed.$key", listOfNotNull(needed, why).joinToString("\n"))
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = needed,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        why?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                    Button(
                        onClick = onReauth,
                        modifier = Modifier.testableWithHandler("btn_adapters_reauth.$key") { onReauth() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text(localizedString("mobile.adapter_reauth"))
                    }
                }
            }

            // Expandable details section
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Adapter ID
                    Text(
                        text = localizedString("mobile.adapter_id", mapOf("id" to adapter.id)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    HorizontalDivider()

                    // Configuration section
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = localizedString("mobile.adapter_config"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium
                        )
                        TextButton(
                            onClick = onEditConfig,
                            modifier = Modifier.testableWithHandler("btn_adapters_edit_config.$key") { onEditConfig() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = CIRISIcons.edit,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(localizedString("mobile.common_edit"))
                        }
                    }

                    AdapterDetail(key, details)
                }
            }

            // Actions row (always visible)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onReload,
                    modifier = Modifier.weight(1f).testableWithHandler("btn_adapters_reload.$key") { onReload() }
                ) {
                    Icon(
                        imageVector = CIRISIcons.refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(localizedString("mobile.adapter_reload"))
                }

                // Show re-auth button for adapters with auth support (even if not needsReauth)
                if (adapter.hasAuthStep && !adapter.needsReauth) {
                    OutlinedButton(
                        onClick = onReauth,
                        modifier = Modifier.weight(1f).testableWithHandler("btn_adapters_reauth.$key") { onReauth() }
                    ) {
                        Icon(
                            imageVector = CIRISIcons.refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(localizedString("mobile.adapter_reauth"))
                    }
                }

                OutlinedButton(
                    onClick = onRemove,
                    modifier = Modifier.weight(1f).testableWithHandler("btn_adapters_remove.$key") { onRemove() },
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Icon(
                        imageVector = CIRISIcons.delete,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(localizedString("mobile.common_remove"))
                }
            }
        }
    }
}

/**
 * What the open row says about its adapter: the configuration, the services, the tools and the counts of the last answer, or
 * why there is none. "None" and "No configuration" are the AI assistant's words, never this app's for a read that is out.
 */
@Composable
private fun AdapterDetail(key: String, read: AdapterDetailRead?) {
    Column(
        modifier = Modifier.fillMaxWidth().testable("state_adapters_detail.$key", read.stateWord()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (read) {
            null -> Unit
            AdapterDetailRead.Pending -> StateBlock(ListState.Loading, tag = "state_adapters_detail__loading.$key", inline = true)
            AdapterDetailRead.Gone ->
                StateBlock(ListState.Empty(localizedString("mobile.adapter_not_found")), tag = "state_adapters_detail__gone.$key", inline = true)
            is AdapterDetailRead.NotRead -> StateBlock(
                read.failure.listState(
                    notOnThisNode = localizedString("mobile.state_not_on_this_node"),
                    failedTitle = localizedString("mobile.state_read_failed"),
                    failedBody = localizedString("mobile.state_read_failed_body"),
                    said = (read.failure as? ReadFailure.Refused)?.let { localizedString(it.textKey) }.orEmpty(),
                ),
                tag = if (read.failure is ReadFailure.Refused) "state_adapters_detail__refused.$key" else "state_adapters_detail__error.$key",
                inline = true,
            )
            is AdapterDetailRead.Read -> Column(
                modifier = Modifier.fillMaxWidth().testable("state_adapters_detail__populated.$key"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AdapterFacts(key, read.details)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdapterFacts(key: String, details: AdapterDetailsData) {
    // The AI assistant masks what it knows to be a secret; whatever is named like one is masked here as well.
    val config = collectedSummary(details.configParams?.toDisplayMap().orEmpty(), emptySet())
    if (config.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            config.forEach { (name, value) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = name, // as the assistant names it, and as it is typed when an adapter is added
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (value.length > 30) value.take(27) + "..." else value.ifEmpty { "—" },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    } else {
        Text(
            text = localizedString("mobile.adapter_no_config"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    HorizontalDivider()

    // Services section
    Text(
        text = localizedString("mobile.adapter_services"),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Medium
    )
    // Filter out empty/blank service names to avoid empty chips
    val services = details.servicesRegistered.filter { it.isNotBlank() }
    if (services.isNotEmpty()) {
        // Use FlowRow for natural wrapping of chips
        FlowRow(
            modifier = Modifier.fillMaxWidth().testable("txt_adapters_services.$key", services.joinToString(",")),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            services.forEach { service ->
                SuggestionChip(
                    onClick = {},
                    label = {
                        Text(
                            text = DisplayNames.humanizeServiceName(service),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                )
            }
        }
    } else {
        val none = localizedString("mobile.common_none")
        Text(
            text = none,
            modifier = Modifier.testable("txt_adapters_services_none.$key", none),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    HorizontalDivider()

    // Tools section
    Text(
        text = localizedString("mobile.adapter_tools"),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Medium
    )
    val tools = details.tools.orEmpty()
    if (tools.isNotEmpty()) {
        Column(
            modifier = Modifier.testable("txt_adapters_tools.$key", tools.joinToString(",") { it.name }),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tools.forEach { tool ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = tool.name,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = tool.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    } else {
        val none = localizedString("mobile.common_none")
        Text(
            text = none,
            modifier = Modifier.testable("txt_adapters_tools_none.$key", none),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    // Metrics section (if available)
    details.metrics?.let { metrics ->
        HorizontalDivider()
        Text(
            text = localizedString("mobile.adapter_metrics"),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium
        )
        val messages = localizedString("mobile.adapter_messages_count", mapOf("count" to "${metrics.messagesProcessed}"))
        val errors = localizedString("mobile.adapter_errors_count", mapOf("count" to "${metrics.errorsCount}"))
        val runsFor = "${localizedString("mobile.system_uptime")} · ${durationWords(metrics.uptimeSeconds.toLong())}"
        FlowRow(
            modifier = Modifier.fillMaxWidth().testable("stat_adapters_activity.$key", listOf(messages, errors, runsFor).joinToString("\n")),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            MetricChip(
                label = messages,
                color = MaterialTheme.colorScheme.surfaceVariant
            )
            MetricChip(
                label = errors,
                color = if (metrics.errorsCount > 0)
                    MaterialTheme.colorScheme.errorContainer
                else
                    MaterialTheme.colorScheme.surfaceVariant
            )
            MetricChip(
                label = runsFor,
                color = MaterialTheme.colorScheme.surfaceVariant
            )
        }
    }
}

/** A length of time in the largest unit there are two of. */
@Composable
private fun durationWords(seconds: Long): String {
    val (unit, n) = when {
        seconds >= 2 * 86_400 -> "surfaces.common.duration_days" to seconds / 86_400
        seconds >= 2 * 3_600 -> "surfaces.common.duration_hours" to seconds / 3_600
        seconds >= 2 * 60 -> "mobile.setup_privacy_unit_minutes" to seconds / 60
        else -> "mobile.setup_privacy_unit_seconds" to seconds
    }
    return localizedString(unit, "n", n.toString())
}

@Composable
private fun MetricChip(
    label: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = color,
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

// Data classes

/**
 * Adapter item data model
 * Matches AdapterItem from AdaptersFragment.kt
 */
data class AdapterItem(
    val id: String,
    val name: String,
    val type: String,
    val status: String,
    val isHealthy: Boolean,
    val needsReauth: Boolean = false,
    val reauthReason: String? = null,
    val hasAuthStep: Boolean = false,
    val authStepId: String? = null
)

/** What the open row holds about its adapter; a row that was not opened on this visit holds nothing. */
sealed interface AdapterDetailRead {
    data object Pending : AdapterDetailRead
    data class Read(val details: AdapterDetailsData) : AdapterDetailRead

    /** The adapter left after it was listed. */
    data object Gone : AdapterDetailRead
    data class NotRead(val failure: ReadFailure) : AdapterDetailRead
}

/** What the row's own tag says (CSD-020 `detail`). */
fun AdapterDetailRead?.stateWord(): String = when (this) {
    null -> "idle"
    AdapterDetailRead.Pending -> "loading"
    is AdapterDetailRead.Read -> "populated"
    AdapterDetailRead.Gone -> "gone"
    is AdapterDetailRead.NotRead -> if (failure is ReadFailure.Refused) "refused" else "error"
}

enum class AdapterAct { RELOAD, REMOVE }

/** A reload or a removal of [adapter] that was not done, as far as this app knows. */
data class AdapterActNote(val act: AdapterAct, val adapter: String, val came: NotDone)

/** What the adapter list's body is. Pure, so "a failed read is not an empty list" is testable without Compose (CSD-020 §2). */
enum class AdaptersBody { LOADING, FAILED, EMPTY, LIST }

fun adaptersBody(adapterCount: Int, isLoading: Boolean, failure: ReadFailure?): AdaptersBody = when {
    adapterCount > 0 -> AdaptersBody.LIST
    isLoading -> AdaptersBody.LOADING
    failure != null -> AdaptersBody.FAILED
    else -> AdaptersBody.EMPTY
}

/** What the list's own tag says: how its last read stands, whatever rows are still drawn (CSD-020's names). */
private fun adaptersListState(adapterCount: Int, isLoading: Boolean, failure: ReadFailure?): String = when {
    isLoading -> "loading"
    failure != null -> failure.stateWord()
    adapterCount > 0 -> "populated"
    else -> "empty"
}
