package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.DiskFacts
import ai.ciris.mobile.shared.models.LifecycleFacts
import ai.ciris.mobile.shared.models.MeshFacts
import ai.ciris.mobile.shared.models.NodeFacts
import ai.ciris.mobile.shared.models.NodePlane
import ai.ciris.mobile.shared.models.NodePlanes
import ai.ciris.mobile.shared.models.OwnerFacts
import ai.ciris.mobile.shared.models.RoomsFacts
import ai.ciris.mobile.shared.platform.testable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** The tags of an edition-2 device's blocks, each by the block's name in the answer (CSD-025). */
internal object SystemPlaneTags {
    fun card(block: String): String = "card_system_plane.$block"
    fun facts(block: String): String = "txt_system_plane_facts.$block"
    fun unreadable(block: String): String = "txt_system_plane_unreadable.$block"
}

/** A line of a card: what it is about and what the device says of it, or, without a [value], a sentence. A [long] value stands under its name, not beside it. */
private data class Fact(val name: String, val value: String? = null, val long: Boolean = false)

/**
 * What an edition-2 device says of itself, a card for each block it sent (CSD-025 §2.1): a title over lines of fact and
 * value. A fact the block did not carry has no line, and a block that could not be read says so. Keys, ids and the
 * engine's own counters are not drawn.
 */
@Composable
internal fun NodePlaneCards(planes: NodePlanes) {
    PlaneCard("node", localizedString("mobile.identity_this_device_title"), planes.node) { nodeLines(it) }
    PlaneCard("owner", localizedString("operator_ui.owner"), planes.owner) { ownerLines(it) }
    PlaneCard("mesh", localizedString("network.title"), planes.mesh) { meshLines(it) }
    PlaneCard("rooms", localizedString("operator_ui.rooms"), planes.rooms) { roomsLines(it) }
    PlaneCard("disk", localizedString("nav.surface.storage"), planes.disk) { diskLines(it) }
    PlaneCard("lifecycle", localizedString("operator_ui.activity"), planes.lifecycle) { lifecycleLines(it) }
}

@Composable
private fun <T : Any> PlaneCard(block: String, title: String, plane: NodePlane<T>?, lines: @Composable (T) -> List<Fact>) {
    if (plane == null) return
    Card(modifier = Modifier.fillMaxWidth().testable(SystemPlaneTags.card(block), title)) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            when (plane) {
                is NodePlane.Read -> FactLines(SystemPlaneTags.facts(block), lines(plane.facts))
                is NodePlane.Unread -> FactLines(
                    SystemPlaneTags.unreadable(block),
                    listOfNotNull(
                        Fact(localizedString("operator_ui.part_unread")),
                        // The device's own reason, as it sent it: it has no other words for it, and no id.
                        plane.why?.let { Fact(localizedString("mobile.trust_root_banner_label"), it, long = true) },
                    ),
                )
            }
        }
    }
}

@Composable
private fun FactLines(tag: String, lines: List<Fact>) {
    Column(
        modifier = Modifier.fillMaxWidth().testable(tag, lines.joinToString("\n") { fact -> fact.value?.let { "${fact.name}: $it" } ?: fact.name }),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        lines.forEach { fact ->
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = fact.name,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Measured first, so the name has all the room the value leaves.
                if (fact.value != null && !fact.long) ValueText(fact.value, Modifier.padding(start = 12.dp).widthIn(max = 200.dp), TextAlign.End)
            }
            if (fact.value != null && fact.long) ValueText(fact.value)
        }
    }
}

@Composable
private fun ValueText(value: String, modifier: Modifier = Modifier, align: TextAlign? = null) = Text(
    text = value,
    modifier = modifier,
    style = MaterialTheme.typography.bodySmall,
    fontWeight = FontWeight.Medium,
    textAlign = align,
)

@Composable
private fun nodeLines(node: NodeFacts): List<Fact> = listOfNotNull(
    node.version?.let { Fact(localizedString("mobile.wa_identity_template_version"), it) },
    node.startedAt?.let { Fact(localizedString("operator_ui.running_since"), rosterTimeText(it)) },
)

