package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.api.ENVIRONMENT_CATEGORIES
import ai.ciris.mobile.shared.api.EnrichmentCacheStatsData
import ai.ciris.mobile.shared.api.EnvironmentGraphNodeData
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.viewmodels.EnvironmentInfoScreenState
import ai.ciris.mobile.shared.viewmodels.EnvironmentWrite
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Environment Info screen - Shopping list style UI for environment items.
 *
 * Features:
 * - Category filter chips (Want/Need/Have/Can Borrow/Can Barter)
 * - Item cards with quantity and condition
 * - Add new item dialog
 * - Context enrichment section (expandable)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EnvironmentInfoScreen(
    state: EnvironmentInfoScreenState,
    onRefresh: () -> Unit,
    onNavigateBack: () -> Unit,
    onCategorySelected: (String?) -> Unit,
    onAddItem: () -> Unit,
    onCreateItem: (name: String, category: String, quantity: Int?, condition: String?, notes: String?) -> Unit,
    onDeleteItem: (String) -> Unit,
    onDismissAddDialog: () -> Unit,
    /** A row's remove was pressed: the person is asked, and nothing is sent yet. */
    onRemoveAsked: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // The item the person is asked about. The question goes with the list it was asked over.
    var askedItem by remember(state.items) { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.env_title")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation
                    // there to avoid the prior "back arrow + signet stacked"
                    // bug. Wider viewports (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testableClickable("btn_environment_back") { onNavigateBack() }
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
                    RefreshAction(
                        "btn_environment_refresh",
                        reading = state.isLoading || state.enrichmentReading,
                        onRefresh = onRefresh,
                        reason = localizedString("mobile.common_loading"),
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        floatingActionButton = {
            // Adding writes `POST /v1/memory/store`, which only an agent serves:
            // not offered on a bare node rather than offered and refused (CSD-002).
            if (state.agentAttached) {
                FloatingActionButton(
                    onClick = onAddItem,
                    modifier = Modifier.testableClickable("btn_add_item") { onAddItem() }
                ) {
                    Icon(CIRISIcons.add, contentDescription = localizedString("mobile.env_add_item"))
                }
            }
        }
    ) { paddingValues ->
        LazyColumn(
            // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
            state = rememberTestableLazyListState(name = "environment_info_list"),
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .testable("card_environment_graph_page")
                .testable("state_environment_graph_list", itemListState(state))
                // Drawn only with an AI assistant attached: a bare node is not asked for the surroundings.
                .then(if (state.agentAttached) Modifier.testable("state_environment_graph_enrichment", enrichmentState(state)) else Modifier),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // What the last remove came to
            state.removeOutcome?.let { outcome ->
                item {
                    WriteOutcomeLine(
                        outcome,
                        tag = if (outcome is EnvironmentWrite.Declined) "txt_environment_graph_remove_declined" else "txt_environment_graph_remove_unknown",
                    )
                }
            }

            // Category filter chips
            item {
                CategoryFilterChips(
                    selectedCategory = state.selectedCategory,
                    categoryCounts = state.categoryCounts,
                    onCategorySelected = onCategorySelected
                )
            }

            // Items header with count: a number only once the list was read
            item {
                val listed = if (state.items == null) NOT_READ else state.filteredItems.size.toString()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (state.selectedCategory == null) {
                            localizedString("mobile.env_all_items").replace("{count}", listed)
                        } else {
                            localizedString("mobile.env_items_count")
                                .replace("{name}", getCategoryDisplayName(state.selectedCategory))
                                .replace("{count}", listed)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testable("stat_environment_graph_listed", listed)
                    )
                }
            }

            // The device may hold more: said above the rows, and in place of "none" where there is no row.
            if (state.itemsCut && state.filteredItems.isNotEmpty()) {
                item { ListCutLine() }
            }

            // Item cards — a failed read is said, and not as "no items".
            val itemsFailure = state.itemsFailure
            if (state.isLoading) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(32.dp).testable("state_environment_graph_list__loading"),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            } else if (itemsFailure != null) {
                item {
                    ReadFailureBlock(failure = itemsFailure, tagPrefix = "environment_items", refusedTag = "state_environment_graph_list__refused", inline = true)
                }
            } else if (state.items != null && state.filteredItems.isEmpty()) {
                item {
                    val none = localizedString(
                        if (state.itemsCut) "mobile.env_cut" else if (state.items.isEmpty()) "mobile.env_none_listed" else "mobile.env_category_empty"
                    )
                    Card(
                        // The same card also stands for a category with no item, while the list has some.
                        modifier = if (state.items.isEmpty()) Modifier.testable("state_environment_graph_list__empty", none) else Modifier,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = CIRISIcons.info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            if (state.itemsCut) ListCutLine() else Text(text = none, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            } else {
                items(state.filteredItems) { item ->
                    ItemCard(
                        item = item,
                        removing = item.id in state.removing,
                        // Delete is the agent's (`DELETE /v1/memory/{id}`).
                        onDelete = if (state.agentAttached) ({ onRemoveAsked(); askedItem = item.id }) else null
                    )
                }
            }

            // Context Enrichment section: only an AI assistant has adapters, and then its state is said
            if (state.agentAttached) {
                val sources = state.enrichment?.entries
                item {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = if (sources?.size == 1) localizedString("mobile.env_context_enrichment_one")
                            else localizedString("mobile.env_context_enrichment").replace("{count}", sources?.size?.toString() ?: NOT_READ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                val enrichmentFailure = state.enrichmentFailure
                if (state.enrichmentReading) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(16.dp).testable("state_environment_graph_enrichment__loading"),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                } else if (enrichmentFailure != null) {
                    item {
                        ReadFailureBlock(
                            failure = enrichmentFailure,
                            tagPrefix = "environment_enrichment",
                            refusedTag = "state_environment_graph_enrichment__refused",
                            inline = true,
                        )
                    }
                } else if (sources != null && sources.isEmpty()) {
                    item {
                        val none = localizedString("mobile.env_enrichment_none")
                        Text(
                            text = none,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable("state_environment_graph_enrichment__empty", none)
                        )
                    }
                } else if (sources != null) {
                    items(sources.entries.toList()) { (key, value) ->
                        SmartEnrichmentCard(key = key, value = value.toString())
                    }
                }

                // Cache stats
                state.enrichment?.stats?.let { stats ->
                    item {
                        CacheStatsCard(stats = stats)
                    }
                }
            }

            // Community sharing note
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = CIRISIcons.info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = localizedString("mobile.env_community_note"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.testable("txt_environment_graph_sharing_note", localizedString("mobile.env_community_note"))
                        )
                    }
                }
            }
        }
    }

    // Add item dialog
    if (state.showAddDialog) {
        AddItemDialog(
            isCreating = state.isCreating,
            outcome = state.addOutcome,
            onDismiss = onDismissAddDialog,
            onCreate = onCreateItem
        )
    }

    // Nothing brings a removed item back, so the person is asked first
    val removeItem = state.items?.firstOrNull { it.id == askedItem }
    if (removeItem != null && state.agentAttached) {
        ConfirmSheet(
            title = localizedString("mobile.env_delete_item"),
            facts = listOf(
                ConfirmFact(localizedString("mobile.env_item_name"), removeItem.name ?: localizedString("mobile.memory_label_unknown")),
                ConfirmFact(localizedString("mobile.env_category"), getCategoryDisplayName(removeItem.category.orEmpty())),
                ConfirmFact(localizedString("mobile.env_condition"), removeItem.condition?.let { getConditionDisplayName(it) } ?: localizedString("mobile.memory_label_unknown")),
            ),
            confirmLabel = localizedString("mobile.env_delete"),
            onConfirm = { askedItem = null; onDeleteItem(removeItem.id) },
            onDismiss = { askedItem = null },
            dismissLabel = localizedString("mobile.env_cancel"),
            destructive = true,
            tagPrefix = "environment_graph_remove_item",
            note = localizedString("mobile.data_no_undo"),
        )
    }
}

