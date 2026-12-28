package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ui.primitives.arrowOn
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.components.FederationIdBlock
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.viewmodels.NetworkViewModel
import ai.ciris.mobile.shared.viewmodels.PageRead
import ai.ciris.mobile.shared.viewmodels.answer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ai.ciris.mobile.shared.platform.testableVerticalScroll

/**
 * Network — CIRISEdge operator view (Manage group, 2.9.6).
 *
 * THIS node's local edge facts: the federation signer_key_id, the current agent
 * mode, and the disk budget that gates SERVER mode. Read-only here — the full
 * federation experience (mode switching, peers, trust graph, transport tiles)
 * lives in the Commons → Global Commons hub, reached via the button below. This
 * is the operator-infra slice; the Commons hub is the social/federation view.
 *
 * It also hosts **tier R** ([ReaderPolicySection], `CIRISServer/src/admin_ops.rs`):
 * this node's own reader policy over other parties' judgements. It lives here
 * rather than on the runtime screen because it is a fact about THIS node's
 * local ledger — the same subject as the signer key and the agent mode above —
 * while `RuntimeScreen` is the agent's H3ERE pipeline debugger (pause /
 * single-step / queue depth), a different object entirely. **Tier S**, this
 * node's own three standings, has its own surface (This node › Own standing,
 * [NodeSelfStandingScreen], CSD-045). The enforcement ladder that acts on
 * OTHERS lives on the moderation surface, deliberately not here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkOpsScreen(
    viewModel: NetworkViewModel,
    onOpenFederationHub: () -> Unit,
    apiClient: ai.ciris.mobile.shared.api.CIRISApiClient,
    modifier: Modifier = Modifier,
) {
    val status by viewModel.status.collectAsState()
    // The mode as READ, never the selector's PROXY default (CSD-036 §6).
    val modeRead by viewModel.modeRead.collectAsState()
    val modeFailure by viewModel.modeFailure.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val identity by viewModel.identityRead.collectAsState()
    val aggregate by viewModel.aggregateRead.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.loadAgentMode()
        viewModel.loadFederationIdentity()
    }

    // In-content title (hub pattern): the app shell draws a floating logo at
    // the top-left, which clips a Scaffold TopAppBar title ("Network" → "ork").
    // Surface paints the theme background the removed Scaffold used to supply.
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .testableVerticalScroll()
            .testable("screen_network_ops"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(36.dp))
        Text(
            text = localizedString("nav.surface.network_ops").ifEmpty { "Network" },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = localizedString("network_ops.subtitle"),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OpsCard(
            title = localizedString("network.identity_card.title"),
            testTag = "card_netops_identity",
            inner = Modifier.testable("state_network_ops_identity", netopsIdentityState(identity)),
        ) {
            OpsRow(
                localizedString("network.identity_card.signer_key_label"),
                identity.answer ?: NOT_READ,
                "row_netops_signer_key",
                mono = true,
            )
            when (val read = identity) {
                PageRead.Idle -> Unit
                PageRead.Loading -> LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().testable("state_network_ops_identity__loading"),
                )
                // The device answered, and the answer is that it can't name its own key: not a read that failed.
                is PageRead.Ok -> if (read.answer == null) {
                    StateBlock(
                        ListState.Empty(localizedString("network.identity_card.key_unread"), glyph = GlyphName.INFO),
                        tag = "state_network_ops_identity__unknown",
                        inline = true,
                    )
                }
                is PageRead.Failed -> ReadFailureBlock(read.failure.openAgain(), tagPrefix = "netops_identity", refusedTag = null, inline = true)
            }
        }

        FederationIdBlock(
            aggregate.openAgain(),
            tag = "state_network_ops_federation_id",
            refusedTag = "state_network_ops_federation_id__refused",
        )

        OpsCard(
            title = localizedString("network.mode_card.title"),
            testTag = "card_netops_mode",
            inner = Modifier.testable("state_network_ops_mode", modeState(loading, modeRead, modeFailure)),
        ) {
            val failure = modeFailure
            when {
                modeRead != null -> {
                    OpsRow(localizedString("mobile.server_current"), netopsModeValue(modeRead), "row_netops_mode")
                    status?.let {
                        val eligible = when (it.serverEligible) {
                            true -> localizedString("mobile.common_yes")
                            false -> localizedString("mobile.common_no")
                            null -> NOT_READ
                        }
                        OpsRow(localizedString("network_ops.server_eligible"), eligible, "row_netops_server_eligible")
                    }
                }
                // Not read is not a reading: no row, and the reason instead.
                failure != null -> ReadFailureBlock(
                    failure.openAgain(),
                    tagPrefix = "netops",
                    refusedTag = null,
                    inline = true,
                    notOnThisNode = localizedString("network_ops.mode_not_on_this_node"),
                )
                // Out, and not answered yet. Before the ask there is nothing to wait for, so nothing is drawn.
                loading -> LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().testable("progress_netops_mode", "loading"),
                )
            }
        }

        status?.let { s ->
            OpsCard(title = localizedString("network_ops.disk_title"), testTag = "card_netops_disk") {
                OpsRow(localizedString("network_ops.disk_available"), netopsBytes(s.availableDiskBytes), "row_netops_disk_available")
                OpsRow(localizedString("network_ops.disk_minimum"), netopsBytes(s.serverMinimumDiskBytes), "row_netops_disk_minimum")
                OpsPathRow(localizedString("network_ops.data_dir"), s.dataDir.ifBlank { NOT_READ }, "row_netops_data_dir")
            }
        }

        Button(
            onClick = onOpenFederationHub,
            modifier = Modifier.fillMaxWidth().testableClickable("btn_netops_open_hub") { onOpenFederationHub() },
        ) {
            Text(localizedString("network_ops.open_federation_hub").ifEmpty { "Open federation hub ${arrowOn()}" })
        }

        // Tier R, this node's own reader policy. Tier S (this node's own
        // standings) has its own surface, This node › Own standing (CSD-045).
        ReaderPolicySection(apiClient = apiClient)
    }
    }
}

/** This page has no Refresh, it asks when it opens: what a person can do about a read that failed is to open it again. */
private fun ReadFailure.openAgain(): ReadFailure =
    if (this is ReadFailure.Failed && because == null) copy(because = "network_ops.read_failed") else this

