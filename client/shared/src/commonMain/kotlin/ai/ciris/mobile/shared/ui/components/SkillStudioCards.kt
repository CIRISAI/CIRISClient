package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.*
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableWithHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Expandable card header component.
 */
@Composable
fun ExpandableCardHeader(
    icon: @Composable () -> Unit,
    title: String,
    count: Int? = null,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            icon()
            Text(
                text = if (count != null) "$title ($count)" else title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        Icon(
            imageVector = if (isExpanded) CIRISIcons.arrowUp else CIRISIcons.arrowDown,
            contentDescription = localizedString(if (isExpanded) "mobile.common_collapse" else "mobile.common_expand")
        )
    }
}

/**
 * Metadata card - name, description, version, category, tags.
 */
@Composable
fun MetadataCard(
    draft: SkillDraft,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    onUpdateName: (String) -> Unit,
    onUpdateDescription: (String) -> Unit,
    onUpdateVersion: (String) -> Unit,
    onUpdateCategory: (SkillCategory) -> Unit,
    onShowAddTagDialog: () -> Unit,
    onRemoveTag: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testable("card_metadata")
    ) {
        Column {
            ExpandableCardHeader(
                icon = { Icon(CIRISIcons.info, contentDescription = null) },
                title = localizedString("mobile.skill_card_identity"),
                isExpanded = isExpanded,
                onToggle = onToggle
            )

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HorizontalDivider()

                    // Name
                    rememberTextInputDriver("input_skill_name", draft.name, onValueChange = onUpdateName)
                    OutlinedTextField(
                        value = draft.name,
                        onValueChange = onUpdateName,
                        label = { Text(localizedString("mobile.skill_field_name")) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testable("input_skill_name", draft.name),
                        supportingText = { Text(localizedString("mobile.skill_field_name_hint")) }
                    )

                    // Description
                    rememberTextInputDriver("input_skill_description", draft.description, onValueChange = onUpdateDescription)
                    OutlinedTextField(
                        value = draft.description,
                        onValueChange = onUpdateDescription,
                        label = { Text(localizedString("mobile.skill_field_desc")) },
                        placeholder = { Text(localizedString("mobile.skill_field_desc_hint")) },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testable("input_skill_description", draft.description)
                    )

                    // Version and Category Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Version
                        rememberTextInputDriver("input_skill_version", draft.version, onValueChange = onUpdateVersion)
                        OutlinedTextField(
                            value = draft.version,
                            onValueChange = onUpdateVersion,
                            label = { Text(localizedString("mobile.skill_field_version")) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testable("input_skill_version", draft.version)
                        )

                        // Category
                        SkillMenuField(
                            label = localizedString("mobile.skill_tool_category"),
                            tag = "chip_category",
                            selected = draft.category.value,
                            options = SkillCategory.entries.map { it.value to localizedString(it.textKey) },
                            onPick = { picked -> SkillCategory.entries.find { it.value == picked }?.let(onUpdateCategory) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Tags
                    Column {
                        Text(
                            localizedString("mobile.skill_tags"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.testableResting("chip_tags_container")
                        ) {
                            items(draft.tags) { tag ->
                                InputChip(
                                    selected = true,
                                    onClick = {},
                                    label = { Text(tag) },
                                    trailingIcon = {
                                        IconButton(
                                            onClick = { onRemoveTag(tag) },
                                            modifier = Modifier.size(18.dp)
                                        ) {
                                            Icon(
                                                CIRISIcons.close,
                                                contentDescription = localizedString("mobile.common_remove"),
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                )
                            }
                            item {
                                AssistChip(
                                    onClick = onShowAddTagDialog,
                                    label = { Text(localizedString("mobile.skill_tag_add")) },
                                    leadingIcon = { Icon(CIRISIcons.add, contentDescription = null) },
                                    modifier = Modifier.testableWithHandler("btn_skills_tag_open") { onShowAddTagDialog() }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

/**
 * Tools list card with add/edit/delete.
 */
@Composable
fun ToolsCard(
    tools: List<ToolDefinition>,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    onAddTool: () -> Unit,
    onEditTool: (Int) -> Unit,
    onDeleteTool: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testable("card_tools")
    ) {
        Column {
            ExpandableCardHeader(
                icon = { Icon(CIRISIcons.build, contentDescription = null) },
                title = localizedString("mobile.skill_card_tools"),
                count = tools.size,
                isExpanded = isExpanded,
                onToggle = onToggle
            )

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider()

                    if (tools.isEmpty()) {
                        Text(
                            localizedString("mobile.skill_nothing_added"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        tools.forEachIndexed { index, tool ->
                            ToolListItem(
                                tool = tool,
                                index = index,
                                onEdit = { onEditTool(index) },
                                onDelete = { onDeleteTool(index) }
                            )
                        }
                    }

                    TextButton(
                        onClick = onAddTool,
                        modifier = Modifier.testableWithHandler("btn_add_tool") { onAddTool() }
                    ) {
                        Icon(CIRISIcons.add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(localizedString("mobile.skill_tool_add"))
                    }

                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun ToolListItem(
    tool: ToolDefinition,
    index: Int,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testable("item_tool_$index"),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tool.name.ifBlank { localizedString("mobile.owned_agents_unnamed") },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                if (tool.description.isNotBlank()) {
                    Text(
                        text = tool.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (tool.parameters.isNotEmpty()) {
                    Text(
                        text = "${localizedString("mobile.skill_tool_params")}: ${tool.parameters.joinToString(", ") { it.name }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
            Row {
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testableWithHandler("btn_edit_tool_$index") { onEdit() }
                ) {
                    Icon(CIRISIcons.edit, contentDescription = localizedString("mobile.common_edit"))
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testableWithHandler("btn_delete_tool_$index") { onDelete() }
                ) {
                    Icon(CIRISIcons.delete, contentDescription = localizedString("mobile.common_delete"))
                }
            }
        }
    }
}

/**
 * Environment variables card.
 */
@Composable
fun EnvVarsCard(
    envVars: List<EnvVarRequirement>,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    onAddEnvVar: () -> Unit,
    onEditEnvVar: (Int) -> Unit,
    onDeleteEnvVar: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testable("card_env_vars")
    ) {
        Column {
            ExpandableCardHeader(
                icon = { Icon(CIRISIcons.settings, contentDescription = null) },
                title = localizedString("mobile.skill_req_env"),
                count = envVars.size,
                isExpanded = isExpanded,
                onToggle = onToggle
            )

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider()

                    if (envVars.isEmpty()) {
                        Text(
                            localizedString("mobile.skill_nothing_added"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        envVars.forEachIndexed { index, envVar ->
                            EnvVarListItem(
                                envVar = envVar,
                                index = index,
                                onEdit = { onEditEnvVar(index) },
                                onDelete = { onDeleteEnvVar(index) }
                            )
                        }
                    }

                    TextButton(
                        onClick = onAddEnvVar,
                        modifier = Modifier.testableWithHandler("btn_add_env_var") { onAddEnvVar() }
                    ) {
                        Icon(CIRISIcons.add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(localizedString("mobile.skill_req_env_add"))
                    }

                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun EnvVarListItem(
    envVar: EnvVarRequirement,
    index: Int,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testable("item_env_var_$index"),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = envVar.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (envVar.required) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = localizedString("mobile.common_required"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                if (envVar.description.isNotBlank()) {
                    Text(
                        text = envVar.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row {
                IconButton(onClick = onEdit) {
                    Icon(CIRISIcons.edit, contentDescription = localizedString("mobile.common_edit"))
                }
                IconButton(onClick = onDelete) {
                    Icon(CIRISIcons.delete, contentDescription = localizedString("mobile.common_delete"))
                }
            }
        }
    }
}

/**
 * Required binaries card.
 */
@Composable
fun BinariesCard(
    binaries: List<String>,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    onAddBinary: (String) -> Unit,
    onRemoveBinary: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var newBinary by remember { mutableStateOf("") }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testable("card_binaries")
    ) {
        Column {
            ExpandableCardHeader(
                icon = { Icon(CIRISMaterialIcons.Filled.Terminal, contentDescription = null) },
                title = localizedString("mobile.skill_req_bins"),
                count = binaries.size,
                isExpanded = isExpanded,
                onToggle = onToggle
            )

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider()

                    if (binaries.isEmpty()) {
                        Text(
                            localizedString("mobile.skill_nothing_added"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(binaries) { binary ->
                                InputChip(
                                    selected = true,
                                    onClick = {},
                                    label = { Text(binary) },
                                    trailingIcon = {
                                        IconButton(
                                            onClick = { onRemoveBinary(binary) },
                                            modifier = Modifier.size(18.dp)
                                        ) {
                                            Icon(
                                                CIRISIcons.close,
                                                contentDescription = localizedString("mobile.common_remove"),
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newBinary,
                            onValueChange = { newBinary = it },
                            label = { Text(localizedString("mobile.skill_req_bins_add")) },
                            supportingText = { Text(localizedString("mobile.skill_req_bins_hint")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                if (newBinary.isNotBlank()) {
                                    onAddBinary(newBinary)
                                    newBinary = ""
                                }
                            }
                        ) {
                            Icon(CIRISIcons.add, contentDescription = localizedString("mobile.env_add"))
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

/**
 * Instructions (markdown) card.
 */
@Composable
fun InstructionsCard(
    instructions: String,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    onUpdateInstructions: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testable("card_instructions")
    ) {
        Column {
            ExpandableCardHeader(
                icon = { Icon(CIRISMaterialIcons.Filled.Description, contentDescription = null) },
                title = localizedString("mobile.skill_card_instruct"),
                isExpanded = isExpanded,
                onToggle = onToggle
            )

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    HorizontalDivider()
                    Spacer(Modifier.height(8.dp))

                    Text(
                        localizedString("mobile.skill_instruct_label"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))

                    rememberTextInputDriver("input_instructions_md", instructions, onValueChange = onUpdateInstructions)
                    OutlinedTextField(
                        value = instructions,
                        onValueChange = onUpdateInstructions,
                        placeholder = { Text(localizedString("mobile.skill_instruct_hint")) },
                        minLines = 10,
                        maxLines = 20,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testable("input_instructions_md", instructions)
                    )

                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}
