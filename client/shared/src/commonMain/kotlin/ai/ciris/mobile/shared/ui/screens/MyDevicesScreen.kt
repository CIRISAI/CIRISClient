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
import ai.ciris.mobile.shared.viewmodels.DevicesListBody
import ai.ciris.mobile.shared.viewmodels.IdentityManagementViewModel
import ai.ciris.mobile.shared.viewmodels.OwnedNodesRead
import ai.ciris.mobile.shared.viewmodels.devicesListBody
import ai.ciris.mobile.shared.viewmodels.ReleaseState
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * **My devices** (CSD-133) — My things › Devices & keys.
 *
 * The owned nodes that run no agent, each with its release (held for the
 * roster's quorum, after which the device erases itself — CSD-037). Your keys
 * and what revokes them are My keys; a node that runs an agent is on Agents
 * you own. One roster, one kind of remove, per card.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MyDevicesScreen(
    viewModel: IdentityManagementViewModel,
    /** Approving a new device lives on My keys, because it adds a key to that roster. */
    onAddDevice: () -> Unit,
    onClaim: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) { viewModel.load() }
    val nodes by viewModel.ownedNodes.collectAsState()
    val read by viewModel.ownedNodesRead.collectAsState()
    val release by viewModel.release.collectAsState()
    val rows = ownedDevices(nodes)
    val body = devicesListBody(read, rows.size)

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .testableVerticalScroll()
                .testable("screen_my_devices"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(36.dp))
            Text(
                localizedString("nav.surface.my_devices"),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(localizedString("mobile.identity_nodes_desc"), fontSize = 13.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onAddDevice,
                    modifier = Modifier.testableClickable("btn_my_devices_add") { onAddDevice() },
                ) { Text(localizedString("mobile.identity_add_title")) }
                OutlinedButton(
                    onClick = onClaim,
                    modifier = Modifier.testableClickable("btn_my_devices_claim") { onClaim() },
                ) { Text(localizedString("mobile.my_devices_claim")) }
            }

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
                                Text(node.label ?: localizedString("mobile.device_unnamed_title"), fontWeight = FontWeight.SemiBold) // a name, never the key (#406)
                                Text(truncMid(node.keyId), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                                if (node.isSelf) {
                                    Text(
                                        localizedString("mobile.identity_node_this"),
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                OutlinedButton(
                                    onClick = { viewModel.askRelease(node.keyId) },
                                    enabled = release !is ReleaseState.Working,
                                    modifier = Modifier.testableClickable("btn_identity_release_${node.keyId}") {
                                        viewModel.askRelease(node.keyId)
                                    },
                                ) { Text(localizedString("mobile.identity_release_button")) }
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