@Composable
private fun ownerLines(owner: OwnerFacts): List<Fact> = listOf(
    Fact(
        localizedString("operator_ui.has_owner"),
        localizedString(if (owner.owned) "mobile.files_custody_yes" else "mobile.files_custody_no"),
    ),
)

@Composable
private fun meshLines(mesh: MeshFacts): List<Fact> = listOfNotNull(
    mesh.running?.let {
        Fact(
            localizedString("mobile.telemetry_state"),
            localizedString(if (it) "mobile.adapter_state_running" else "mobile.adapter_state_stopped"),
        )
    },
    mesh.connections?.let { Fact(localizedString("operator_ui.connections"), countWord(it)) },
    mesh.identified?.let { Fact(localizedString("operator_ui.connections_identified"), countWord(it)) },
)

@Composable
private fun roomsLines(rooms: RoomsFacts): List<Fact> = listOf(
    if (rooms.count == null) Fact(localizedString("config.node_unowned"))
    else Fact(localizedString("operator_ui.owner_rooms"), countWord(rooms.count)),
)

@Composable
private fun diskLines(disk: DiskFacts): List<Fact> = listOfNotNull(
    disk.level?.let { Fact(localizedString("operator_ui.space"), spaceWord(it)) },
    disk.free?.let { Fact(localizedString("mobile.storage_free_space"), storedWord(it)) },
    disk.limit?.let { Fact(localizedString("operator_ui.space_limit"), storedWord(it)) },
    // Without a limit it is the free space again.
    disk.left?.takeIf { disk.limit != null }?.let { Fact(localizedString("operator_ui.space_usable"), storedWord(it)) },
    disk.used?.let { Fact(localizedString("operator_ui.space_used"), storedWord(it)) },
    disk.database?.let { Fact(localizedString("mobile.config_category_database"), storedWord(it)) },
    disk.journal?.let { Fact(localizedString("operator_ui.database_journal"), storedWord(it)) },
    disk.logs?.let { Fact(localizedString("nav.surface.logs"), storedWord(it)) },
    disk.other?.let { Fact(localizedString("operator_ui.other_files"), storedWord(it)) },
)

@Composable
private fun lifecycleLines(lifecycle: LifecycleFacts): List<Fact> = listOfNotNull(
    lifecycle.phase?.let { Fact(localizedString("mobile.telemetry_state"), phaseWord(it)) },
    lifecycle.jobs?.let { Fact(localizedString("operator_ui.jobs_running"), countWord(it)) },
    lifecycle.load?.let { Fact(localizedString("operator_ui.load"), loadWord(it)) },
    lifecycle.cpu?.let { Fact(localizedString("mobile.telemetry_cpu_usage"), loadWord(it)) },
)

/** How short of space the device says it is (`src/disk_watch.rs`: at `full` it takes no more files). A word this app does not know, as sent. */
@Composable
private fun spaceWord(level: String): String = when (level) {
    "normal" -> localizedString("operator_ui.space_normal")
    "low" -> localizedString("operator_ui.space_low")
    "very_low" -> localizedString("operator_ui.space_very_low")
    "full" -> localizedString("operator_ui.space_full")
    else -> level
}

/** Whether the device does its regular jobs, or lets them wait because its app is in the background (`src/node_lifecycle.rs`). */
@Composable
private fun phaseWord(phase: String): String = when (phase) {
    "foreground" -> localizedString("network.interfaces.status.active")
    "background" -> localizedString("operator_ui.phase_background")
    else -> phase
}

/** The device's own verdict on its load, or on its processor's (`src/capacity_monitor.rs`). */
@Composable
private fun loadWord(level: String): String = when (level) {
    "normal" -> localizedString("operator_ui.load_normal")
    "warning" -> localizedString("operator_ui.load_high")
    "critical" -> localizedString("operator_ui.load_very_high")
    else -> level
}
