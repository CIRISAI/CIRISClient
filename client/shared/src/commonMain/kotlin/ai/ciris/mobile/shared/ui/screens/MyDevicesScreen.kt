package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.ownedDevices
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.viewmodels.ApproveDeviceUiState
import ai.ciris.mobile.shared.viewmodels.ApproveDeviceViewModel
import ai.ciris.mobile.shared.viewmodels.DevicesListBody
import ai.ciris.mobile.shared.viewmodels.IdentityManagementViewModel
import ai.ciris.mobile.shared.viewmodels.OwnedNodesRead
import ai.ciris.mobile.shared.viewmodels.devicesListBody
import ai.ciris.mobile.shared.viewmodels.ReleaseState
import ai.ciris.mobile.shared.viewmodels.SelfRosterViewModel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** A part of the devices page, in the order it is drawn ([devicesPageParts]). */
internal enum class DevicesPagePart {
    /** The page's own title: today's grid. Under the destinations shell the top bar names the page, once. */
    TITLE,
    /** "Add a device" as a link that leaves for My keys: today's grid. */
    ADD_LINK,
    /** CSD-094's card, drawn here: the window, its code, and each request with its Approve. */
    APPROVE_CARD,
    /** CSD-095's held changes to the person's devices. */
    ROSTER_CHANGES,
    CLAIM,
    /** The devices: the read's state, the empty sentence or the rows. */
    LIST,
}

/**
 * What the devices page draws, top to bottom (CSD-133 §2). [addingHere] is the destinations shell, where My devices
 * opens on this page (CSD-149 §2.11): CSD-094's card is drawn above the list with CSD-095's held changes under it, and
 * its "Add a device" is the only one, so the link to My keys is not drawn; the page draws no title of its own, because
 * the shell's top bar names it. On today's grid the page is its title, the link, Claim and the list, as it was.
 */
internal fun devicesPageParts(addingHere: Boolean): List<DevicesPagePart> =
    if (addingHere) {
        listOf(DevicesPagePart.APPROVE_CARD, DevicesPagePart.ROSTER_CHANGES, DevicesPagePart.CLAIM, DevicesPagePart.LIST)
    } else {
        listOf(DevicesPagePart.TITLE, DevicesPagePart.ADD_LINK, DevicesPagePart.CLAIM, DevicesPagePart.LIST)
    }

/**
 * The requests the owner's node has added a device for, by link (CSD-094: a row ends `seated`).
 */
internal fun seatedRequests(state: ApproveDeviceUiState): Set<Long> =
    state.requests.filter { it.state == "seated" }.map { it.link }.toSet()

/**
 * Says when a device was added while the page is open: a request that reads `seated` and did not when the list was
 * first answered. The page then reads the devices again ([SEAT_READ_AFTER_MS]), so the device a person just approved
 * is listed under the request that added it. A request already seated when the page opens asks for nothing: the page's own read has it.
 */
internal class SeatedWatch {
    private var seen: Set<Long>? = null

    fun added(state: ApproveDeviceUiState): Boolean {
        if (!state.loaded) return false
        val now = seatedRequests(state)
        val before = seen
        seen = (before ?: emptySet()) + now
        return before != null && (now - before).isNotEmpty()
    }
}

/**
 * When the devices are read again after a device was added, in milliseconds after the read before: at once, then
 * twice more. The owner's node lists the new device a few seconds after its request reads `seated` (observed on
 * ciris-server 0.7.2, 2026-12-19), so one read at once can come back without it.
 */
internal val SEAT_READ_AFTER_MS = listOf(0L, 3_000L, 8_000L)

/** Read the devices again until one more is listed than before, once per entry of [afterMs]. */
private suspend fun readUntilListed(viewModel: IdentityManagementViewModel, afterMs: List<Long>) {
    val before = viewModel.ownedNodes.value.size
    for (after in afterMs) {
        delay(after)
        viewModel.load()
        // `loading` is raised inside load() and lowered when its reads are done, so this waits for the answer.
        viewModel.loading.first { !it }
        if (viewModel.ownedNodes.value.size > before) return
    }
}