/** The answer held as much as an answer can, so what is listed may not be all (CSD-002). */
@Composable
private fun ListCutLine() {
    val said = localizedString("mobile.env_cut")
    Text(
        text = said,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testable("txt_environment_graph_cut", said)
    )
}

/**
 * What a write came to when it was not done: the AI assistant's no, with its reason where it gave one, or that nobody
 * knows. Nothing more is said of the list: it is only now read again, and that read can fail too.
 */
@Composable
private fun WriteOutcomeLine(outcome: EnvironmentWrite, tag: String) {
    val text = when (outcome) {
        is EnvironmentWrite.Declined ->
            listOfNotNull(localizedString("mobile.data_capture_write_refused"), outcome.because?.let { localizedString(it) }).joinToString(" ")
        is EnvironmentWrite.Unknown -> localizedString("mobile.data_act_no_answer")
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.fillMaxWidth().testable(tag, text)
    )
}

// Which state each block of the page is in (CSD-002).

private fun itemListState(state: EnvironmentInfoScreenState): String = when {
    state.isLoading -> "loading"
    state.itemsFailure != null -> state.itemsFailure.stateWord()
    state.items == null -> "idle"
    state.items.isEmpty() -> "empty"
    else -> "populated"
}

private fun enrichmentState(state: EnvironmentInfoScreenState): String = when {
    state.enrichmentReading -> "loading"
    state.enrichmentFailure != null -> state.enrichmentFailure.stateWord()
    state.enrichment == null -> "idle"
    state.enrichment.entries.isEmpty() -> "empty"
    else -> "populated"
}

