package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.api.LogOrigin
import ai.ciris.mobile.shared.localization.localizedString
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import kotlinx.coroutines.launch

/**
 * System Logs (CSD-029).
 *
 * The owner's ruling of 2026-12-14 (CIRISClient#477), after a person on an
 * Android phone could not send logs for a call problem: "download always
 * available, logs are one stream, that is what filter is for", and the word a
 * person reads is "device", not "node".
 *
 * - **Download is always drawn**: it takes no source, mode or filter. It is
 *   disabled only while a download is being prepared, and the line under the
 *   bar says so (`mobile.logs_download_working`).
 * - **One list.** This device's lines and the agent's are one stream ordered by
 *   time; each line carries where it came from, and the filter narrows by
 *   level, by where it came from, by service and by search. There is no source
 *   to choose first.
 * - **Share is the act after a download** wherever the app can share (Android,
 *   iOS); desktop shows the folder.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsScreen(
    logsState: LogsScreenState,
    onRefresh: () -> Unit,
    onFilterChange: (LogsFilter) -> Unit,
    onSearchChange: (String) -> Unit,
    onToggleAutoScroll: () -> Unit,
    onNavigateBack: () -> Unit,
    /** Download the logs. Not optional: the action is drawn on every install, in every state. */
    onDownload: () -> Unit,
    modifier: Modifier = Modifier,
    /** What the last download did. */
    downloadState: ai.ciris.mobile.shared.viewmodels.LogsDownloadState =
        ai.ciris.mobile.shared.viewmodels.LogsDownloadState.Idle,
    /** Share the downloaded file; null where this app has no share sheet (desktop, the web). */
    onShare: (() -> Unit)? = null,
    /** Open the folder the file was saved to; null where there is none to open (phones, the web). */
    onShowInFolder: (() -> Unit)? = null,
) {
    var showFilters by remember { mutableStateOf(false) }
    var expandedLogId by remember { mutableStateOf<String?>(null) }
    val listState = rememberTestableLazyListState(name = "logs_list")
    val coroutineScope = rememberCoroutineScope()

    // Auto-scroll to bottom when new logs arrive
    LaunchedEffect(logsState.logs.size, logsState.autoScroll) {
        if (logsState.autoScroll && logsState.logs.isNotEmpty()) {
            listState.animateScrollToItem(logsState.logs.size - 1)
        }
    }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_system_logs")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation
                    // there to avoid the prior "back arrow + signet stacked"
                    // bug. Wider viewports (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testableClickable("btn_logs_back") { onNavigateBack() }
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
                    // ALWAYS drawn (CIRISClient#477). 0.6.11 hid it whenever the
                    // source was Node, and a person could not send logs. It is
                    // disabled only while a download is being prepared, and
                    // `logs_download_result` below says that.
                    TextButton(
                        onClick = { if (logsDownloadEnabled(downloadState)) onDownload() },
                        enabled = logsDownloadEnabled(downloadState),
                        modifier = Modifier.testableWithHandler(LogsTags.DOWNLOAD, enabled = logsDownloadEnabled(downloadState)) { onDownload() },
                    ) { Text(localizedString("mobile.logs_download")) }
                    // Filter toggle
                    TextButton(
                        onClick = { showFilters = !showFilters },
                        modifier = Modifier.testableClickable("btn_logs_toggle_filters") { showFilters = !showFilters }
                    ) {
                        Text(if (showFilters) localizedString("mobile.logs_hide_filters") else localizedString("mobile.logs_show_filters"))
                    }
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testableClickable("btn_logs_refresh") { onRefresh() }
                    ) {
                        Icon(
                            imageVector = CIRISIcons.refresh,
                            contentDescription = localizedString("mobile.common_refresh")
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            LogsDownloadResult(downloadState)
            // The act after a download, for whatever file was written (the
            // agent's zip or this device's own bundle): Share where the app
            // has a share sheet, the folder on a desktop.
            val after = logsAfterDownload(downloadState, canShare = onShare != null, canReveal = onShowInFolder != null)
            if (after.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (LogsAfterDownload.SHARE in after && onShare != null) {
                        Button(
                            onClick = onShare,
                            modifier = Modifier.testableClickable(LogsTags.SHARE) { onShare() },
                        ) { Text(localizedString("mobile.logs_share")) }
                    }
                    if (LogsAfterDownload.SHOW_IN_FOLDER in after && onShowInFolder != null) {
                        OutlinedButton(
                            onClick = onShowInFolder,
                            modifier = Modifier.testableClickable(LogsTags.SHOW_IN_FOLDER) { onShowInFolder() },
                        ) { Text(localizedString("mobile.logs_show_in_folder")) }
                    }
                }
            }

            // The filters, the unread lines and the error: one block that takes at
            // most half of what is left and scrolls inside it. Open above a list
            // that took everything, the filters left a phone's list no height
            // (the #427 pattern; check_scroll_reach.py).
            Column(Modifier.weight(1f, fill = false).fillMaxWidth().testableVerticalScroll(name = "logs_header")) {
            // Filters section
            if (showFilters) {
                LogsFiltersSection(
                    filter = logsState.filter,
                    searchQuery = logsState.searchQuery,
                    services = logsState.availableServices,
                    origins = logsState.origins,
                    autoScroll = logsState.autoScroll,
                    onFilterChange = onFilterChange,
                    onSearchChange = onSearchChange,
                    onToggleAutoScroll = onToggleAutoScroll
                )
            }

            // An origin that was asked and did not answer, while another did:
            // the lines that are shown are not all of them, and whose are
            // missing is said (never an empty list offered as the answer).
            logsState.unread.forEach { origin ->
                val text = localizedString(
                    if (origin == LogOrigin.AGENT) "mobile.logs_unread_agent" else "mobile.logs_unread_device"
                )
                Text(
                    text = text,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testable(LogsTags.unread(origin), text),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Error message
            logsState.error?.let { error ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp)
                        .testable("logs_error", error),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Text(
                        text = error,
                        modifier = Modifier.padding(12.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            } // logs_header

            // Stats bar
            LogsStatsBar(
                totalLogs = logsState.logs.size,
                autoScroll = logsState.autoScroll,
                level = logsState.filter.level,
            )

            // Logs list with dark terminal-like background
            // Weighted, not fillMaxSize: a list that took all the height left the
            // paused / auto-refresh line under it none, so it was never drawn.
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = MaterialTheme.shapes.small
            ) {
                if (logsState.isLoading && logsState.logs.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize().testable("logs_loading"),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.onSurface)
                    }
                } else if (logsShowsEmpty(logsState)) {
                    // "No matching logs" only after a read that SUCCEEDED. A
                    // failed read is the error card above, alone: a refusal is
                    // not a filter that matched nothing (CSD-029, CSD/3 §2.2).
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            modifier = Modifier.testable("logs_empty"),
                            text = localizedString("mobile.logs_no_matching"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                            .testable("logs_list"),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(logsState.logs) { log ->
                            LogEntryRow(
                                log = log,
                                isExpanded = expandedLogId == log.id,
                                onToggleExpand = {
                                    expandedLogId = if (expandedLogId == log.id) null else log.id
                                }
                            )
                        }
                    }
                }
            }

            // What the list is doing by itself: re-reading on a timer, or
            // waiting for a call to end (it does not re-read during one).
            if (logsState.pausedForCall) {
                val paused = localizedString("mobile.logs_paused_call")
                Text(
                    text = paused,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp)
                        .testable(LogsTags.PAUSED, paused),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (logsState.refreshIntervalSeconds > 0) {
                Text(
                    text = localizedString("mobile.logs_auto_refresh", mapOf("seconds" to logsState.refreshIntervalSeconds.toString())),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** The words for where a line came from: "Device" and "Agent". Never "Node" (CIRISClient#477). */
@Composable
private fun originLabel(origin: LogOrigin): String = localizedString(
    when (origin) {
        LogOrigin.DEVICE -> "mobile.source_device"
        LogOrigin.AGENT -> "mobile.source_agent"
    }
)

@Composable
private fun LogsFiltersSection(
    filter: LogsFilter,
    searchQuery: String,
    services: List<String>,
    origins: List<LogOrigin>,
    autoScroll: Boolean,
    onFilterChange: (LogsFilter) -> Unit,
    onSearchChange: (String) -> Unit,
    onToggleAutoScroll: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Search field
            rememberTextInputDriver("input_logs_search", searchQuery) { onSearchChange(it) }
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier.fillMaxWidth().testable("input_logs_search"),
                placeholder = { Text(localizedString("mobile.logs_search_placeholder")) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall
            )

            // Log level filter
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = localizedString("mobile.logs_level_label"),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.width(50.dp)
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // A level is a MINIMUM: INFO shows INFO, WARN and ERROR.
                    // ALL adds DEBUG and TRACE.
                    LOGS_LEVEL_CHOICES.forEach { level ->
                        FilterChip(
                            selected = filter.level == level,
                            onClick = { onFilterChange(filter.copy(level = level)) },
                            label = { Text(logsLevelLabel(level), fontSize = 11.sp) },
                            modifier = Modifier.testableClickable(LogsTags.level(level)) {
                                onFilterChange(filter.copy(level = level))
                            }
                        )
                    }
                }
            }

            // Where a line came from: drawn when this install has more than
            // one origin (a device with an agent). All of them by default.
            if (origins.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = localizedString("mobile.logs_source_label"),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.width(50.dp)
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = filter.origin == null,
                            onClick = { onFilterChange(filter.copy(origin = null)) },
                            label = { Text(localizedString("mobile.common_all"), fontSize = 11.sp) },
                            modifier = Modifier.testableClickable(LogsTags.origin(null)) {
                                onFilterChange(filter.copy(origin = null))
                            }
                        )
                        origins.forEach { origin ->
                            FilterChip(
                                selected = filter.origin == origin,
                                onClick = { onFilterChange(filter.copy(origin = origin)) },
                                label = { Text(originLabel(origin), fontSize = 11.sp) },
                                modifier = Modifier.testableClickable(LogsTags.origin(origin)) {
                                    onFilterChange(filter.copy(origin = origin))
                                }
                            )
                        }
                    }
                }
            }

            // Service filter
            if (services.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = localizedString("mobile.logs_service_label"),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.width(50.dp)
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = filter.service == null,
                            onClick = { onFilterChange(filter.copy(service = null)) },
                            label = { Text(localizedString("mobile.common_all"), fontSize = 11.sp) },
                            modifier = Modifier.testableClickable("chip_logs_service_all") {
                                onFilterChange(filter.copy(service = null))
                            }
                        )
                        services.take(5).forEach { service ->
                            FilterChip(
                                selected = filter.service == service,
                                onClick = { onFilterChange(filter.copy(service = service)) },
                                label = { Text(service.take(12), fontSize = 11.sp) },
                                modifier = Modifier.testableClickable("chip_logs_service_${service.lowercase().replace(" ", "_")}") {
                                    onFilterChange(filter.copy(service = service))
                                }
                            )
                        }
                    }
                }
            }

            // Limit and auto-scroll
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = localizedString("mobile.logs_limit_label"),
                        style = MaterialTheme.typography.bodySmall
                    )
                    listOf(50, 100, 200).forEach { limit ->
                        FilterChip(
                            selected = filter.limit == limit,
                            onClick = { onFilterChange(filter.copy(limit = limit)) },
                            label = { Text("$limit", fontSize = 11.sp) },
                            modifier = Modifier.testableClickable("chip_logs_limit_$limit") {
                                onFilterChange(filter.copy(limit = limit))
                            }
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(
                        checked = autoScroll,
                        onCheckedChange = { onToggleAutoScroll() },
                        modifier = Modifier.testableClickable("switch_logs_auto_scroll") { onToggleAutoScroll() }
                    )
                    Text(
                        text = localizedString("mobile.logs_auto_scroll"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
private fun LogsStatsBar(
    totalLogs: Int,
    autoScroll: Boolean,
    level: String?,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = localizedString("mobile.logs_entries", mapOf("count" to totalLogs.toString())),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium
        )
        // The level the list is cut at, with the filter closed too: the
        // default hides DEBUG, and the bar says so.
        Text(
            text = logsLevelLabel(level),
            modifier = Modifier.testable(LogsTags.LEVEL_SHOWN, logsLevelLabel(level)),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (autoScroll) {
            Text(
                text = localizedString("mobile.logs_auto_scroll_on"),
                style = MaterialTheme.typography.labelSmall,
                color = SemanticColors.Default.success
            )
        }
    }
}

@Composable
private fun LogEntryRow(
    log: LogEntryData,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val levelColor = getLogLevelColor(log.level)
    val hasMetadata = log.metadata.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.small)
            .then(
                if (hasMetadata) Modifier.testableClickable("item_log_entry_${log.id}") { onToggleExpand() }
                else Modifier
            )
            .padding(8.dp)
    ) {
        // Log level indicator bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(levelColor)
        )

        Spacer(modifier = Modifier.height(4.dp))

        // The line's facts: when, how severe, where it came from, which part.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Timestamp
            Text(
                text = log.formattedTime,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.sp,
                modifier = Modifier.testable("logs_row_ts_${log.rowKey}")
            )

            // Level badge
            Text(
                text = "[${log.level}]",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = levelColor,
                fontSize = 10.sp
            )

            // Where it came from: this device, or the agent on it. One list,
            // so every line says (CIRISClient#477).
            val from = originLabel(log.origin)
            Text(
                text = from,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.tertiary,
                fontSize = 10.sp,
                maxLines = 1,
                modifier = Modifier.testable(LogsTags.rowOrigin(log.rowKey), log.origin.name.lowercase())
            )

            // Service
            Text(
                text = "[${log.service}]",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = SemanticColors.Default.info,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            // Expand indicator
            if (hasMetadata) {
                Icon(
                    imageVector = if (isExpanded) CIRISIcons.arrowUp else CIRISIcons.arrowDown,
                    contentDescription = if (isExpanded) localizedString("mobile.logs_collapse") else localizedString("mobile.logs_expand"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // The line itself, on its own row: a phone has no width for it beside the facts.
        Text(
            text = log.message,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 11.sp,
            modifier = Modifier.fillMaxWidth().testable("logs_row_msg_${log.rowKey}"),
            maxLines = if (isExpanded) Int.MAX_VALUE else 2,
            overflow = TextOverflow.Ellipsis
        )

        // Expanded metadata
        if (isExpanded && hasMetadata) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = log.metadata,
                    modifier = Modifier.padding(8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp
                )
            }
        }
    }
}

private fun getLogLevelColor(level: String): Color {
    val colors = SemanticColors.Default
    return when (level.uppercase()) {
        "ERROR", "CRITICAL" -> colors.error
        "WARN", "WARNING" -> colors.warning
        "INFO" -> colors.info
        "DEBUG" -> colors.inactive
        else -> colors.inactive
    }
}

// Data classes

/**
 * The tags System Logs draws its controls under (CSD-029), in one place so a
 * test names them without a screen. There is no `dropdown_logs_source` and no
 * `menu_logs_source_*`: the source selector is gone (CIRISClient#477).
 */
object LogsTags {
    const val DOWNLOAD = "btn_logs_download"
    const val SHARE = "btn_logs_share"
    const val SHOW_IN_FOLDER = "btn_logs_show_in_folder"
    const val PAUSED = "txt_logs_paused"
    const val LEVEL_SHOWN = "txt_logs_level_shown"

    /** A level chip: `chip_logs_level_all`, `_info`, `_warn`, `_error`. */
    fun level(level: String?): String = "chip_logs_level_${level?.lowercase() ?: "all"}"

    /** A where-from chip: `chip_logs_origin_all`, `_device`, `_agent`. */
    fun origin(origin: LogOrigin?): String = "chip_logs_origin_${origin?.name?.lowercase() ?: "all"}"

    /** The line saying an origin was asked and did not answer: `txt_logs_unread_agent`, `txt_logs_unread_device`. */
    fun unread(origin: LogOrigin): String = "txt_logs_unread_${origin.name.lowercase()}"

    /** A row's where-from label: `txt_logs_row_origin_<rowKey>`, its value `device` or `agent`. */
    fun rowOrigin(rowKey: String): String = "txt_logs_row_origin_$rowKey"
}

/** The level chips, in order. A level is a minimum; null is everything. */
internal val LOGS_LEVEL_CHOICES: List<String?> = listOf(null, "INFO", "WARN", "ERROR")

/** What a level chip reads: `ALL`, `INFO+`, `WARN+`, `ERROR+`. Level names are not translated. */
internal fun logsLevelLabel(level: String?): String = if (level == null) "ALL" else "$level+"

/**
 * Pure: may Download be pressed? In every state but one: a download already
 * being prepared, which `logs_download_result` says in words
 * (`mobile.logs_download_working`). Whether it is DRAWN is not a question:
 * it always is (CIRISClient#477).
 */
internal fun logsDownloadEnabled(state: ai.ciris.mobile.shared.viewmodels.LogsDownloadState): Boolean =
    state != ai.ciris.mobile.shared.viewmodels.LogsDownloadState.Working

/** What is offered for the file a download wrote. */
enum class LogsAfterDownload { SHARE, SHOW_IN_FOLDER }

/**
 * Pure: the acts drawn right after a download. Only once a file was written
 * (the agent's zip or this device's own bundle): Share where the app has a
 * share sheet ([canShare]: Android with the logs FileProvider, iOS), the
 * folder where there is one to open ([canReveal]: desktop).
 */
internal fun logsAfterDownload(
    state: ai.ciris.mobile.shared.viewmodels.LogsDownloadState,
    canShare: Boolean,
    canReveal: Boolean,
): List<LogsAfterDownload> {
    val saved = state is ai.ciris.mobile.shared.viewmodels.LogsDownloadState.Saved ||
        state is ai.ciris.mobile.shared.viewmodels.LogsDownloadState.SavedLocal
    if (!saved) return emptyList()
    return listOfNotNull(
        LogsAfterDownload.SHARE.takeIf { canShare },
        LogsAfterDownload.SHOW_IN_FOLDER.takeIf { canReveal },
    )
}

/**
 * Pure: does [state] draw "No matching logs"? Only for a read that SUCCEEDED
 * and matched nothing — never under a failed read (CSD-029).
 */
internal fun logsShowsEmpty(state: LogsScreenState): Boolean =
    !state.isLoading && state.logs.isEmpty() && state.error == null

/** State for the Logs screen. */
data class LogsScreenState(
    /** The one stream: every origin's lines, oldest first, at most [LogsFilter.limit] of them. */
    val logs: List<LogEntryData> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val filter: LogsFilter = LogsFilter(),
    val searchQuery: String = "",
    val autoScroll: Boolean = true,
    val availableServices: List<String> = emptyList(),
    val refreshIntervalSeconds: Int = 10,
    /** Origins that were asked and did not answer while another did: their lines are not in [logs]. */
    val unread: Set<LogOrigin> = emptySet(),
    /** The origins this install has. The where-from filter is drawn when there is more than one. */
    val origins: List<LogOrigin> = listOf(LogOrigin.DEVICE),
    /** The list is not re-reading itself because a call or a ring is live. */
    val pausedForCall: Boolean = false,
)

/**
 * What narrows the one stream. [level] is a MINIMUM (INFO shows INFO, WARN and
 * ERROR; null shows everything) and INFO is the default: a node can write a
 * DEBUG line a millisecond during a call. [origin] is where a line came from;
 * null is every origin.
 */
data class LogsFilter(
    val level: String? = "INFO",
    val service: String? = null,
    val limit: Int = 100,
    val origin: LogOrigin? = null,
)

/**
 * Log entry data model for display
 */
data class LogEntryData(
    val id: String,
    val timestamp: String,
    val level: String,
    val service: String,
    val message: String,
    val metadata: String = "",
    val traceId: String? = null,
    /** Where the line came from: this device, or the agent on it. */
    val origin: LogOrigin = LogOrigin.DEVICE,
) {
    /**
     * The row's address in test tags (`logs_row_ts_<key>`, `logs_row_msg_<key>`,
     * CSD-029): the timestamp's digits to the second, the fractional digits
     * when the node sends them, and a short hash of [id] (or of [message] for
     * a row with no id) — `2026-09-25T09:31:29.123Z` → `20260925093129_123_<hash>`,
     * `2026-09-25T09:31:29Z` → `20260925093129_<hash>`. A flow knows the time
     * of the line it is looking for and cannot know [id], so the 14-digit
     * prefix is what it matches on (`logs_row_ts_20260925093129*`). The rest is
     * what keeps two rows written in the same second — or the same millisecond
     * — from registering under ONE tag (Codex, PR #115, #116): the hash is
     * always there, never traded for the fraction.
     */
    val rowKey: String
        get() {
            val second = timestamp.filter { it.isDigit() }.take(14)
            val fraction = timestamp.substringAfter('.', "").takeWhile { it.isDigit() }
            val row = id.ifBlank { message }.hashCode().toUInt().toString(36)
            return if (fraction.isEmpty()) "${second}_$row" else "${second}_${fraction}_$row"
        }

    val formattedTime: String
        get() = try {
            // Extract time from ISO format
            val time = timestamp.substringAfter("T").substringBefore("+").substringBefore("Z")
            // Include milliseconds if present
            if (time.contains(".")) {
                time.substringBefore(".") + "." + time.substringAfter(".").take(3)
            } else {
                time
            }
        } catch (e: Exception) {
            timestamp
        }
}

/** One line saying what the last log download did, or nothing before one. */
@Composable
private fun LogsDownloadResult(state: ai.ciris.mobile.shared.viewmodels.LogsDownloadState) {
    val text = when (state) {
        ai.ciris.mobile.shared.viewmodels.LogsDownloadState.Idle -> return
        ai.ciris.mobile.shared.viewmodels.LogsDownloadState.Working -> localizedString("mobile.logs_download_working")
        is ai.ciris.mobile.shared.viewmodels.LogsDownloadState.Saved ->
            if (state.fileCount != null) localizedString("mobile.logs_download_saved", mapOf("count" to state.fileCount.toString(), "where" to state.where))
            else localizedString("mobile.logs_download_saved_where", "where", state.where)
        is ai.ciris.mobile.shared.viewmodels.LogsDownloadState.SavedLocal -> {
            // This device's own logs were written. Why it is those and not the
            // agent's zip, then where they are.
            val device = localizedString("mobile.logs_download_device_saved", "where", state.where)
            when (state.cause) {
                ai.ciris.mobile.shared.viewmodels.LocalCause.NO_AGENT -> device
                ai.ciris.mobile.shared.viewmodels.LocalCause.AGENT_SILENT ->
                    localizedString("mobile.logs_download_agent_silent", "where", state.where)
                ai.ciris.mobile.shared.viewmodels.LocalCause.AGENT_REFUSED ->
                    localizedString("mobile.logs_download_local_only", mapOf("why" to state.why.orEmpty(), "where" to state.where))
                ai.ciris.mobile.shared.viewmodels.LocalCause.AGENT_TOO_OLD ->
                    localizedString("mobile.logs_download_too_old") + "\n" + device
                ai.ciris.mobile.shared.viewmodels.LocalCause.NOT_OWNER ->
                    localizedString("mobile.logs_download_not_owner") + "\n" + device
            }
        }
        is ai.ciris.mobile.shared.viewmodels.LogsDownloadState.NotWritten -> localizedString("mobile.logs_download_not_written")
        ai.ciris.mobile.shared.viewmodels.LogsDownloadState.AgentTooOld -> localizedString("mobile.logs_download_too_old")
        ai.ciris.mobile.shared.viewmodels.LogsDownloadState.NotOwner -> localizedString("mobile.logs_download_not_owner")
        is ai.ciris.mobile.shared.viewmodels.LogsDownloadState.Failed -> localizedString("mobile.logs_download_failed", "why", state.why)
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testable("logs_download_result", text),
    )
}