private fun <T> PageRead<T>.openAgain(): PageRead<T> =
    if (this is PageRead.Failed) PageRead.Failed(failure.openAgain()) else this

/** The mode row's value: the mode as read, or [NOT_READ], never a default. Pure. */
internal fun netopsModeValue(modeRead: ai.ciris.mobile.shared.models.AgentMode?): String =
    modeRead?.wire?.uppercase() ?: NOT_READ

/** A disk number as the answer carried it, or [NOT_READ] when it carried none: never a "0 B" nobody measured. Pure. */
internal fun netopsBytes(bytes: Long?): String = bytes?.let { formatBytes(it) } ?: NOT_READ

/** The identity read's state, as CSD-036 names it. A null key is the device's own answer, `unknown`. Pure. */
internal fun netopsIdentityState(read: PageRead<String?>): String = when (read) {
    PageRead.Idle -> "idle"
    PageRead.Loading -> "loading"
    is PageRead.Failed -> if (read.failure is ReadFailure.NotOnThisNode) "not_on_this_node" else "error"
    is PageRead.Ok -> if (read.answer == null) "unknown" else "populated"
}

/** The agent-mode read's state, as CSD-036 names it. A re-read is `loading`, and nothing of the last answer is drawn under it. */
private fun modeState(loading: Boolean, modeRead: ai.ciris.mobile.shared.models.AgentMode?, failure: ReadFailure?): String = when {
    loading -> "loading"
    modeRead != null -> "populated"
    failure is ReadFailure.NotOnThisNode -> "not_on_this_node"
    failure != null -> "error"
    else -> "idle"
}

/** [inner] is the column's: a card that draws a read carries the read's state block there. */
@Composable
private fun OpsCard(
    title: String,
    testTag: String,
    inner: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().testable(testTag),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = inner.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

/** Long mono values (paths) — label on its own line, value wrapping below.
 *  A SpaceBetween row collides label and value when the value is wider than
 *  the remaining space (seen with the Android data dir path). */
@Composable
private fun OpsPathRow(label: String, value: String, testTag: String) {
    Column(modifier = Modifier.fillMaxWidth().testable(testTag)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
        )
    }
}

/** On one line where both fit, else the value under its label: squeezed in beside a long one it broke into single letters. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OpsRow(label: String, value: String, testTag: String, mono: Boolean = false) {
    FlowRow(
        // The VALUE is published to the automation tree, not just the row's
        // existence: "a mode row rendered" is true whether it shows a real
        // reading or a ViewModel default, and telling those apart is the whole
        // point of walking this surface.
        modifier = Modifier.fillMaxWidth().testable(testTag, value),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            modifier = Modifier.padding(end = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
        )
    }
}
