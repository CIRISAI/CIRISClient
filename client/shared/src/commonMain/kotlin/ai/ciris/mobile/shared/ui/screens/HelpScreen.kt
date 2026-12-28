package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.platform.getAppVersion
import ai.ciris.mobile.shared.platform.getAppBuildNumber
import ai.ciris.mobile.shared.platform.openUrlInBrowser
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import ai.ciris.mobile.shared.viewmodels.SUPPORTED_LANGUAGES

/**
 * Where the app sends a person for help and to report a problem. One source: the Help screen's two buttons, and
 * the documentation link on the under-18 refusal at first run and at claim by code (CIRISClient#357).
 */
object HelpLinks {
    const val REPORT = "https://github.com/CIRISAI/CIRISAgent/issues"
    const val DOCS = "https://ciris.ai/docs"
}

/**
 * Help screen providing user documentation and support resources.
 *
 * Features:
 * - Expandable FAQ sections
 * - Quick start guide
 * - Links to documentation and support
 * - Version information
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(
    onNavigateBack: () -> Unit,
    /** This device's version as the app read it when it connected; null while nothing answered. Never read here. */
    deviceVersion: String?,
    modifier: Modifier = Modifier
) {
    val helpSections = remember { getHelpSections() }
    var expandedSections by remember { mutableStateOf(setOf<String>()) }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_help")) },
                navigationIcon = {
                    // Drawn only without the shell (a page before sign-in, HelpDoor): inside it ScreenTopBar leaves the
                    // arrow out and the shell's own back leaves.
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testableClickable("btn_help_back") { onNavigateBack() }
                    ) {
                        Icon(
                            imageVector = CIRISIcons.arrowBack,
                            contentDescription = localizedString("mobile.common_back")
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { paddingValues ->
        LazyColumn(
            // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
            state = rememberTestableLazyListState(name = "help_list"),
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
                .testable("help_sections"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            // Welcome header
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().testable("card_help_welcome"),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = localizedString("mobile.help_welcome_title"),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = localizedString("mobile.help_welcome_desc"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // Help sections
            items(helpSections) { section ->
                HelpSectionCard(
                    section = section,
                    isExpanded = section.id in expandedSections,
                    onToggle = {
                        expandedSections = if (section.id in expandedSections) {
                            expandedSections - section.id
                        } else {
                            expandedSections + section.id
                        }
                    }
                )
            }

            // Support links
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().testable("card_help_support")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = localizedString("mobile.help_support_title"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        OutlinedButton(
                            onClick = { openUrlInBrowser(HelpLinks.REPORT) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testableClickable("btn_help_github") {
                                    openUrlInBrowser(HelpLinks.REPORT)
                                }
                        ) {
                            Text(localizedString("mobile.help_report_issue"))
                        }

                        OutlinedButton(
                            onClick = { openUrlInBrowser(HelpLinks.DOCS) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testableClickable("btn_help_docs") {
                                    openUrlInBrowser(HelpLinks.DOCS)
                                }
                        ) {
                            Text(localizedString("mobile.help_documentation"))
                        }
                    }
                }
            }

            // Version info
            item {
                val version = localizedString("mobile.help_version_app", mapOf("version" to "v${getAppVersion()} (${getAppBuildNumber()})"))
                val device = deviceVersion?.let { localizedString("mobile.help_version_device", mapOf("version" to "v$it")) }
                    ?: localizedString("mobile.help_version_device_unknown")
                Card(
                    modifier = Modifier.fillMaxWidth().testable("card_help_about"),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = localizedString("mobile.help_about_name"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = version,
                            modifier = Modifier.testable("txt_help_version", version),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = device,
                            modifier = Modifier.testable("txt_help_device_version", device),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = localizedString("mobile.help_copyright"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HelpSectionCard(
    section: HelpSection,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth()
            .testableWithHandler("row_help_section.${section.id}") { onToggle() }
            .testable("row_help_section.${section.id}", localizedString(section.titleKey)),
        onClick = onToggle
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testableWithHandler("item_help_${section.id}") { onToggle() }
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = localizedString(section.titleKey),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (isExpanded) CIRISIcons.arrowUp else CIRISIcons.arrowDown,
                    contentDescription = localizedString(if (isExpanded) "mobile.common_collapse" else "mobile.common_expand"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Content (when expanded)
            if (isExpanded) {
                HorizontalDivider()
                val answers = section.items.map { listOfNotNull(localizedString(it.questionKey), it.answer(), it.cc).joinToString("\n") }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("txt_help_answer.${section.id}", answers.joinToString("\n"))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    section.items.forEach { item ->
                        HelpItem(item)
                    }
                }
            }
        }
    }
}

@Composable
private fun HelpItem(
    item: HelpItem,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = localizedString(item.questionKey),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = item.answer(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        item.cc?.let {
            Text(text = it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// Data classes
private data class HelpSection(
    val id: String,
    val titleKey: String,
    val items: List<HelpItem>
)

private data class HelpItem(
    val questionKey: String,
    val answerKey: String,
    /** What the answer names that the app knows better than a sentence does. */
    val params: Map<String, String> = emptyMap(),
    /** Where the CIRIS Constitution says it, on an answer that names a limit (CC 1.15.4). A reference, the same in every language. */
    val cc: String? = null
) {
    @Composable
    fun answer(): String = localizedString(answerKey, params)
}

// Help content
private fun getHelpSections(): List<HelpSection> = listOf(
    HelpSection(
        id = "getting_started",
        titleKey = "mobile.help_section_getting_started",
        items = listOf(
            HelpItem("mobile.help_q_what_is_ciris", "mobile.help_a_what_is_ciris"),
            HelpItem("mobile.help_q_how_to_chat", "mobile.help_a_how_to_chat"),
            HelpItem("mobile.help_q_credits", "mobile.help_a_credits")
        )
    ),
    HelpSection(
        id = "features",
        titleKey = "mobile.help_section_features",
        items = listOf(
            HelpItem("mobile.help_q_cognitive_states", "mobile.help_a_cognitive_states"),
            HelpItem("mobile.help_q_memory", "mobile.help_a_memory_graph"),
            HelpItem("mobile.help_q_tools", "mobile.help_a_tools")
        )
    ),
    HelpSection(
        id = "settings",
        titleKey = "mobile.help_section_settings",
        items = listOf(
            HelpItem("mobile.help_q_llm_config", "mobile.help_a_llm_config"),
            HelpItem("mobile.help_q_byok", "mobile.help_a_byok"),
            HelpItem("mobile.help_q_language", "mobile.help_a_language_choice", mapOf("count" to "${SUPPORTED_LANGUAGES.size}"))
        )
    ),
    HelpSection(
        id = "privacy",
        titleKey = "mobile.help_section_privacy",
        items = listOf(
            HelpItem("mobile.help_q_data_stored", "mobile.help_a_data_kept"),
            HelpItem("mobile.help_q_delete_data", "mobile.help_a_data_erase"),
            HelpItem("mobile.help_q_attestation", "mobile.help_a_attestation")
        )
    ),
    HelpSection(
        id = "troubleshooting",
        titleKey = "mobile.help_section_troubleshooting",
        items = listOf(
            HelpItem("mobile.help_q_app_slow", "mobile.help_a_app_slow"),
            HelpItem("mobile.help_q_no_response", "mobile.help_a_no_response"),
            HelpItem("mobile.help_q_credits_gone", "mobile.help_a_credits_gone")
        )
    ),
    HelpSection(
        id = "limits",
        titleKey = "mobile.help_section_limits",
        items = listOf(
            HelpItem("mobile.help_q_limit_translation", "mobile.help_a_limit_translation", cc = "CC 1.15.4"),
            HelpItem("mobile.help_q_limit_scores", "mobile.help_a_limit_scores", cc = "CC 3.4.5"),
            HelpItem("mobile.help_q_limit_removed_device", "mobile.help_a_limit_removed_device", cc = "CC 4.5.12.1, CC 3.3.6.1"),
            HelpItem("mobile.help_q_limit_deletion", "mobile.help_a_limit_deletion", cc = "CC 3.3.1")
        )
    )
)
