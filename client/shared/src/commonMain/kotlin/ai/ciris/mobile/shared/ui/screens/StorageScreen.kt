package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.MemoryStatsApiData
import ai.ciris.mobile.shared.ceg.messageTime
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.AgentModeStatus
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import kotlinx.coroutines.CancellationException

/**
 * Storage — CIRISPersist operator view (CSD-040).
 *
 * Surfaces the persist substrate's local facts: the graph store (total nodes,
 * by type/scope, recent activity) and the on-disk storage location. Read-only;
 * the agent surfaces what persist produces, it does not mutate it here.
 *
 * Two reads, asked at once, and a block for each that says how its own read
 * went (CSD-040 §2.1): the counters; an empty graph said as "not holding
 * anything yet" rather than as a zero; still reading; the device's no, with its
 * reason; a read that failed. The "On disk" card is the AGENT's
 * (`/v1/system/agent-mode`, no node route), and what is not there is said in its
 * place, because a card that is missing and a card that was never asked for look
 * identical (CSD-040 §6).
 *
 * `oldest` / `newest` are labelled approximate: the node computes them from
 * the first 1000-row page per scope, not a full scan (`memory_api.rs`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageScreen(
    apiClient: CIRISApiClient,
    modifier: Modifier = Modifier,
) {
    var stats by remember { mutableStateOf<StorageRead<MemoryStatsApiData>>(StorageRead.Idle) }
    var disk by remember { mutableStateOf<StorageRead<AgentModeStatus>>(StorageRead.Idle) }

    LaunchedEffect(Unit) {
        stats = StorageRead.Out
        stats = try {
            StorageRead.Got(apiClient.getMemoryStats())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.d("StorageScreen", "getMemoryStats failed: ${errorForLog(e)}")
            StorageRead.Not(graphFailure(e))
        }
    }
    LaunchedEffect(Unit) {
        disk = StorageRead.Out
        disk = try {
            StorageRead.Got(apiClient.getAgentMode())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.d("StorageScreen", "getAgentMode failed: ${errorForLog(e)}")
            StorageRead.Not(ReadFailure.of(e))
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            ScreenTopBar(title = { Text(localizedString("nav.surface.storage").ifEmpty { "Storage" }) })
        },
    ) { padding ->
        // The page has no refresh: leaving it and coming back is what asks again.
        val failedBody = localizedString("mobile.storage_read_failed_body")
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .testableVerticalScroll()
                .testable("screen_storage")
                // The two blocks stand in this column with no container of their own; each tag's value is its state.
                .testable("state_storage_store", stats.stateWord { if (storageGraphState(it) == StorageGraphState.EMPTY) "empty" else "populated" })
                .testable("state_storage_disk_read", disk.stateWord { "populated" }),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (val read = stats) {
                StorageRead.Idle -> {}
                StorageRead.Out -> StillReading(localizedString("mobile.storage_memories"), "storage_loading")
                is StorageRead.Not -> ReadFailureBlock(
                    failure = read.why,
                    tagPrefix = "storage",
                    refusedTag = "state_storage_store__refused",
                    inline = true,
                    failedBody = failedBody,
                )
                is StorageRead.Got -> GraphStore(read.value)
            }

            when (val read = disk) {
                StorageRead.Idle -> {}
                StorageRead.Out -> StillReading(localizedString("mobile.storage_on_disk"), "state_storage_disk_read__loading")
                // The disk facts are the agent's: a host without the route says so in their place.
                is StorageRead.Not -> ReadFailureBlock(
                    failure = read.why,
                    tagPrefix = "storage_disk",
                    refusedTag = "state_storage_disk_read__refused",
                    notOnThisNode = localizedString("mobile.storage_disk_not_on_this_node"),
                    inline = true,
                    failedBody = failedBody,
                )
                is StorageRead.Got -> StorageCard(title = localizedString("mobile.storage_on_disk"), testTag = "card_storage_disk") {
                    StatRow(localizedString("mobile.storage_data_folder"), read.value.dataDir, "row_storage_data_dir", mono = true)
                    StatRow(localizedString("mobile.storage_free_space"), formatBytes(read.value.availableDiskBytes), "row_storage_available")
                }
            }
        }
    }
}

/** The counters, or the line that says the store holds nothing. */
@Composable
private fun GraphStore(s: MemoryStatsApiData) {
    when (storageGraphState(s)) {
        // A number where there is nothing is a reading nobody took.
        StorageGraphState.EMPTY -> StateBlock(
            ListState.Empty(localizedString("mobile.storage_empty")),
            tag = "storage_empty",
            inline = true,
        )
        StorageGraphState.POPULATED -> StorageCard(title = localizedString("mobile.storage_memories"), testTag = "card_storage_graph") {
            StatRow(localizedString("mobile.storage_total"), s.totalNodes.toString(), "row_storage_total_nodes")
            // The device counts what changed in the window, not what was made in it.
            StatRow(localizedString("mobile.storage_changed_24h"), s.recentNodes24h.toString(), "row_storage_recent_nodes")
            s.oldestNodeDate?.let { StatRow(localizedString("mobile.storage_oldest_approx"), messageTime(it), "row_storage_oldest") }
            s.newestNodeDate?.let { StatRow(localizedString("mobile.storage_newest_approx"), messageTime(it), "row_storage_newest") }
            Text(
                localizedString("mobile.storage_dates_heuristic"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testable("row_storage_dates_heuristic"),
            )
        }
    }

    if (s.nodesByType.isNotEmpty()) {
        StorageCard(title = localizedString("mobile.storage_by_type"), testTag = "card_storage_by_type") {
            s.nodesByType.entries.sortedByDescending { it.value }.forEach { (k, v) ->
                StatRow(memoryWord("type", k), v.toString(), "row_storage_type_$k")
            }
        }
    }

    if (s.nodesByScope.isNotEmpty()) {
        StorageCard(title = localizedString("mobile.storage_by_scope"), testTag = "card_storage_by_scope") {
            s.nodesByScope.entries.sortedByDescending { it.value }.forEach { (k, v) ->
                StatRow(memoryWord("scope_name", k), v.toString(), "row_storage_scope_$k")
            }
        }
    }
}

/** The word for a memory's type or scope. One this app has no word for is drawn as the device sent it. */
@Composable
private fun memoryWord(kind: String, sent: String): String {
    val key = "mobile.memory_${kind}_$sent"
    return localizedString(key).takeIf { it != key } ?: sent
}

/** What is being read, and that it still is. */
@Composable
private fun StillReading(what: String, testTag: String) {
    val said = "$what · ${localizedString("mobile.state_loading")}"
    Row(
        modifier = Modifier.testable(testTag, said).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        Text(said, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One of the page's two reads: not asked yet, still out, answered, or not a reading. */
private sealed interface StorageRead<out T> {
    data object Idle : StorageRead<Nothing>
    data object Out : StorageRead<Nothing>
    data class Got<T>(val value: T) : StorageRead<T>
    data class Not(val why: ReadFailure) : StorageRead<Nothing>
}

/** The state the read's block is in, as CSD-040 names it. */
private fun <T> StorageRead<T>.stateWord(answered: (T) -> String): String = when (this) {
    StorageRead.Idle -> "idle"
    StorageRead.Out -> "loading"
    is StorageRead.Got -> answered(value)
    is StorageRead.Not -> why.stateWord()
}

/**
 * Why there are no counters. Every device serves this read itself. The device's own reason (its store has no memory
 * graph, or the graph can't be read) is its no to the count, also where its status is a 5xx (CSD-040 §2.1).
 */
private fun graphFailure(e: Exception): ReadFailure {
    val failure = ReadFailure.of(e).servedEverywhere()
    return (failure as? ReadFailure.Failed)?.because?.let { ReadFailure.Refused(it, failure.detail) } ?: failure
}

/** Whether the graph-store card has anything to count. Pure, so the empty state is tested without Compose. */
enum class StorageGraphState { POPULATED, EMPTY }

fun storageGraphState(stats: MemoryStatsApiData): StorageGraphState =
    if (stats.totalNodes <= 0 && stats.nodesByType.isEmpty() && stats.nodesByScope.isEmpty()) StorageGraphState.EMPTY
    else StorageGraphState.POPULATED

@Composable
private fun StorageCard(title: String, testTag: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().testable(testTag),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun StatRow(label: String, value: String, testTag: String, mono: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth().testable(testTag),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
        )
    }
}

/** A size in the largest unit that leaves a whole number to read. Nothing free, or an empty file, is a reading; a missing one is not. */
internal fun formatBytes(bytes: Long?): String {
    if (bytes == null || bytes < 0) return NOT_READ
    if (bytes < 1024) return "$bytes B"
    var size = bytes / 1024.0
    var unit = "KB"
    for (next in listOf("MB", "GB")) {
        if (size < 1024) break
        size /= 1024
        unit = next
    }
    return "${(size * 10).toLong() / 10.0} $unit"
}