/**
 * **My devices** (CSD-133) — Me › My devices: the page that entry opens on (CSD-149 §2.11).
 *
 * The owned nodes that run no agent, each with its release (held for the
 * roster's quorum, after which the device erases itself — CSD-037). Your keys
 * and what revokes them are My keys; a node that runs an agent is on Agents
 * you own. One roster, one kind of remove, per card.
 *
 * With [approveDevice] and [selfRoster] (the destinations shell only, CSD-149 §2.11) adding a device happens here:
 * CSD-094's card and CSD-095's held changes are drawn above the list. Without them the page is today's grid's.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MyDevicesScreen(
    viewModel: IdentityManagementViewModel,
    /** Today's grid: approving a new device lives on My keys, because it adds a key to that roster. */
    onAddDevice: () -> Unit,
    onClaim: () -> Unit,
    modifier: Modifier = Modifier,
    /** The destinations shell: CSD-094's card is drawn on this page. Null on today's grid. */
    approveDevice: ApproveDeviceViewModel? = null,
    /** The destinations shell: CSD-095's held changes are drawn under it. Null on today's grid. */
    selfRoster: SelfRosterViewModel? = null,
    /** When the devices are read again after a device was added. A test shortens it. */
    seatReadAfterMs: List<Long> = SEAT_READ_AFTER_MS,
    /** The destinations shell: this device's row opens its page, the one More's "This device" opens (CSD-149 §2.2). */
    onOpenThisDevice: (() -> Unit)? = null,
) {
    LaunchedEffect(Unit) { viewModel.load() }
    val nodes by viewModel.ownedNodes.collectAsState()
    val read by viewModel.ownedNodesRead.collectAsState()
    val release by viewModel.release.collectAsState()
    val rows = ownedDevices(nodes)
    val body = devicesListBody(read, rows.size)
    val parts = devicesPageParts(addingHere = approveDevice != null && selfRoster != null)
    if (approveDevice != null) {
        val approving by approveDevice.state.collectAsState()
        val watch = remember { SeatedWatch() }
        // Counted, so the reads below are not cut short by the card's next 3 s poll (which changes `approving`).
        var added by remember { mutableIntStateOf(0) }
        LaunchedEffect(approving) { if (watch.added(approving)) added += 1 }
        LaunchedEffect(added) { if (added > 0) readUntilListed(viewModel, seatReadAfterMs) }
    }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .testableVerticalScroll()
                .testable("screen_my_devices"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (DevicesPagePart.TITLE in parts) {
                Spacer(Modifier.height(36.dp))
                Text(
                    localizedString("nav.surface.my_devices"),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(localizedString("mobile.identity_nodes_desc"), fontSize = 13.sp)
            if (DevicesPagePart.APPROVE_CARD in parts && approveDevice != null) {
                ApproveDeviceCard(
                    viewModel = approveDevice,
                    openLabelKey = "mobile.identity_add_title",
                    requestsFirst = true,
                )
            }
            if (DevicesPagePart.ROSTER_CHANGES in parts && selfRoster != null) {
                val occurrences by viewModel.occurrences.collectAsState()
                SelfRosterCard(
                    viewModel = selfRoster,
                    labels = occurrences.mapNotNull { o -> o.label?.takeIf { it.isNotBlank() }?.let { o.occurrenceKeyId to it } }.toMap(),
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (DevicesPagePart.ADD_LINK in parts) {
                    OutlinedButton(
                        onClick = onAddDevice,
                        modifier = Modifier.testableClickable("btn_my_devices_add") { onAddDevice() },
                    ) { Text(localizedString("mobile.identity_add_title")) }
                }
                OutlinedButton(
                    onClick = onClaim,
                    modifier = Modifier.testableClickable("btn_my_devices_claim") { onClaim() },
                ) { Text(localizedString("mobile.my_devices_claim")) }
            }

            Column(Modifier.fillMaxWidth().testable("state_my_devices_list", ownedNodesState(read, body))) {
            OwnedNodesReadBlock(
                body = body,
                read = read,
                loadingTag = MyDevicesTags.LOADING,
                errorTag = MyDevicesTags.ERROR,
                refusedTag = MyDevicesTags.REFUSED,
                retryTag = MyDevicesTags.RETRY,
                onRetry = { viewModel.load() },
            )
            if (body == DevicesListBody.EMPTY) {
                Text(
                    localizedString("mobile.identity_nodes_empty"),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable("identity_nodes_empty"),
                )
            } else if (body == DevicesListBody.LIST) {
                Column(
                    modifier = Modifier.fillMaxWidth().testable("identity_node_list"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rows.forEach { node ->
                        Card(modifier = Modifier.fillMaxWidth().testable("identity_node_row_${node.keyId}")) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    node.label ?: localizedString("mobile.device_unnamed_title"), fontWeight = FontWeight.SemiBold, // a name, never the key (#406)
                                    modifier = node.label?.let { Modifier.testable("txt_my_devices_label.${node.keyId}", it) } ?: Modifier,
                                )
                                Text(truncMid(node.keyId), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                                if (node.isSelf) {
                                    val here = localizedString("mobile.identity_node_this")
                                    Text(
                                        here,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testable("txt_my_devices_this_device.${node.keyId}", here),
                                    )
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (node.isSelf && onOpenThisDevice != null) {
                                        OutlinedButton(
                                            onClick = onOpenThisDevice,
                                            modifier = Modifier.testableClickable("btn_my_devices_open_this_device.${node.keyId}") { onOpenThisDevice() },
                                        ) { Text(localizedString("mobile.files_open")) }
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.askRelease(node.keyId) },
                                        enabled = release !is ReleaseState.Working,
                                        modifier = Modifier.testableClickable(
                                            "btn_identity_release_${node.keyId}", enabled = release !is ReleaseState.Working,
                                        ) {
                                            viewModel.askRelease(node.keyId)
                                        },
                                    ) { Text(localizedString("mobile.identity_release_button")) }
                                }
                            }
                        }
                    }
                }
            }
            }
            ReleaseOutcome(
                state = release,
                onForce = { viewModel.askForceRelease() },
                onRetry = { viewModel.retryRelease() },
                onDismiss = { viewModel.cancelRelease() },
            )
            // The destinations shell: the entry's other cards (the AI assistants you own) are this page's last row
            // (CSD-149 §2.11). Null on today's grid, where nothing is drawn here.
            ai.ciris.mobile.shared.ui.shell.LocalShellPageRows.current?.invoke()
        }
    }

    NodeReleaseSheets(viewModel, release)
}

