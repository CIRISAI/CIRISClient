package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * Configuration management screen
 * Based on CIRISGUI-Standalone/apps/agui/app/config/page.tsx
 *
 * Features:
 * - Configuration sections grouped by prefix
 * - Search and filter configurations
 * - Edit configuration values
 * - Category filtering (adapters, services, security, etc.)
 * - **The mesh-config plane** (CIRISServer#346 / #365) at the head of the list
 *
 * # Two planes on one screen, never merged
 *
 * Everything below [MeshConfigSection] is the node's own SELF config plane —
 * dotted keys its OWNER sets and edits here. [MeshConfigSection] is the
 * federation-scoped mesh-config plane: what a subscribed TRUST ROOT asks of
 * this node, which this screen can only read and submit rows onto. The server
 * keeps their vocabularies apart on purpose (`mesh_config.baseline.*` in the
 * config plane vs persist's `mesh_config:` dimension prefix), and this screen
 * keeps them visually apart for the same reason: a shared spelling is how two
 * planes start looking like one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigScreen(
    configData: ConfigScreenData,
    isLoading: Boolean,
    searchQuery: String,
    selectedCategory: String?,
    expandedSections: Set<String>,
    onSearchQueryChange: (String) -> Unit,
    onCategorySelect: (String?) -> Unit,
    onToggleSection: (String) -> Unit,
    onUpdateConfig: (String, String) -> Unit,
    onDeleteConfig: (String) -> Unit,
    onRefresh: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * The mesh-config plane. Optional so a host that has not wired it yet still
     * renders the SELF plane — an absent section is honest about being absent,
     * where a section rendering defaults would not be.
     */
    meshConfigViewModel: ai.ciris.mobile.shared.viewmodels.MeshConfigViewModel? = null,
) {
    var showDeleteDialog by remember { mutableStateOf<String?>(null) }
    var editingConfig by remember { mutableStateOf<Pair<String, String>?>(null) }
    val filteredSections = configData.sections
        .filter { section ->
            (selectedCategory == null || section.category == selectedCategory) &&
            (searchQuery.isEmpty() ||
             section.name.contains(searchQuery, ignoreCase = true) ||
             section.items.any { it.key.contains(searchQuery, ignoreCase = true) })
        }

    Scaffold(
        modifier = Modifier.testable(
            "state_config_settings", configSettingsState(isLoading, configData.readFailure, filteredSections)
        ),
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_configuration")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation
                    // there to avoid the prior "back arrow + signet stacked"
                    // bug. Wider viewports (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testableClickable("btn_config_back") { onNavigateBack() }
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
                        modifier = Modifier.testableClickable("btn_config_refresh", enabled = !isLoading) { onRefresh() }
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
        if (isLoading && configData.sections.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .testable("config_loading"),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                // Search bar
                rememberTextInputDriver("input_config_search", searchQuery, onValueChange = onSearchQueryChange)
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .testable("input_config_search", searchQuery),
                    placeholder = { Text(localizedString("mobile.config_search_placeholder")) },
                    leadingIcon = {
                        Icon(
                            imageVector = CIRISIcons.search,
                            contentDescription = localizedString("mobile.tools_search_placeholder")
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )

                // Category chips
                CategoryChips(
                    categories = CONFIG_CATEGORIES,
                    selectedCategory = selectedCategory,
                    onCategorySelect = onCategorySelect,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Configuration sections
                LazyColumn(
                    // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
                    state = rememberTestableLazyListState(name = "config_list"),
                    modifier = Modifier.fillMaxSize().testable("config_sections"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // The MESH plane first, and separately: it is not one more
                    // section of the node's own config, it is another plane
                    // entirely — read-only values a trust root decided, each
                    // one carrying whether anything in this build reads it.
                    meshConfigViewModel?.let { vm ->
                        item(key = "mesh-config-plane") {
                            MeshConfigSection(viewModel = vm)
                        }
                        item(key = "mesh-config-divider") {
                            Column {
                                Spacer(modifier = Modifier.height(8.dp))
                                HorizontalDivider()
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = localizedString("surfaces.mesh_config.self_plane_below"),
                                    modifier = Modifier.testable("txt_config_self_plane_below"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    val readFailure = configData.readFailure
                    if (readFailure != null) {
                        // A failed read is said. It used to fall through to
                        // "no configurations found", which reads as a search
                        // miss (CSD-023, CSD/3 §2.2).
                        item {
                            ReadFailureBlock(
                                failure = readFailure,
                                tagPrefix = "config",
                                refusedTag = "state_config_settings__refused",
                                // The device's own store could not be read, and it says so (config.store_unavailable).
                                namedTag = "state_config_settings__unknown",
                                // The list is this device's own, with an AI assistant or without one.
                                notOnThisNode = localizedString("mobile.chat_moderation_not_on_this_node"),
                            )
                        }
                    } else if (filteredSections.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    modifier = Modifier.testable("config_empty"),
                                    text = localizedString("mobile.config_no_found"),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(filteredSections, key = { it.name }) { section ->
                            // The answered list's own state (CSD-023 `settings`), said by its first section.
                            val said = if (section === filteredSections.first()) Modifier.testable("state_config_settings__populated") else Modifier
                            ConfigSectionCard(
                                modifier = said,
                                section = section,
                                isExpanded = expandedSections.contains(section.name),
                                onToggle = { onToggleSection(section.name) },
                                onEditConfig = { key, value -> editingConfig = key to value },
                                onDeleteConfig = { showDeleteDialog = it }
                            )
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }
        }
    }

    // Edit dialog
    editingConfig?.let { (key, currentValue) ->
        EditConfigDialog(
            configKey = key,
            currentValue = currentValue,
            masked = configData.sections.flatMap { it.items }.firstOrNull { it.key == key }?.isSensitive
                ?: ai.ciris.mobile.shared.api.configKeyLooksSensitive(key),
            onConfirm = { newValue ->
                onUpdateConfig(key, newValue)
                editingConfig = null
            },
            onDismiss = { editingConfig = null }
        )
    }

    // Delete confirmation dialog
    showDeleteDialog?.let { key ->
        AlertDialog(
            onDismissRequest = { showDeleteDialog = null },
            title = { Text(localizedString("mobile.config_delete_title")) },
            text = { Text(localizedString("mobile.config_delete_confirm").replace("{key}", key)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteConfig(key)
                        showDeleteDialog = null
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.testableClickable("btn_config_confirm_delete") {
                        onDeleteConfig(key)
                        showDeleteDialog = null
                    }
                ) {
                    Text(localizedString("mobile.common_delete"))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteDialog = null },
                    modifier = Modifier.testableClickable("btn_config_cancel_delete") { showDeleteDialog = null }
                ) {
                    Text(localizedString("mobile.common_cancel"))
                }
            }
        )
    }
}

@Composable
private fun CategoryChips(
    categories: List<ConfigCategory>,
    selectedCategory: String?,
    onCategorySelect: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = selectedCategory == null,
            onClick = { onCategorySelect(null) },
            label = { Text(localizedString("mobile.common_all")) },
            modifier = Modifier.testableClickable("chip_config_category_all") {
                onCategorySelect(null)
            }
        )
        categories.take(3).forEach { category ->
            FilterChip(
                selected = selectedCategory == category.id,
                onClick = { onCategorySelect(category.id) },
                label = { Text(category.label) },
                modifier = Modifier.testableClickable("chip_config_category_${category.id}") {
                    onCategorySelect(category.id)
                }
            )
        }
    }
}

@Composable
private fun ConfigSectionCard(
    section: ConfigSection,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    onEditConfig: (String, String) -> Unit,
    onDeleteConfig: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth().testable("row_config_section.${section.name}", section.name),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testableClickable("item_config_section_${section.name.lowercase().replace(" ", "_")}") { onToggle() }
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isExpanded) CIRISIcons.arrowDown else CIRISIcons.arrowRight,
                    contentDescription = null
                )
                Column {
                    Text(
                        text = section.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${section.items.size} items",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            section.category?.let { categoryId ->
                CONFIG_CATEGORIES.find { it.id == categoryId }?.let { category ->
                    Surface(
                        color = category.color.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = category.label,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = category.color
                        )
                    }
                }
            }
        }

        // Expanded content
        AnimatedVisibility(visible = isExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                section.items.forEach { item ->
                    ConfigItemRow(
                        item = item,
                        onEdit = { onEditConfig(item.key, item.editValue) },
                        onDelete = { onDeleteConfig(item.key) }
                    )
                }
            }
        }
    }
}

/** The tag part a config key is written as in its row's tags. */
internal fun configTagKey(key: String): String = key.lowercase().replace(" ", "_")

/**
 * What a config row's value reads as: `********` while it is masked and not revealed, else the value. A masked value
 * ([ConfigItem.isSensitive]: the server's flag, or the key's name when the server sent none) is drawn only after the
 * owner presses Show (CSD-023).
 */
internal fun configValueShown(item: ConfigItem, revealed: Boolean): String =
    if (item.isSensitive && !revealed) "********" else item.displayValue

@Composable
internal fun ConfigItemRow(
    item: ConfigItem,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var revealed by remember(item.key) { mutableStateOf(false) }
    val tagKey = configTagKey(item.key)
    Card(
        modifier = modifier.fillMaxWidth().testable("row_config_setting.${item.key}", item.key),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.key,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    if (item.isSensitive) {
                        Surface(
                            color = SemanticColors.Default.warning.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            val sensitive = localizedString("mobile.config_sensitive")
                            Text(
                                text = sensitive,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    .testable("txt_config_sensitive.${item.key}", sensitive),
                                style = MaterialTheme.typography.labelSmall,
                                color = SemanticColors.Default.warning
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (item.isSensitive) {
                        val toggle = { revealed = !revealed }
                        TextButton(
                            onClick = toggle,
                            modifier = Modifier.testableClickable("btn_config_reveal_$tagKey") { toggle() }
                        ) {
                            Text(
                                localizedString(if (revealed) "mobile.settings_hide" else "mobile.settings_show"),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                    TextButton(
                        onClick = onEdit,
                        modifier = Modifier.testableClickable("btn_config_edit_$tagKey") { onEdit() }
                    ) {
                        Text(localizedString("mobile.common_edit"), style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier.testableClickable("btn_config_delete_$tagKey") { onDelete() }
                    ) {
                        Text(localizedString("mobile.common_delete"), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // Value display
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val shown = configValueShown(item, revealed)
                val masked = item.isSensitive && !revealed
                Text(
                    text = shown,
                    modifier = Modifier.padding(8.dp).testable("txt_config_value_$tagKey", text = shown)
                        .then(if (masked) Modifier.testable("txt_config_value_masked.${item.key}", shown) else Modifier),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 3
                )
            }

            // Metadata
            val changedBy = localizedString("mobile.config_updated")
                .replace("{date}", item.updatedAt)
                .replace("{user}", item.updatedBy)
            Text(
                text = changedBy,
                modifier = Modifier.testable("txt_config_changed_by.${item.key}", changedBy),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EditConfigDialog(
    configKey: String,
    currentValue: String,
    /** A masked setting is edited behind dots until Show is pressed, and automation never holds its text. */
    masked: Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var editedValue by remember { mutableStateOf(currentValue) }
    var revealed by remember(configKey) { mutableStateOf(false) }
    DisposableEffect(masked) {
        if (masked) ai.ciris.mobile.shared.platform.SensitiveInputs.mark("input_config_edit_value")
        onDispose { ai.ciris.mobile.shared.platform.SensitiveInputs.unmark("input_config_edit_value") }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(localizedString("mobile.common_edit") + " " + localizedString("mobile.screen_configuration")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    text = configKey,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                rememberTextInputDriver("input_config_edit_value", editedValue) { editedValue = it }
                OutlinedTextField(
                    value = editedValue,
                    onValueChange = { editedValue = it },
                    modifier = Modifier.fillMaxWidth().testable("input_config_edit_value"),
                    label = { Text(localizedString("mobile.tickets_notes_hint")) },
                    visualTransformation = if (masked && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
                    trailingIcon = if (masked) {
                        {
                            val toggle = { revealed = !revealed }
                            TextButton(
                                onClick = toggle,
                                modifier = Modifier.testableClickable("btn_config_edit_reveal") { toggle() }
                            ) {
                                Text(
                                    localizedString(if (revealed) "mobile.settings_hide" else "mobile.settings_show"),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    } else null,
                    // A password field is one line; the dots of a multi-line field would still show its shape.
                    minLines = if (masked && !revealed) 1 else 2,
                    maxLines = if (masked && !revealed) 1 else 5,
                    singleLine = masked && !revealed,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(editedValue) },
                enabled = editedValue != currentValue,
                modifier = Modifier.testableClickable("btn_config_dialog_save", enabled = editedValue != currentValue) { onConfirm(editedValue) }
            ) {
                Text(localizedString("mobile.common_save"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testableClickable("btn_config_dialog_cancel") { onDismiss() }
            ) {
                Text(localizedString("mobile.common_cancel"))
            }
        }
    )
}

// Data classes

data class ConfigScreenData(
    val sections: List<ConfigSection> = emptyList(),
    val totalConfigs: Int = 0,
    /** Why the last list read produced no list; null after a success (CSD-023). */
    val readFailure: ReadFailure? = null,
)

data class ConfigSection(
    val name: String,
    val items: List<ConfigItem>,
    val category: String? = null
)

data class ConfigItem(
    val key: String,
    val displayValue: String,
    val updatedAt: String,
    val updatedBy: String,
    val isSensitive: Boolean = false,
    /** What Edit opens with — a list or a dict as JSON (CSD-023). */
    val editValue: String = displayValue,
)

data class ConfigCategory(
    val id: String,
    val label: String,
    val description: String,
    val color: Color
)

val CONFIG_CATEGORIES = listOf(
    ConfigCategory("adapters", "Adapters", "Communication adapter configurations", SemanticColors.Default.accentSecondary),
    ConfigCategory("services", "Services", "Service-specific settings", SemanticColors.Default.info),
    ConfigCategory("security", "Security", "Security and authentication settings", SemanticColors.Default.error),
    ConfigCategory("database", "Database", "Database connection settings", SemanticColors.Default.success),
    ConfigCategory("limits", "Limits", "Rate limits and constraints", SemanticColors.Default.warning),
    ConfigCategory("workflow", "Workflow", "Task and workflow settings", SemanticColors.Default.accentTertiary),
    ConfigCategory("telemetry", "Telemetry", "Monitoring and telemetry", Color(0xFFF97316)) // Orange - no direct semantic equivalent
)

/** What the list's own tag says: how its read stands, by CSD-023's names. `isLoading` is a write's too. */
private fun configSettingsState(isLoading: Boolean, failure: ReadFailure?, shown: List<ConfigSection>): String = when {
    isLoading -> "loading"
    failure is ReadFailure.Failed && failure.because != null -> "unknown"
    failure != null -> failure.stateWord()
    shown.isEmpty() -> "empty"
    else -> "populated"
}