@Composable
private fun CategoryFilterChips(
    selectedCategory: String?,
    categoryCounts: Map<String?, Int>?,
    onCategorySelected: (String?) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testable("opt_environment_graph_filter", selectedCategory ?: "all")
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // "All" chip
        FilterChip(
            selected = selectedCategory == null,
            onClick = { onCategorySelected(null) },
            label = { Text(localizedString("mobile.env_filter_all")) },
            modifier = Modifier.testableWithHandler("opt_environment_graph_filter.all") { onCategorySelected(null) }
        )

        // Category chips
        ENVIRONMENT_CATEGORIES.forEach { category ->
            val count = categoryCounts?.let { (it[category] ?: 0).toString() } ?: NOT_READ
            FilterChip(
                selected = selectedCategory == category,
                onClick = { onCategorySelected(category) },
                label = {
                    Text(
                        "${getCategoryDisplayName(category)} ($count)",
                        modifier = Modifier.testable("stat_environment_graph_count.$category", count)
                    )
                },
                modifier = Modifier.testableWithHandler("opt_environment_graph_filter.$category") { onCategorySelected(category) }
            )
        }
    }
}

@Composable
private fun ItemCard(
    item: EnvironmentGraphNodeData,
    /** Its remove is out. */
    removing: Boolean,
    onDelete: (() -> Unit)?
) {
    // What the node did not send is drawn as that (CIRISClient#691).
    val notSent = localizedString("mobile.memory_label_unknown")
    val name = item.name ?: "${localizedString("mobile.env_item_name")}: $notSent"
    val category = getCategoryDisplayName(item.category.orEmpty())
    val condition = item.condition?.let { getConditionDisplayName(it) } ?: "${localizedString("mobile.env_condition")}: $notSent"
    val quantity = item.quantity?.takeIf { it.toDouble() > 1 }?.let { "x$it" }

    Card(
        modifier = Modifier.fillMaxWidth().testable("row_environment_graph_item.${item.id}", name),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Category badge
                        AssistChip(
                            onClick = {},
                            label = { Text(category) },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = getCategoryColor(item.category.orEmpty())
                            ),
                            modifier = Modifier.testableResting("chip_environment_graph_item_category.${item.id}", category)
                        )
                        // Quantity
                        if (quantity != null) {
                            Text(
                                text = quantity,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.testable("txt_environment_graph_item_quantity.${item.id}", quantity)
                            )
                        }
                        // Condition
                        Text(
                            text = condition,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable("txt_environment_graph_item_condition.${item.id}", condition)
                        )
                    }
                }

                // Delete button — only where delete can succeed (an agent).
                if (removing) {
                    CircularProgressIndicator(modifier = Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                } else if (onDelete != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testableClickable("btn_delete_item_${item.id}") { onDelete() },
                    ) {
                        Icon(
                            imageVector = CIRISIcons.delete,
                            contentDescription = localizedString("mobile.env_delete"),
                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                        )
                    }
                }
            }

            // Notes
            item.notes?.let { notes ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable("txt_environment_graph_item_notes.${item.id}", notes)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddItemDialog(
    isCreating: Boolean,
    /** What the last press of Add came to, when the item was not added. */
    outcome: EnvironmentWrite?,
    onDismiss: () -> Unit,
    onCreate: (name: String, category: String, quantity: Int?, condition: String?, notes: String?) -> Unit
) {
    var name by remember { mutableStateOf("") }
    // Nothing is picked or filled in for the person, and what they leave out is not sent (CIRISClient#691).
    var category by remember { mutableStateOf<String?>(null) }
    var quantity by remember { mutableStateOf("") }
    var condition by remember { mutableStateOf<String?>(null) }
    var notes by remember { mutableStateOf("") }
    var expandedCategory by remember { mutableStateOf(false) }
    var expandedCondition by remember { mutableStateOf(false) }
    // Nine digits at most: a longer number would be drawn and not sent.
    val typeQuantity: (String) -> Unit = { typed -> quantity = typed.filter { c -> c.isDigit() }.take(9) }
    val canSubmit = name.isNotBlank() && category != null && !isCreating
    val submit: () -> Unit = {
        category?.let { picked ->
            onCreate(
                name,
                picked,
                quantity.toIntOrNull(),
                condition,
                notes.takeIf { it.isNotBlank() }
            )
        }
    }

    AlertDialog(
        modifier = Modifier.testable("card_environment_graph_add_form"),
        onDismissRequest = { if (!isCreating) onDismiss() },
        title = { Text(localizedString("mobile.env_add_item")) },
        text = {
            Column(
                modifier = Modifier.testableVerticalScroll(name = "environment_add_form"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                rememberTextInputDriver("input_environment_graph_name", name) { name = it }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(localizedString("mobile.env_item_name")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testable("input_environment_graph_name", name)
                )

                // Category dropdown
                ExposedDropdownMenuBox(
                    expanded = expandedCategory,
                    onExpandedChange = { expandedCategory = it }
                ) {
                    OutlinedTextField(
                        value = category?.let { getCategoryDisplayName(it) }.orEmpty(),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(localizedString("mobile.env_category")) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedCategory) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                            .testableWithHandler("opt_environment_graph_category") { expandedCategory = !expandedCategory }
                            .testable("opt_environment_graph_category", category ?: "none")
                    )
                    ExposedDropdownMenu(
                        expanded = expandedCategory,
                        onDismissRequest = { expandedCategory = false }
                    ) {
                        ENVIRONMENT_CATEGORIES.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(getCategoryDisplayName(cat)) },
                                onClick = {
                                    category = cat
                                    expandedCategory = false
                                },
                                modifier = Modifier.testableWithHandler("opt_environment_graph_category.$cat") {
                                    category = cat
                                    expandedCategory = false
                                }
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rememberTextInputDriver("input_environment_graph_quantity", quantity) { typeQuantity(it) }
                    OutlinedTextField(
                        value = quantity,
                        onValueChange = typeQuantity,
                        label = { Text(localizedString("mobile.env_qty")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testable("input_environment_graph_quantity", quantity)
                    )

                    // Condition dropdown
                    ExposedDropdownMenuBox(
                        expanded = expandedCondition,
                        onExpandedChange = { expandedCondition = it },
                        modifier = Modifier.weight(2f)
                    ) {
                        OutlinedTextField(
                            value = condition?.let { getConditionDisplayName(it) }.orEmpty(),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(localizedString("mobile.env_condition")) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedCondition) },
                            modifier = Modifier.menuAnchor().fillMaxWidth()
                                .testableWithHandler("opt_environment_graph_condition") { expandedCondition = !expandedCondition }
                                .testable("opt_environment_graph_condition", condition ?: "none")
                        )
                        ExposedDropdownMenu(
                            expanded = expandedCondition,
                            onDismissRequest = { expandedCondition = false }
                        ) {
                            // "none" is the way back to a condition not given.
                            listOf("none", "new", "good", "fair", "poor", "broken").forEach { cond ->
                                val pick = {
                                    condition = cond.takeIf { it != "none" }
                                    expandedCondition = false
                                }
                                DropdownMenuItem(
                                    text = { Text(if (cond == "none") localizedString("mobile.common_none") else getConditionDisplayName(cond)) },
                                    onClick = pick,
                                    modifier = Modifier.testableWithHandler("opt_environment_graph_condition.$cond") { pick() }
                                )
                            }
                        }
                    }
                }

                rememberTextInputDriver("input_environment_graph_notes", notes) { notes = it }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(localizedString("mobile.env_notes_optional")) },
                    modifier = Modifier.fillMaxWidth().testable("input_environment_graph_notes", notes),
                    minLines = 2
                )

                if (name.isBlank() || category == null) {
                    val reason = localizedString("mobile.env_add_reason")
                    Text(
                        text = reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testable("btn_environment_graph_add_submit__reason", reason)
                    )
                }
                if (outcome != null) {
                    WriteOutcomeLine(
                        outcome,
                        tag = if (outcome is EnvironmentWrite.Declined) "txt_environment_graph_add_declined" else "txt_environment_graph_add_unknown",
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = submit,
                enabled = canSubmit,
                modifier = Modifier.testableWithHandler("btn_environment_graph_add_submit", enabled = canSubmit) { submit() }
            ) {
                if (isCreating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(localizedString("mobile.env_add"))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isCreating,
                modifier = Modifier.testableWithHandler("btn_environment_graph_add_close", enabled = !isCreating) { onDismiss() }
            ) {
                Text(localizedString("mobile.env_cancel"))
            }
        }
    )
}

/**
 * One source of the enrichment: its name, how many things it lists, and what it reported, in words.
 */
@Composable
private fun SmartEnrichmentCard(key: String, value: String) {
    var expanded by remember { mutableStateOf(true) }

    // Parse the data structure
    val yes = localizedString("mobile.common_yes")
    val no = localizedString("mobile.common_no")
    val parsedData = remember(value, yes, no) { parseEnrichmentData(value, yes, no) }
    val source = getEnrichmentTitle(key)
    val title = parsedData.listed?.let { localizedString("mobile.env_items_count", mapOf("name" to source, "count" to it)) } ?: source

    Card(
        modifier = Modifier.fillMaxWidth().testable("row_environment_graph_source.$key", title),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Header with icon and title
            Row(
                modifier = Modifier.fillMaxWidth().testableClickable("enrichment_$key") {
                    expanded = !expanded
                },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        getEnrichmentIcon(key),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Icon(
                    if (expanded) CIRISMaterialIcons.Filled.ExpandLess else CIRISMaterialIcons.Filled.ExpandMore,
                    contentDescription = if (expanded) localizedString("mobile.common_collapse") else localizedString("mobile.common_expand")
                )
            }

            if (expanded) {
                Spacer(modifier = Modifier.height(12.dp))

                Column(modifier = Modifier.testable("txt_environment_graph_source_report.$key", reportText(parsedData))) {
                    when (parsedData) {
                        is ParsedEnrichmentData.ItemList -> {
                            // Group items if they have a grouping field
                            if (parsedData.groupedItems.isNotEmpty()) {
                                parsedData.groupedItems.forEach { (group, items) ->
                                    ItemGroupSection(group = group, items = items)
                                    Spacer(modifier = Modifier.height(8.dp))
                                }
                            }
                            // What has no group stands by itself
                            parsedData.items.filter { it.group == null }.forEach { item ->
                                SmartItemRow(item = item)
                            }
                        }
                        is ParsedEnrichmentData.KeyValueData -> {
                            KeyValueSection(data = parsedData.pairs)
                        }
                        is ParsedEnrichmentData.Words -> {
                            Text(
                                text = parsedData.text,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }
    }
}

/** What an open source draws, as its tag's text: its groups or its rows by name, its pairs, or the text itself. */
private fun reportText(data: ParsedEnrichmentData): String = when (data) {
    is ParsedEnrichmentData.ItemList -> (data.groupedItems.keys + data.items.filter { it.group == null }.map { it.name }).joinToString("\n")
    is ParsedEnrichmentData.KeyValueData -> data.pairs.joinToString("\n") { (key, value) -> "$key: $value" }
    is ParsedEnrichmentData.Words -> data.text
}

/**
 * What a source reported: a list of things, values under their names, or its words. Never the JSON it came in.
 */
internal sealed class ParsedEnrichmentData {
    /** How many things a list holds, for the source's header; null for anything that is no list. */
    abstract val listed: String?

    data class ItemList(
        val items: List<EnrichmentItem>,
        val groupedItems: Map<String, List<EnrichmentItem>>,
        override val listed: String
    ) : ParsedEnrichmentData()

    data class KeyValueData(val pairs: List<Pair<String, String>>) : ParsedEnrichmentData() {
        override val listed: String? get() = null
    }

    data class Words(val text: String) : ParsedEnrichmentData() {
        override val listed: String? get() = null
    }
}

/**
 * Single enrichment item (entity, player, etc.)
 */
internal data class EnrichmentItem(
    val name: String,
    val state: String?,
    val id: String?,
    val group: String?,
    val extraFields: List<Pair<String, String>>
)

/** Where a source puts the things it lists. */
private val LISTED_UNDER = listOf("entities", "players", "items", "data", "results")

/** What a player's row says besides its state: how loud it is and what it plays. */
private val PLAYER_FIELDS = listOf("volume_level", "media_title", "media_artist")

/**
 * What a source reported, as something to draw. The names and the values are the source's own words; [yes] and [no]
 * stand for its true and false. Pure, so every shape is testable without Compose.
 */
internal fun parseEnrichmentData(report: String, yes: String, no: String): ParsedEnrichmentData {
    val json = runCatching { Json.parseToJsonElement(report) }.getOrNull()
    val rows = when (json) {
        is JsonArray -> json
        is JsonObject -> LISTED_UNDER.mapNotNull { json[it] as? JsonArray }.maxByOrNull { it.size }
        else -> return ParsedEnrichmentData.Words(wordsOf(json ?: JsonPrimitive(report), yes, no))
    } ?: return ParsedEnrichmentData.KeyValueData(pairsOf(json as JsonObject, yes, no))

    val items = rows.mapNotNull { enrichmentItem(it, yes, no) }
    // A source that sends only the first of its things says how many there are.
    val total = ((json as? JsonObject)?.get("count") as? JsonPrimitive)?.intOrNull ?: 0
    return ParsedEnrichmentData.ItemList(
        items = items,
        groupedItems = items.filter { it.group != null }.groupBy { it.group!! }.toList().sortedBy { it.first }.toMap(),
        listed = if (total > items.size) "${items.size}/$total" else items.size.toString(),
    )
}

/** One thing a source lists; null when it says nothing of it. */
private fun enrichmentItem(row: JsonElement, yes: String, no: String): EnrichmentItem? {
    if (row !is JsonObject) return wordsOf(row, yes, no).takeIf { it.isNotBlank() }?.let { EnrichmentItem(it, null, null, null, emptyList()) }
    fun said(key: String): String? = row[key]?.let { wordsOf(it, yes, no) }?.takeIf { it.isNotBlank() }
    val entity = said("entity_id")
    val player = (row["attributes"] as? JsonObject).orEmpty() + row
    return EnrichmentItem(
        name = said("friendly_name") ?: said("name") ?: said("title") ?: entity?.substringAfter(".") ?: said("id")
            ?: pairsOf(row, yes, no).joinToString(" · ") { (key, value) -> "$key: $value" }.ifEmpty { return null },
        state = said("state"),
        id = entity ?: said("id"),
        group = said("domain") ?: said("type") ?: said("category"),
        extraFields = pairsOf(JsonObject(PLAYER_FIELDS.mapNotNull { key -> player[key]?.let { key to it } }.toMap()), yes, no),
    )
}

/** Every value of [report] under the name the source gave it. One inside another carries both names; an empty one is left out. */
private fun pairsOf(report: JsonObject, yes: String, no: String, under: String = ""): List<Pair<String, String>> =
    report.entries.filter { !it.key.startsWith("_") }.flatMap { (key, value) ->
        val name = if (under.isEmpty()) inWords(key) else "$under · ${inWords(key)}"
        when {
            value is JsonObject -> pairsOf(value, yes, no, name)
            key == "volume_level" && value is JsonPrimitive && value.doubleOrNull != null -> listOf(name to "${(value.doubleOrNull!! * 100).toInt()}%")
            else -> listOf(name to wordsOf(value, yes, no)).filter { it.second.isNotBlank() }
        }
    }

private fun wordsOf(value: JsonElement, yes: String, no: String): String = when (value) {
    is JsonNull -> ""
    is JsonPrimitive -> if (value.isString) value.content else value.booleanOrNull?.let { if (it) yes else no } ?: value.content
    is JsonArray -> value.map { wordsOf(it, yes, no) }.filter { it.isNotBlank() }.joinToString(", ")
    is JsonObject -> pairsOf(value, yes, no).joinToString(", ") { (key, said) -> "$key: $said" }
}

/** `volume_level` as "Volume level". */
private fun inWords(name: String): String = name.replace("_", " ").trim().replaceFirstChar { it.uppercase() }

@Composable
private fun getEnrichmentIcon(key: String) = when {
    key.contains("entities") || key.contains("ha_") -> CIRISIcons.home
    key.contains("players") || key.contains("ma_") -> CIRISMaterialIcons.Filled.Speaker
    key.contains("weather") -> CIRISMaterialIcons.Filled.WbSunny
    key.contains("wallet") || key.contains("balance") -> CIRISMaterialIcons.Filled.AccountBalance
    key.contains("location") || key.contains("navigation") -> CIRISIcons.location
    else -> CIRISMaterialIcons.Filled.DataObject
}

/** Sources that are products keep the product's name in every language. */
private val PRODUCT_SOURCES = mapOf("ha_list_entities" to "Home Assistant", "ma_play" to "Music Assistant")

/** A source's name, in the person's language where the bundle has a word for it; else the source's own name. */
@Composable
private fun getEnrichmentTitle(key: String): String =
    PRODUCT_SOURCES.entries.firstOrNull { it.key in key }?.value ?: when {
        key.contains("weather") -> localizedString("setup.weather_service")
        key.contains("location") || key.contains("navigation") -> localizedString("mobile.settings_location")
        else -> inWords(key.substringAfterLast(":"))
    }

@Composable
private fun ItemGroupSection(group: String, items: List<EnrichmentItem>) {
    var expanded by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(6.dp)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().testableClickable("group_$group") {
                    expanded = !expanded
                },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        getDomainIcon(group),
                        contentDescription = group,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = inWords(group),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "(${items.size})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    if (expanded) CIRISMaterialIcons.Filled.Remove else CIRISIcons.add,
                    contentDescription = if (expanded) localizedString("mobile.common_collapse") else localizedString("mobile.common_expand"),
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            if (expanded) {
                Spacer(modifier = Modifier.height(8.dp))
                items.forEach { item ->
                    SmartItemRow(item = item)
                }
            }
        }
    }
}

@Composable
private fun SmartItemRow(item: EnrichmentItem) {
    var showDetails by remember { mutableStateOf(false) }

    Column(modifier = Modifier.padding(start = 26.dp, top = 4.dp, bottom = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().testableClickable("item_${item.id ?: item.name}") {
                showDetails = !showDetails
            },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                // State indicator
                item.state?.let { state ->
                    val stateColor = getStateColor(state)
                    Icon(
                        CIRISMaterialIcons.Filled.Circle,
                        contentDescription = state,
                        modifier = Modifier.size(8.dp),
                        tint = stateColor
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1
                )
            }
            item.state?.let { state ->
                Text(
                    text = state,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Extra fields (volume, now playing, etc.)
        if (item.extraFields.isNotEmpty()) {
            item.extraFields.forEach { (label, value) ->
                Text(
                    text = "$label: $value",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(start = 16.dp),
                    maxLines = 1
                )
            }
        }

        // Show ID on expand
        if (showDetails && item.id != null) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Text(
                    text = localizedString("mobile.graph_node_id", "id", item.id),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(4.dp)
                )
            }
        }
    }
}

@Composable
private fun getStateColor(state: String) = when (state.lowercase()) {
    "on", "playing", "home", "open" -> MaterialTheme.colorScheme.primary
    "off", "idle", "closed", "locked", "paused" -> MaterialTheme.colorScheme.onSurfaceVariant
    "unavailable", "unknown" -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.tertiary
}

@Composable
private fun KeyValueSection(data: List<Pair<String, String>>) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(6.dp)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            data.forEach { (key, value) ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = key,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun CacheStatsCard(stats: EnrichmentCacheStatsData) {
    val entries = stats.entries?.toString() ?: NOT_READ
    val hits = stats.hits?.toString() ?: NOT_READ
    val misses = stats.misses?.toString() ?: NOT_READ
    val hitRate = stats.hitRatePct?.let { "$it%" } ?: NOT_READ
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = localizedString("mobile.env_cache_stats"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatItem(localizedString("mobile.env_stat_entries"), entries, Modifier.testable("stat_environment_graph_cache_entries", entries))
                StatItem(localizedString("mobile.env_stat_hits"), hits, Modifier.testable("stat_environment_graph_cache_hits", hits))
                StatItem(localizedString("mobile.env_stat_misses"), misses, Modifier.testable("stat_environment_graph_cache_misses", misses))
                StatItem(localizedString("mobile.env_stat_hit_rate"), hitRate, Modifier.testable("stat_environment_graph_cache_hit_rate", hitRate))
            }
        }
    }
}

@Composable
private fun StatItem(label: String, value: String, modifier: Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Entity data class for HA entities
 */
private data class EntityInfo(
    val entityId: String,
    val friendlyName: String,
    val state: String,
    val domain: String
)

/**
 * Parse ha_list_entities JSON response into grouped entities
 */
private fun parseEntities(json: String): Map<String, List<EntityInfo>> {
    val entities = mutableListOf<EntityInfo>()

    // Simple regex-based parsing for entity objects.
    // Use inline `(?s)` flag instead of RegexOption.DOT_MATCHES_ALL —
    // the latter is not exposed on every Kotlin/KMP target (was JVM-only
    // through Kotlin 2.0.x). The inline flag is portable across all
    // commonMain targets including wasmjs / native / iOS / Android.
    val entityPattern = Regex(
        "(?s)\\{[^{}]*\"entity_id\"\\s*:\\s*\"([^\"]+)\"[^{}]*\"state\"\\s*:\\s*\"([^\"]+)\"[^{}]*\"friendly_name\"\\s*:\\s*\"([^\"]+)\"[^{}]*\"domain\"\\s*:\\s*\"([^\"]+)\"[^{}]*\\}"
    )

    // Also try alternate field order
    val altPattern = Regex(
        "(?s)\\{[^{}]*\"entity_id\"\\s*:\\s*\"([^\"]+)\"[^{}]*\"friendly_name\"\\s*:\\s*\"([^\"]+)\"[^{}]*\"state\"\\s*:\\s*\"([^\"]+)\"[^{}]*\"domain\"\\s*:\\s*\"([^\"]+)\"[^{}]*\\}"
    )

    entityPattern.findAll(json).forEach { match ->
        entities.add(EntityInfo(
            entityId = match.groupValues[1],
            state = match.groupValues[2],
            friendlyName = match.groupValues[3],
            domain = match.groupValues[4]
        ))
    }

    // Try alternate pattern if no matches
    if (entities.isEmpty()) {
        altPattern.findAll(json).forEach { match ->
            entities.add(EntityInfo(
                entityId = match.groupValues[1],
                friendlyName = match.groupValues[2],
                state = match.groupValues[3],
                domain = match.groupValues[4]
            ))
        }
    }

    // If still no matches, try a more flexible approach
    if (entities.isEmpty()) {
        // Extract individual field values
        val entityIds = Regex("\"entity_id\"\\s*:\\s*\"([^\"]+)\"").findAll(json).map { it.groupValues[1] }.toList()
        val states = Regex("\"state\"\\s*:\\s*\"([^\"]+)\"").findAll(json).map { it.groupValues[1] }.toList()
        val names = Regex("\"friendly_name\"\\s*:\\s*\"([^\"]+)\"").findAll(json).map { it.groupValues[1] }.toList()
        val domains = Regex("\"domain\"\\s*:\\s*\"([^\"]+)\"").findAll(json).map { it.groupValues[1] }.toList()

        val minSize = minOf(entityIds.size, states.size, names.size, domains.size)
        for (i in 0 until minSize) {
            entities.add(EntityInfo(
                entityId = entityIds[i],
                state = states[i],
                friendlyName = names[i],
                domain = domains[i]
            ))
        }
    }

    return entities.groupBy { it.domain }.toList().sortedBy { it.first }.toMap()
}

/**
 * Domain icon mapping
 */
@Composable
private fun getDomainIcon(domain: String) = when (domain) {
    "light" -> CIRISMaterialIcons.Filled.Lightbulb
    "switch" -> CIRISMaterialIcons.Filled.ToggleOn
    "media_player" -> CIRISMaterialIcons.Filled.Speaker
    "climate" -> CIRISMaterialIcons.Filled.Thermostat
    "sensor" -> CIRISMaterialIcons.Filled.Sensors
    "binary_sensor" -> CIRISMaterialIcons.Filled.RadioButtonChecked
    "cover" -> CIRISMaterialIcons.Filled.Blinds
    "fan" -> CIRISMaterialIcons.Filled.Air
    "lock" -> CIRISIcons.lock
    "camera" -> CIRISMaterialIcons.Filled.CameraAlt
    "automation" -> CIRISMaterialIcons.Filled.AutoMode
    "person" -> CIRISIcons.person
    else -> CIRISMaterialIcons.Filled.Devices
}

/**
 * Specialized card for ha_list_entities data - groups by domain with expandable items
 */
@Composable
private fun EntityEnrichmentCard(key: String, value: String) {
    val entities = remember(value) { parseEntities(value) }
    val totalCount = entities.values.sumOf { it.size }
    var cardExpanded by remember { mutableStateOf(true) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth().testableClickable("enrichment_header_$key") {
                    cardExpanded = !cardExpanded
                },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        CIRISIcons.home,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Home Assistant",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "($totalCount entities)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    if (cardExpanded) CIRISMaterialIcons.Filled.ExpandLess else CIRISMaterialIcons.Filled.ExpandMore,
                    contentDescription = if (cardExpanded) "Collapse" else "Expand"
                )
            }

            if (cardExpanded) {
                Spacer(modifier = Modifier.height(12.dp))

                // Domain groups
                entities.forEach { (domain, domainEntities) ->
                    DomainSection(domain = domain, entities = domainEntities)
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun DomainSection(domain: String, entities: List<EntityInfo>) {
    var expanded by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(6.dp)
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            // Domain header
            Row(
                modifier = Modifier.fillMaxWidth().testableClickable("domain_$domain") {
                    expanded = !expanded
                },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        getDomainIcon(domain),
                        contentDescription = domain,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = domain.replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "(${entities.size})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    if (expanded) CIRISMaterialIcons.Filled.Remove else CIRISIcons.add,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            // Entity list when expanded
            if (expanded) {
                Spacer(modifier = Modifier.height(8.dp))
                entities.forEach { entity ->
                    EntityRow(entity = entity)
                }
            }
        }
    }
}

@Composable
private fun EntityRow(entity: EntityInfo) {
    var showDetails by remember { mutableStateOf(false) }

    Column(modifier = Modifier.padding(start = 26.dp, top = 4.dp, bottom = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().testableClickable("entity_${entity.entityId}") {
                showDetails = !showDetails
            },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                // State indicator
                val stateColor = when (entity.state.lowercase()) {
                    "on", "playing", "home", "open" -> MaterialTheme.colorScheme.primary
                    "off", "idle", "closed", "locked" -> MaterialTheme.colorScheme.onSurfaceVariant
                    "unavailable", "unknown" -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.tertiary
                }
                Icon(
                    CIRISMaterialIcons.Filled.Circle,
                    contentDescription = entity.state,
                    modifier = Modifier.size(8.dp),
                    tint = stateColor
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = entity.friendlyName,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1
                )
            }
            Text(
                text = entity.state,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Expandable details
        if (showDetails) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Text(
                    text = entity.entityId,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(4.dp)
                )
            }
        }
    }
}

@Composable
private fun getCategoryDisplayName(category: String): String = when (category) {
    "want" -> localizedString("mobile.env_cat_want")
    "need" -> localizedString("mobile.env_cat_need")
    "have" -> localizedString("mobile.env_cat_have")
    "can_borrow" -> localizedString("mobile.env_cat_can_borrow")
    "can_barter" -> localizedString("mobile.env_cat_can_barter")
    else -> category.replaceFirstChar { it.uppercase() }
}

@Composable
private fun getConditionDisplayName(condition: String): String = when (condition) {
    "new" -> localizedString("mobile.env_cond_new")
    "good" -> localizedString("mobile.env_cond_good")
    "fair" -> localizedString("mobile.env_cond_fair")
    "poor" -> localizedString("mobile.env_cond_poor")
    "broken" -> localizedString("mobile.env_cond_broken")
    else -> condition.replaceFirstChar { it.uppercase() }
}

@Composable
private fun getCategoryColor(category: String) = when (category) {
    "want" -> MaterialTheme.colorScheme.tertiaryContainer
    "need" -> MaterialTheme.colorScheme.errorContainer
    "have" -> MaterialTheme.colorScheme.primaryContainer
    "can_borrow" -> MaterialTheme.colorScheme.secondaryContainer
    "can_barter" -> MaterialTheme.colorScheme.surfaceVariant
    else -> MaterialTheme.colorScheme.surfaceVariant
}
