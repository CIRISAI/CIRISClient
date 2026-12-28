package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.*
import ai.ciris.mobile.shared.platform.rememberInputSinks
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableWithHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * A field whose value is picked from a list: a press opens it, and a flow may write the value itself. A plain press on a
 * read-only field never arrives, because the field takes it for its own focus.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SkillMenuField(
    label: String,
    tag: String,
    selected: String,
    /** Each value and the word for it. */
    options: List<Pair<String, String>>,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val word = options.firstOrNull { it.first == selected }?.second ?: selected
    rememberTextInputDriver(tag, selected, onValueChange = onPick)
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = word,
            onValueChange = {},
            label = { Text(label) },
            readOnly = true,
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor()
                .testableWithHandler(tag) { expanded = !expanded }
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { (value, optionWord) ->
                DropdownMenuItem(
                    text = { Text(optionWord) },
                    onClick = {
                        onPick(value)
                        expanded = false
                    }
                )
            }
        }
    }
}

/**
 * Dialog for editing a tool definition. [index]: its place in the draft, which is how the draft's check names it too.
 */
@Composable
fun ToolEditDialog(
    tool: ToolDefinition,
    isNew: Boolean,
    index: Int,
    onSave: (ToolDefinition) -> Unit,
    onDismiss: () -> Unit,
    /** Gets the tool as it is typed by now: the parameter's dialog takes this one's place. */
    onAddParameter: (ToolDefinition) -> Unit,
    modifier: Modifier = Modifier
) {
    var name by remember { mutableStateOf(tool.name) }
    var description by remember { mutableStateOf(tool.description) }
    var whenToUse by remember { mutableStateOf(tool.whenToUse) }
    var cost by remember { mutableStateOf(tool.cost.toString()) }
    var parameters by remember { mutableStateOf(tool.parameters) }
    fun typed() = ToolDefinition(
        name = name,
        description = description,
        whenToUse = whenToUse,
        cost = cost.toIntOrNull() ?: 0,
        parameters = parameters
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.9f)
                .testable("dialog_edit_tool"),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = localizedString(if (isNew) "mobile.skill_tool_add" else "mobile.common_edit"),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(CIRISIcons.close, contentDescription = localizedString("mobile.common_close"))
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Scrollable content
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item {
                        rememberTextInputDriver("input_tool_name", name) { name = it.lowercase().replace(" ", "_") }
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it.lowercase().replace(" ", "_") },
                            label = { Text(localizedString("mobile.skill_tool_name")) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testable("input_tool_name", name),
                            supportingText = { Text(localizedString("mobile.skill_tool_name_hint")) }
                        )
                    }

                    item {
                        rememberTextInputDriver("input_tool_description", description) { description = it }
                        OutlinedTextField(
                            value = description,
                            onValueChange = { description = it },
                            label = { Text(localizedString("mobile.skill_tool_desc")) },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testable("input_tool_description", description)
                        )
                    }

                    item {
                        rememberTextInputDriver("input_tool_cost", cost) { cost = it.filter { c -> c.isDigit() } }
                        OutlinedTextField(
                            value = cost,
                            onValueChange = { cost = it.filter { c -> c.isDigit() } },
                            label = { Text(localizedString("mobile.skill_tool_cost")) },
                            supportingText = { Text(localizedString("mobile.skill_tool_cost_hint")) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testable("input_tool_cost", cost)
                        )
                    }

                    item {
                        rememberTextInputDriver("input_tool_when_to_use", whenToUse) { whenToUse = it }
                        OutlinedTextField(
                            value = whenToUse,
                            onValueChange = { whenToUse = it },
                            label = { Text(localizedString("mobile.skill_tool_when")) },
                            placeholder = { Text(localizedString("mobile.skill_tool_when_placeholder")) },
                            minLines = 3,
                            maxLines = 6,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testable("input_tool_when_to_use", whenToUse)
                        )
                    }

                    // Parameters section
                    item {
                        Column {
                            Text(
                                text = localizedString("mobile.skill_tool_params"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(8.dp))

                            if (parameters.isEmpty()) {
                                Text(
                                    localizedString("mobile.skill_nothing_added"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    itemsIndexed(parameters) { index, param ->
                        ParameterListItem(
                            parameter = param,
                            index = index,
                            onDelete = {
                                parameters = parameters.toMutableList().apply { removeAt(index) }
                            }
                        )
                    }

                    item {
                        TextButton(
                            onClick = { onAddParameter(typed()) },
                            modifier = Modifier.testableWithHandler("btn_add_parameter") { onAddParameter(typed()) }
                        ) {
                            Icon(CIRISIcons.add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(localizedString("mobile.skill_tool_param_add"))
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Why Save is off
                if (name.isBlank()) {
                    val reason = localizedString("mobile.skill_error_tool_name", "index", (index + 1).toString())
                    Text(
                        text = reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.End).testable("btn_skills_tool_save__reason", reason)
                    )
                    Spacer(Modifier.height(4.dp))
                }

                // Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testableWithHandler("btn_cancel_tool") { onDismiss() }
                    ) {
                        Text(localizedString("mobile.common_cancel"))
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onSave(typed()) },
                        enabled = name.isNotBlank(),
                        modifier = Modifier.testableWithHandler("btn_save_tool", enabled = name.isNotBlank()) { onSave(typed()) }
                    ) {
                        Text(localizedString("mobile.common_save"))
                    }
                }
            }
        }
    }
}

@Composable
private fun ParameterListItem(
    parameter: ToolParameter,
    index: Int,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .testable("item_param_$index")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = parameter.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = " (${localizedString(parameter.type.textKey)})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (parameter.required) {
                        Text(
                            text = " ${localizedString("mobile.common_required")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                if (parameter.description.isNotBlank()) {
                    Text(
                        text = parameter.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                parameter.default?.let { default ->
                    Text(
                        text = "${localizedString("mobile.skill_param_default")}: $default",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(CIRISIcons.delete, contentDescription = localizedString("mobile.common_delete"))
            }
        }
    }
}

/**
 * Dialog for a new parameter of a tool.
 */
@Composable
fun ParameterEditDialog(
    parameter: ToolParameter,
    onSave: (ToolParameter) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var name by remember { mutableStateOf(parameter.name) }
    var type by remember { mutableStateOf(parameter.type) }
    var description by remember { mutableStateOf(parameter.description) }
    var required by remember { mutableStateOf(parameter.required) }
    var default by remember { mutableStateOf(parameter.default ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier.testable("dialog_edit_parameter"),
        title = {
            Text(localizedString("mobile.skill_tool_param_add"))
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                rememberTextInputDriver("input_param_name", name) { name = it.lowercase().replace(" ", "_") }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.lowercase().replace(" ", "_") },
                    label = { Text(localizedString("mobile.skill_tool_param_name")) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("input_param_name", name)
                )

                SkillMenuField(
                    label = localizedString("mobile.skill_tool_param_type"),
                    tag = "input_param_type",
                    selected = type.value,
                    options = ParameterType.entries.map { it.value to localizedString(it.textKey) },
                    onPick = { picked -> ParameterType.entries.find { it.value == picked }?.let { type = it } }
                )

                rememberTextInputDriver("input_param_description", description) { description = it }
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(localizedString("mobile.skill_tool_param_desc")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("input_param_description", description)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = required,
                        onCheckedChange = { required = it },
                        modifier = Modifier.testableWithHandler("checkbox_param_required") { required = !required }
                    )
                    Text(localizedString("mobile.common_required"))
                }

                rememberTextInputDriver("input_param_default", default) { default = it }
                OutlinedTextField(
                    value = default,
                    onValueChange = { default = it },
                    label = { Text(localizedString("mobile.skill_param_default")) },
                    supportingText = { Text(localizedString("mobile.common_optional")) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("input_param_default", default)
                )
            }
        },
        confirmButton = {
            val save = {
                onSave(
                    ToolParameter(
                        name = name,
                        type = type,
                        description = description,
                        required = required,
                        default = default.ifBlank { null }
                    )
                )
            }
            Button(
                onClick = save,
                enabled = name.isNotBlank(),
                modifier = Modifier.testableWithHandler("btn_save_param", enabled = name.isNotBlank()) { save() }
            ) {
                Text(localizedString("mobile.common_save"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testableWithHandler("btn_cancel_param") { onDismiss() }
            ) {
                Text(localizedString("mobile.common_cancel"))
            }
        }
    )
}

/**
 * Dialog for editing an environment variable requirement.
 */
@Composable
fun EnvVarEditDialog(
    envVar: EnvVarRequirement,
    isNew: Boolean,
    onSave: (EnvVarRequirement) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var name by remember { mutableStateOf(envVar.name) }
    var description by remember { mutableStateOf(envVar.description) }
    var required by remember { mutableStateOf(envVar.required) }
    var defaultValue by remember { mutableStateOf(envVar.defaultValue ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier.testable("dialog_edit_env_var"),
        title = {
            Text(localizedString(if (isNew) "mobile.skill_req_env_add" else "mobile.common_edit"))
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                rememberTextInputDriver("input_env_name", name) { name = it.uppercase().replace(" ", "_").replace("-", "_") }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.uppercase().replace(" ", "_").replace("-", "_") },
                    label = { Text(localizedString("mobile.community_create_name")) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("input_env_name", name),
                    supportingText = { Text(localizedString("mobile.skill_req_env_hint")) }
                )

                rememberTextInputDriver("input_env_description", description) { description = it }
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(localizedString("mobile.skill_tool_param_desc")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("input_env_description", description)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = required,
                        onCheckedChange = { required = it },
                        modifier = Modifier.testableWithHandler("checkbox_env_required") { required = !required }
                    )
                    Text(localizedString("mobile.common_required"))
                }

                // Under a card named for passwords, so what is typed here may be one: a flow never reads it back
                rememberInputSinks("input_env_default", sensitive = true)
                rememberTextInputDriver("input_env_default", defaultValue) { defaultValue = it }
                OutlinedTextField(
                    value = defaultValue,
                    onValueChange = { defaultValue = it },
                    label = { Text(localizedString("mobile.skill_param_default")) },
                    supportingText = { Text(localizedString("mobile.common_optional")) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("input_env_default")
                )
            }
        },
        confirmButton = {
            val save = {
                onSave(
                    EnvVarRequirement(
                        name = name,
                        description = description,
                        required = required,
                        defaultValue = defaultValue.ifBlank { null }
                    )
                )
            }
            Button(
                onClick = save,
                enabled = name.isNotBlank(),
                modifier = Modifier.testableWithHandler("btn_save_env", enabled = name.isNotBlank()) { save() }
            ) {
                Text(localizedString("mobile.common_save"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testableWithHandler("btn_cancel_env") { onDismiss() }
            ) {
                Text(localizedString("mobile.common_cancel"))
            }
        }
    )
}

/**
 * Dialog for adding a tag.
 */
@Composable
fun AddTagDialog(
    currentTags: List<String>,
    onAdd: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var tag by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier.testable("dialog_add_tag"),
        title = { Text(localizedString("mobile.skill_tag_add")) },
        text = {
            rememberTextInputDriver("input_tag", tag) { tag = it.lowercase().trim() }
            OutlinedTextField(
                value = tag,
                onValueChange = { tag = it.lowercase().trim() },
                label = { Text(localizedString("mobile.skill_tags")) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testable("input_tag", tag)
            )
        },
        confirmButton = {
            Button(
                onClick = { onAdd(tag) },
                enabled = tag.isNotBlank() && tag !in currentTags,
                modifier = Modifier.testableWithHandler("btn_add_tag", enabled = tag.isNotBlank() && tag !in currentTags) { onAdd(tag) }
            ) {
                Text(localizedString("mobile.env_add"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testableWithHandler("btn_cancel_tag") { onDismiss() }
            ) {
                Text(localizedString("mobile.common_cancel"))
            }
        }
    )
}
