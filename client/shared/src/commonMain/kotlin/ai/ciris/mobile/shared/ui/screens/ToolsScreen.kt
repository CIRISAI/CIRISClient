package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.api.ToolInfoData
import ai.ciris.mobile.shared.api.ToolsResult
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.viewmodels.Reading
import ai.ciris.mobile.shared.viewmodels.ToolsScreenState
import ai.ciris.mobile.shared.viewmodels.answer
import ai.ciris.mobile.shared.viewmodels.failure
import ai.ciris.mobile.shared.viewmodels.stateWord
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Tools screen showing all available tools from all providers.
 *
 * Features:
 * - List of all tools with provider info
 * - Expandable cards with parameters and when_to_use
 * - Filter by category and provider
 * - Search functionality
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsScreen(
    state: ToolsScreenState,
    filteredTools: List<ToolInfoData>,
    categories: List<String>,
    providers: List<String>,
    onRefresh: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onCategoryFilter: (String?) -> Unit,
    onProviderFilter: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var expandedToolId by remember { mutableStateOf<String?>(null) }
    var showCategoryDropdown by remember { mutableStateOf(false) }
    var showProviderDropdown by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.nav_tools")) },
                actions = {
                    RefreshAction(
                        "btn_tools_refresh",
                        reading = state.list == Reading.Pending,
                        onRefresh = onRefresh,
                        reason = localizedString("mobile.common_loading")
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { paddingValues ->
        LazyColumn(
            // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
            state = rememberTestableLazyListState(name = "tools_list"),
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .testable("tools_list")
                .testable("state_tools_list", state.list.stateWord { if (it.tools.isEmpty()) "empty" else "populated" }),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Loading state
            if (state.list == Reading.Pending) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp)
                            .testable("tools_loading"),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            // Why there is no list: a failure, a refusal, or no AI assistant here. Each in its own words.
            state.list.failure()?.let { failure ->
                item {
                    ReadFailureBlock(failure, tagPrefix = "tools", refusedTag = "state_tools_list__refused")
                }
            }

            // Stats Card
            state.list.answer()?.let { answer ->
                item {
                    ToolsStatsCard(answer = answer)
                }
            }

            // Whatever the filters say: they are for the tools listed
            if (state.list.answer()?.tools?.isEmpty() == true) {
                item {
                    WordsCard("tools_empty", localizedString("mobile.tools_no_tools"))
                }
            }
            if (state.tools.isEmpty()) return@LazyColumn

            // Search and Filters
            item {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Search
                    rememberTextInputDriver("input_tools_query", state.searchQuery) { onSearchQueryChange(it) }
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChange,
                        modifier = Modifier.fillMaxWidth().testable("input_tools_query", state.searchQuery),
                        placeholder = { Text(localizedString("mobile.tools_search_placeholder")) },
                        leadingIcon = {
                            Icon(CIRISIcons.search, contentDescription = null)
                        },
                        singleLine = true
                    )

                    // Filters Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Category Filter
                        Box(modifier = Modifier.weight(1f)) {
                            FilterChip(
                                selected = state.selectedCategory != null,
                                onClick = { showCategoryDropdown = !showCategoryDropdown },
                                label = {
                                    Text(state.selectedCategory ?: localizedString("mobile.common_category"))
                                },
                                modifier = Modifier.fillMaxWidth()
                                    .testableWithHandler("opt_tools_category") { showCategoryDropdown = !showCategoryDropdown }
                                    .testable("opt_tools_category", state.selectedCategory ?: "all")
                            )
                            DropdownMenu(
                                expanded = showCategoryDropdown,
                                onDismissRequest = { showCategoryDropdown = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(localizedString("mobile.tools_all_categories")) },
                                    onClick = {
                                        onCategoryFilter(null)
                                        showCategoryDropdown = false
                                    },
                                    modifier = Modifier.testableWithHandler("opt_tools_category.all") {
                                        onCategoryFilter(null)
                                        showCategoryDropdown = false
                                    }
                                )
                                categories.forEach { category ->
                                    DropdownMenuItem(
                                        text = { Text(category) },
                                        onClick = {
                                            onCategoryFilter(category)
                                            showCategoryDropdown = false
                                        },
                                        modifier = Modifier.testableWithHandler("opt_tools_category.$category") {
                                            onCategoryFilter(category)
                                            showCategoryDropdown = false
                                        }
                                    )
                                }
                            }
                        }

                        // Provider Filter
                        Box(modifier = Modifier.weight(1f)) {
                            FilterChip(
                                selected = state.selectedProvider != null,
                                onClick = { showProviderDropdown = !showProviderDropdown },
                                label = {
                                    Text(
                                        text = state.selectedProvider?.take(15) ?: localizedString("mobile.common_provider"),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                                    .testableWithHandler("opt_tools_provider") { showProviderDropdown = !showProviderDropdown }
                                    .testable("opt_tools_provider", state.selectedProvider ?: "all")
                            )
                            DropdownMenu(
                                expanded = showProviderDropdown,
                                onDismissRequest = { showProviderDropdown = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(localizedString("mobile.tools_all_providers")) },
                                    onClick = {
                                        onProviderFilter(null)
                                        showProviderDropdown = false
                                    },
                                    modifier = Modifier.testableWithHandler("opt_tools_provider.all") {
                                        onProviderFilter(null)
                                        showProviderDropdown = false
                                    }
                                )
                                providers.forEach { provider ->
                                    DropdownMenuItem(
                                        text = { Text(provider) },
                                        onClick = {
                                            onProviderFilter(provider)
                                            showProviderDropdown = false
                                        },
                                        modifier = Modifier.testableWithHandler("opt_tools_provider.$provider") {
                                            onProviderFilter(provider)
                                            showProviderDropdown = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Tools Count
            item {
                Text(
                    text = if (filteredTools.size == 1) localizedString("mobile.tools_count_one")
                        else localizedString("mobile.tools_count", mapOf("count" to filteredTools.size.toString())),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable("stat_tools_count", filteredTools.size.toString())
                )
            }

            // Tools List
            items(filteredTools, key = { it.name }) { tool ->
                ToolCard(
                    tool = tool,
                    isExpanded = expandedToolId == tool.name,
                    onToggleExpand = {
                        expandedToolId = if (expandedToolId == tool.name) null else tool.name
                    }
                )
            }

            // The search and the filters leave none of the tools listed
            if (filteredTools.isEmpty()) {
                item {
                    WordsCard("txt_tools_no_match", localizedString("mobile.tools_no_match"))
                }
            }
        }
    }
}

/** A card that says one thing in the place of rows. */
@Composable
private fun WordsCard(tag: String, words: String) {
    Card(
        modifier = Modifier.fillMaxWidth().testable(tag, words),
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
                text = words,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ToolsStatsCard(
    answer: ToolsResult,
    modifier: Modifier = Modifier
) {
    val total = answer.totalTools?.toString() ?: NOT_READ
    val providers = answer.providerCount?.toString() ?: NOT_READ
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            StatColumn(
                label = localizedString("mobile.tools_total"),
                value = total,
                color = SemanticColors.Default.success,
                modifier = Modifier.testable("stat_tools_total", total)
            )
            StatColumn(
                label = localizedString("mobile.tools_providers"),
                value = providers,
                color = SemanticColors.Default.info,
                modifier = Modifier.testable("stat_tools_providers", providers)
            )
        }
    }
}

@Composable
private fun StatColumn(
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
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

@Composable
private fun ToolCard(
    tool: ToolInfoData,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val categoryColor = when (tool.category.lowercase()) {
        "secrets" -> Color(0xFFE91E63)      // Pink - special/sensitive
        "memory" -> Color(0xFF9C27B0)        // Purple - cognitive
        "communication" -> SemanticColors.Default.info  // Blue
        "system" -> Color(0xFF607D8B)        // Blue-gray - system
        "general" -> SemanticColors.Default.success    // Green
        else -> Color(0xFF795548)            // Brown - other
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testableClickable("tool_${tool.name}") { onToggleExpand() }
            .testableWithHandler("btn_tools_expand.${tool.name}") { onToggleExpand() },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = CIRISIcons.build,
                        contentDescription = null,
                        tint = categoryColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = tool.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        val provider = tool.provider.ifBlank { NOT_READ }
                        Text(
                            text = provider,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable("txt_tools_tool_provider.${tool.name}", provider)
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Category Badge
                    val category = tool.category.ifBlank { NOT_READ }
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = categoryColor.copy(alpha = 0.15f),
                        modifier = Modifier.testableResting("chip_tools_tool_category.${tool.name}", category)
                    ) {
                        Text(
                            text = category,
                            style = MaterialTheme.typography.labelSmall,
                            color = categoryColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    // Expand Icon
                    Icon(
                        imageVector = if (isExpanded) CIRISIcons.arrowUp else CIRISIcons.arrowDown,
                        contentDescription = if (isExpanded) localizedString("mobile.common_collapse") else localizedString("mobile.common_expand"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Description
            if (tool.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = tool.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (isExpanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testable("txt_tools_tool_description.${tool.name}", tool.description)
                )
            }

            // Expanded Content
            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HorizontalDivider()

                    // Cost. The AI assistant sends 0 for a tool that states none, so a 0 says nothing and is not drawn.
                    if (tool.cost == null || tool.cost > 0) {
                        val cost = tool.cost?.toString() ?: NOT_READ
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = localizedString("mobile.tools_cost"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = cost,
                                style = MaterialTheme.typography.bodyMedium,
                                color = SemanticColors.Default.warning,
                                modifier = Modifier.testable("stat_tools_tool_cost.${tool.name}", cost)
                            )
                        }
                    }

                    // When to Use
                    tool.whenToUse?.let { whenToUse ->
                        Column {
                            Text(
                                text = localizedString("mobile.tools_when_to_use"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = whenToUse,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testable("txt_tools_tool_when_to_use.${tool.name}", whenToUse)
                            )
                        }
                    }

                    // Parameters, by name
                    tool.parameters.let { params ->
                        if (params.isNotEmpty()) {
                            val required = localizedString("mobile.common_required")
                            Column {
                                Text(
                                    text = localizedString("mobile.tools_parameters"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.testable(
                                        "txt_tools_tool_parameters.${tool.name}",
                                        params.joinToString("\n") { if (it.required) "${it.name} ($required)" else it.name }
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        params.forEach { parameter ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Text(
                                                    text = parameter.name,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.Medium,
                                                    fontFamily = FontFamily.Monospace
                                                )
                                                if (parameter.required) {
                                                    Text(
                                                        text = "($required)",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