/**
 * The owned-nodes read when it is not a list (CSD-133 / CSD-132). Each state is its own block with its own
 * literal tag, so a flow can tell them apart without reading copy. Draws nothing for EMPTY and LIST: those
 * are the screen's own.
 */
@Composable
internal fun OwnedNodesReadBlock(
    body: DevicesListBody,
    read: OwnedNodesRead?,
    loadingTag: String,
    errorTag: String,
    refusedTag: String,
    /** Ask the read again, offered under a read that failed. Null draws no retry. */
    retryTag: String? = null,
    onRetry: (() -> Unit)? = null,
) {
    when (body) {
        DevicesListBody.LOADING -> StateBlock(state = ListState.Loading, tag = loadingTag)
        DevicesListBody.FAILED -> StateBlock(
            state = ListState.Error(
                title = localizedString("mobile.owned_nodes_read_failed"),
                body = localizedString("mobile.owned_nodes_read_failed_body"),
                detail = (read as? OwnedNodesRead.Failed)?.failure?.detail,
            ),
            tag = errorTag,
            action = if (retryTag != null && onRetry != null) {
                { CirisTextButton(localizedString("mobile.common_retry"), tag = retryTag, onClick = onRetry) }
            } else null,
        )
        DevicesListBody.REFUSED -> StateBlock(
            state = ListState.Error(
                title = localizedString("mobile.owned_nodes_read_refused"),
                body = (read as? OwnedNodesRead.Refused)?.refusal?.let { refusalText(it) },
            ),
            tag = refusedTag,
        )
        DevicesListBody.EMPTY, DevicesListBody.LIST -> Unit
    }
}

/** What the owned-nodes read came to, in one word: the text of the list's root (CSD-133 / CSD-132). */
internal fun ownedNodesState(read: OwnedNodesRead?, body: DevicesListBody): String = when (body) {
    DevicesListBody.LOADING -> if (read == null) "idle" else "loading"
    DevicesListBody.FAILED -> "error"
    DevicesListBody.REFUSED -> "refused"
    DevicesListBody.EMPTY -> "empty"
    DevicesListBody.LIST -> "populated"
}

/** The owned-nodes read's state tags, as constants so the card gate reads them (CSD-133). */
internal object MyDevicesTags {
    const val LOADING = "state_my_devices_list__loading"
    const val ERROR = "state_my_devices_list__error"
    const val REFUSED = "state_my_devices_list__refused"
    /** Ask the owned devices again, under a read that failed. */
    const val RETRY = "btn_my_devices_list_retry"
}

/** The same three for Agents you own (CSD-132). */
internal object OwnedAgentsTags {
    const val LOADING = "state_owned_agents_list__loading"
    const val ERROR = "state_owned_agents_list__error"
    const val REFUSED = "state_owned_agents_list__refused"
}
