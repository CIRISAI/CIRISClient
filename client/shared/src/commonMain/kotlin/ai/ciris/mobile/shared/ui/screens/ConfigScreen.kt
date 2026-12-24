package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.ConfigEdit
import ai.ciris.mobile.shared.api.ConfigForm
import ai.ciris.mobile.shared.api.configEdit
import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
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
import kotlinx.serialization.json.JsonElement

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
    searchQuery: String,
    selectedCategory: String?,
    expandedSections: Set<String>,
    onSearchQueryChange: (String) -> Unit,
    onCategorySelect: (String?) -> Unit,
    onToggleSection: (String) -> Unit,
    /** Edit or Delete opens: what the last change came to is no longer said. */
    onAskChange: () -> Unit,
    onUpdateConfig: (String, String) -> Unit,
    onDeleteConfig: (String) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * The mesh-config plane. Optional so a host that has not wired it yet still
     * renders the SELF plane — an absent section is honest about being absent,
     * where a section rendering defaults would not be.
     */
    meshConfigViewModel: ai.ciris.mobile.shared.viewmodels.MeshConfigViewModel? = null,
) {
    var showDeleteDialog by remember { mutableStateOf<String?>(null) }
    var editingConfig by remember { mutableStateOf<ConfigItem?>(null) }
    // Held here, so a list that was read again after a change is where the person left it.
    // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
    val listState = rememberTestableLazyListState(name = "config_list")
    val filteredSections = configData.sections.orEmpty()
        .filter { section ->
            (selectedCategory == null || section.category == selectedCategory) &&
            (searchQuery.isEmpty() ||
             section.name.contains(searchQuery, ignoreCase = true) ||
             section.items.any { it.key.contains(searchQuery, ignoreCase = true) })
        }

    Scaffold(
        modifier = Modifier.testable(
            "state_config_settings", configSettingsState(configData, filteredSections)
        ),
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_configuration")) },
                actions = {
                    RefreshAction("btn_config_refresh", reading = configData.loading, onRefresh = onRefresh)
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
        if (configData.loading) {
            // Nothing of the last answer while a new one is asked for: a secret that Show had drawn is behind its dots
            // again, and nothing can be pressed twice.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .testable("config_loading"),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else if (configData.sections != null || configData.readFailure != null) {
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

                configData.writeNote?.let { WriteNoteLine(it) }

                // Configuration sections
                LazyColumn(
                    state = listState,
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
                                val nothing = localizedString("mobile.config_no_found")
                                Text(
                                    modifier = Modifier.testable("config_empty", nothing),
                                    text = nothing,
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
                                onEditConfig = {
                                    onAskChange()
                                    editingConfig = it
                                },
                                onDeleteConfig = {
                                    onAskChange()
                                    showDeleteDialog = it
                                }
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
    editingConfig?.let { item ->
        EditConfigDialog(
            item = item,
            onConfirm = { newValue ->
                onUpdateConfig(item.key, newValue)
                editingConfig = null
            },
            onDismiss = { editingConfig = null }
        )
    }

    // Delete confirmation: the setting reads as not set afterwards, and only somebody who knows its name can set it again
    showDeleteDialog?.let { key ->
        ConfirmSheet(
            title = localizedString("mobile.config_delete_title"),
            facts = listOf(
                ConfirmFact(localizedString("mobile.config_fact_setting"), key, mono = true),
                ConfirmFact(localizedString("mobile.adapter_remove_fact_what"), localizedString("mobile.config_delete_what")),
                ConfirmFact(
                    localizedString("network.peer_detail.sas_fact_signs"),
                    localizedString("network.peer_detail.sas_fact_signs_value")
                )
            ),
            confirmLabel = localizedString("mobile.common_delete"),
            onConfirm = {
                onDeleteConfig(key)
                showDeleteDialog = null
            },
            onDismiss = { showDeleteDialog = null },
            destructive = true,
            tagPrefix = "config_delete"
        )
    }
}

/** What the last change or delete came to, when this device did not confirm it: its no and why, or that nobody knows. */
@Composable
private fun WriteNoteLine(note: ConfigWriteNote) {
    val (tag, words) = when (note) {
        is ConfigWriteNote.Refused ->
            "txt_config_write_refused" to localizedString("mobile.config_write_refused", "reason", declinedReason(note.why))
        ConfigWriteNote.NotKnown -> "txt_config_write_not_known" to localizedString("mobile.child_safety_write_unanswered")
    }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testable(tag, words),
        colors = CardDefaults.cardColors(containerColor = SemanticColors.Default.warning.copy(alpha = 0.1f))
    ) {
        Text(text = words, modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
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
            val label = localizedString(category.labelKey)
            FilterChip(
                selected = selectedCategory == category.id,
                onClick = { onCategorySelect(category.id) },
                label = { Text(label) },
                modifier = Modifier.testableClickable("chip_config_category_${category.id}", label) {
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
    onEditConfig: (ConfigItem) -> Unit,
    onDeleteConfig: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val count = localizedString("mobile.config_section_count", "count", section.items.size.toString())
    val category = CONFIG_CATEGORIES.find { it.id == section.category }
    val badge = category?.let { localizedString(it.labelKey) }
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
                .testableClickable("item_config_section_${section.name.lowercase().replace(" ", "_")}", listOfNotNull(section.name, count, badge).joinToString("\n")) { onToggle() }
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
                        text = count,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (category != null && badge != null) {
                Surface(
                    color = category.color.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = badge,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = category.color
                    )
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
                        onEdit = { onEditConfig(item) },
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

            // Metadata: who changed it, and when if the device said so (this one names no time)
            val changedBy = when {
                item.updatedAt != null -> localizedString("mobile.config_updated", mapOf("date" to item.updatedAt, "user" to item.updatedBy))
                item.updatedBy.isNotBlank() -> localizedString("mobile.config_updated_by", "user", item.updatedBy)
                else -> null
            }
            if (changedBy != null) {
                Text(
                    text = changedBy,
                    modifier = Modifier.testable("txt_config_changed_by.${item.key}", changedBy),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun EditConfigDialog(
    item: ConfigItem,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    // A masked setting is edited behind dots until Show is pressed, and automation never holds its text.
    val masked = item.isSensitive
    var editedValue by remember { mutableStateOf(item.editValue) }
    var revealed by remember(item.key) { mutableStateOf(false) }
    DisposableEffect(masked) {
        if (masked) ai.ciris.mobile.shared.platform.SensitiveInputs.mark("input_config_edit_value")
        onDispose { ai.ciris.mobile.shared.platform.SensitiveInputs.unmark("input_config_edit_value") }
    }

    // Why Save is off: nothing was changed, or the text is not of the setting's type and would not be sent.
    val edit = configEdit(editedValue, item.value)
    val whyOff = when {
        editedValue == item.editValue -> localizedString("mobile.config_edit_unchanged")
        edit is ConfigEdit.Wants -> when (edit.form) {
            ConfigForm.TRUE_OR_FALSE -> localizedString("mobile.config_edit_wants_true_false")
            ConfigForm.WHOLE_NUMBER -> localizedString("mobile.config_edit_wants_whole_number")
            ConfigForm.NUMBER -> localizedString("mobile.config_edit_wants_number")
            ConfigForm.LIST_OR_GROUP -> localizedString("mobile.config_edit_wants_same_form")
        }
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(localizedString("mobile.common_edit") + " " + localizedString("mobile.screen_configuration")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    text = item.key,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                val label = localizedString("surfaces.mesh_config.write_value")
                rememberTextInputDriver("input_config_edit_value", editedValue) { editedValue = it }
                OutlinedTextField(
                    value = editedValue,
                    onValueChange = { editedValue = it },
                    modifier = Modifier.fillMaxWidth().testable("input_config_edit_value"),
                    label = { Text(label, modifier = Modifier.testable("txt_config_edit_value_label", label)) },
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
                if (whyOff != null) {
                    Text(
                        text = whyOff,
                        modifier = Modifier.testable("btn_config_dialog_save__reason", whyOff),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(editedValue) },
                enabled = whyOff == null,
                modifier = Modifier.testableClickable("btn_config_dialog_save", enabled = whyOff == null) { onConfirm(editedValue) }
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
    /** The settings as this device answered them; null while no answer of theirs is there. An empty list is an answer. */
    val sections: List<ConfigSection>? = null,
    /** Why the last list read produced no list; null after a success (CSD-023). */
    val readFailure: ReadFailure? = null,
    /** The list is asked for, and not answered yet. */
    val reading: Boolean = false,
    /** A change or a delete is on its way. */
    val writing: Boolean = false,
    /** What the last change or delete came to, when this device did not confirm it. */
    val writeNote: ConfigWriteNote? = null,
) {
    val loading: Boolean get() = reading || writing
}

/** What a change or a delete came to, when this device did not confirm it. */
sealed interface ConfigWriteNote {
    /** This device said no. [why] is its answer. */
    data class Refused(val why: Throwable) : ConfigWriteNote

    /** Nobody knows whether it was made. */
    data object NotKnown : ConfigWriteNote
}

data class ConfigSection(
    val name: String,
    val items: List<ConfigItem>,
    val category: String? = null
)

data class ConfigItem(
    val key: String,
    val displayValue: String,
    /** Null when the device named no time. */
    val updatedAt: String?,
    val updatedBy: String,
    val isSensitive: Boolean = false,
    /** What Edit opens with — a list or a dict as JSON (CSD-023). */
    val editValue: String = displayValue,
    /** The value as read, with its JSON type: an edit is written back as the same type. */
    val value: JsonElement? = null,
)

data class ConfigCategory(
    val id: String,
    val labelKey: String,
    val color: Color
)

val CONFIG_CATEGORIES = listOf(
    ConfigCategory("adapters", "mobile.nav_adapters", SemanticColors.Default.accentSecondary),
    ConfigCategory("services", "mobile.nav_services", SemanticColors.Default.info),
    ConfigCategory("security", "mobile.audit_security", SemanticColors.Default.error),
    ConfigCategory("database", "mobile.config_category_database", SemanticColors.Default.success),
    ConfigCategory("limits", "mobile.config_category_limits", SemanticColors.Default.warning),
    ConfigCategory("workflow", "mobile.config_category_workflow", SemanticColors.Default.accentTertiary),
    ConfigCategory("telemetry", "mobile.nav_telemetry", Color(0xFFF97316)) // Orange - no direct semantic equivalent
)

/** What the list's own tag says: how its read stands, by CSD-023's names. A change that is out may alter it, so it counts as loading. */
internal fun configSettingsState(data: ConfigScreenData, shown: List<ConfigSection>): String = when {
    data.loading -> "loading"
    data.readFailure is ReadFailure.Failed && data.readFailure.because != null -> "unknown"
    data.readFailure != null -> data.readFailure.stateWord()
    data.sections == null -> "idle"
    shown.isEmpty() -> "empty"
    else -> "populated"
}
