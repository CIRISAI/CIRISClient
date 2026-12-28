package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.OwnedAgentKind
import ai.ciris.mobile.shared.models.federation.ownedAgents
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.primitives.CirisTextField
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.OffReason
import ai.ciris.mobile.shared.viewmodels.IdentityManagementViewModel
import ai.ciris.mobile.shared.viewmodels.ReleaseState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * **Agents you own** (CSD-132) — Me › My devices, a row on that page (CSD-149 §2.11).
 *
 * The owned nodes that run an agent, each with what can be done to it: rename,
 * announce at `federation`, verify its build, and release it (held for the
 * roster's quorum, after which the device erases itself — CSD-037). Claiming a
 * new one is CSD-085. Stopping or retiring an agent is the agent's own ladder,
 * not a node act, so it is not offered here.
 *
 * What the owner's node does not know is shown as unknown, never as false: a
 * row whose agent pairing is unsigned reads "may run an agent", and nothing is
 * said about version or presence, which no node carries yet.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OwnedAgentsScreen(
    viewModel: IdentityManagementViewModel,
    onClaim: () -> Unit,
    onVerify: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) { viewModel.enter() }
    val nodes by viewModel.ownedNodes.collectAsState()
    val read by viewModel.ownedNodesRead.collectAsState()
    val release by viewModel.release.collectAsState()
    val labelling by viewModel.labelling.collectAsState()
    val labelRefusal by viewModel.labelRefusal.collectAsState()
    val labelNoAnswer by viewModel.labelNoAnswer.collectAsState()
    val announcing by viewModel.announcing.collectAsState()
    val announceRefusal by viewModel.announceRefusal.collectAsState()
    val announceNoAnswer by viewModel.announceNoAnswer.collectAsState()
    val busy by viewModel.busy.collectAsState()
    // The device a person asked to make known, while the confirm in front of it is up.
    var announceAsked by remember { mutableStateOf<String?>(null) }
    val rows = ownedAgents(nodes)
    val body = ai.ciris.mobile.shared.viewmodels.devicesListBody(read, rows.size)

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .testableVerticalScroll()
                .testable("screen_owned_agents"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(36.dp))
            Text(
                localizedString("nav.surface.owned_agents"),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(localizedString("mobile.owned_agents_intro"), fontSize = 13.sp)
            OutlinedButton(
                onClick = onClaim,
                modifier = Modifier.testableClickable("btn_owned_agents_claim") { onClaim() },
            ) { Text(localizedString("mobile.owned_agents_claim")) }

            Column(
                modifier = Modifier.fillMaxWidth().testable("state_owned_agents_list", ownedNodesState(read, body)),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            OwnedNodesReadBlock(
                body = body,
                read = read,
                loadingTag = OwnedAgentsTags.LOADING,
                errorTag = OwnedAgentsTags.ERROR,
                refusedTag = OwnedAgentsTags.REFUSED,
            )
            if (body == ai.ciris.mobile.shared.viewmodels.DevicesListBody.EMPTY) {
                Text(
                    localizedString("mobile.owned_agents_empty"),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable("owned_agents_empty"),
                )
            }

            rows.forEach { (node, kind) ->
                Card(modifier = Modifier.fillMaxWidth().testable("row_owned_agent_${node.keyId}")) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val name = node.label ?: localizedString("mobile.owned_agents_unnamed")
                        Text(
                            name,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testable("txt_owned_agents_name.${node.keyId}", name),
                        )
                        Box(Modifier.testable("txt_owned_agents_key.${node.keyId}", node.keyId)) {
                            Text(node.keyId, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        }
                        val runs = localizedString(
                            if (kind == OwnedAgentKind.AGENT) "mobile.owned_agents_kind_agent"
                            else "mobile.owned_agents_kind_maybe",
                        )
                        Text(
                            runs,
                            fontSize = 12.sp,
                            modifier = Modifier.testable("txt_owned_agents_kind.${node.keyId}", runs),
                        )
                        val announced = localizedString(
                            when (node.announced) {
                                true -> "mobile.owned_agents_announced"
                                false -> "mobile.owned_agents_not_announced"
                                null -> "mobile.owned_agents_announced_unknown"
                            },
                        )
                        Text(
                            announced,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable("txt_owned_agents_announced_state.${node.keyId}", announced),
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                onClick = { viewModel.startLabel(node.keyId) },
                                modifier = Modifier.testableClickable("btn_owned_agent_rename_${node.keyId}") {
                                    viewModel.startLabel(node.keyId)
                                },
                            ) { Text(localizedString("mobile.owned_agents_rename")) }
                            if (node.announced != true) {
                                val canAnnounce = announcing == null
                                TextButton(
                                    onClick = { announceAsked = node.keyId },
                                    enabled = canAnnounce,
                                    modifier = Modifier.testableClickable("btn_owned_agent_announce_${node.keyId}", enabled = canAnnounce) {
                                        announceAsked = node.keyId
                                    },
                                ) { Text(localizedString("mobile.owned_agents_announce")) }
                                OffReason("btn_owned_agent_announce_${node.keyId}", off = !canAnnounce, reason = localizedString("mobile.common_loading"))
                            }
                            TextButton(
                                onClick = onVerify,
                                modifier = Modifier.testableClickable("btn_owned_agent_verify_${node.keyId}") { onVerify() },
                            ) { Text(localizedString("mobile.owned_agents_verify")) }
                            TextButton(
                                onClick = { viewModel.askRelease(node.keyId) },
                                enabled = release !is ReleaseState.Working,
                                modifier = Modifier.testableClickable(
                                    "btn_owned_agent_release_${node.keyId}", enabled = release !is ReleaseState.Working,
                                ) {
                                    viewModel.askRelease(node.keyId)
                                },
                            ) {
                                Text(
                                    localizedString("mobile.identity_release_button"),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
            }

            announceRefusal?.let {
                val refused = localizedString("mobile.owned_agents_announce_refused", mapOf("why" to refusalText(it)))
                Text(
                    refused,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 12.sp,
                    modifier = Modifier.testable("owned_agents_announce_error", refused),
                )
            }
            // No answer is not a refusal: it may have been signed, and the list above is read again.
            if (announceNoAnswer) {
                val unknown = localizedString("network.peer_detail.write_no_answer")
                Text(
                    unknown,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable("txt_owned_agents_announce_unknown", unknown),
                )
            }
            ReleaseOutcome(
                state = release,
                onForce = { viewModel.askForceRelease() },
                onRetry = { viewModel.retryRelease() },
                onDismiss = { viewModel.cancelRelease() },
            )
            Text(
                localizedString("mobile.owned_agents_retire_note"),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    NodeReleaseSheets(viewModel, release)

    // Everyone in the federation can then read whose device this is, so nothing is sent before a yes to this (CC
    // `widening_is_confirmed`): which device, who sees it, who signs, and that it cannot be taken back by itself.
    announceAsked?.let { key ->
        val name = nodes.firstOrNull { it.keyId == key }?.label
        ConfirmSheet(
            title = localizedString("mobile.owned_agents_announce_title"),
            facts = listOf(
                ConfirmFact(localizedString("mobile.identity_release_fact_node"), name ?: truncMid(key), mono = name == null),
                ConfirmFact(localizedString("mobile.own_id_rename_fact_who"), localizedString("mobile.announce_who_sees")),
                ConfirmFact(localizedString("mobile.identity_release_fact_signer"), localizedString("mobile.moderation_appeal_signer")),
            ),
            confirmLabel = localizedString("mobile.owned_agents_announce"),
            onConfirm = {
                announceAsked = null
                viewModel.announceNode(key)
            },
            onDismiss = { announceAsked = null },
            tagPrefix = "owned_agents_announce_sheet",
            note = localizedString("mobile.announce_take_back"),
        )
    }

    labelling?.let { key ->
        // The name is kept above the condition, and the dialog survives a re-read in flight or failed;
        // it closes only when an ANSWERED read no longer has the node.
        var name by remember(key) { mutableStateOf(nodes.firstOrNull { it.keyId == key }?.label ?: "") }
        if (read !is ai.ciris.mobile.shared.viewmodels.OwnedNodesRead.Read || nodes.any { it.keyId == key }) {
            AlertDialog(
                onDismissRequest = { viewModel.cancelLabel() },
                modifier = Modifier.testable("dialog_owned_agent_rename"),
                title = { Text(localizedString("mobile.owned_agents_rename")) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        CirisTextField(
                            tag = "input_owned_agent_name",
                            value = name,
                            onValueChange = { name = it },
                            placeholder = localizedString("mobile.owned_agents_name_label"),
                        )
                        if (name.isBlank()) {
                            val needs = localizedString("self.label_empty")
                            Text(needs, fontSize = 12.sp, modifier = Modifier.testable("btn_owned_agent_rename_save__reason", needs))
                        }
                        labelRefusal?.let {
                            val why = refusalText(it)
                            Text(
                                why,
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 12.sp,
                                modifier = Modifier.testable("txt_owned_agents_label_refusal", why),
                            )
                        }
                        if (labelNoAnswer) {
                            val unknown = localizedString("mobile.identity_label_not_known")
                            Text(unknown, fontSize = 12.sp, modifier = Modifier.testable("txt_owned_agents_label_unknown", unknown))
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = { viewModel.saveLabel(name.trim()) },
                        enabled = name.isNotBlank() && !busy,
                        modifier = Modifier.testableClickable("btn_owned_agent_rename_save", enabled = name.isNotBlank() && !busy) {
                            viewModel.saveLabel(name.trim())
                        },
                    ) { Text(localizedString("mobile.owned_agents_save")) }
                },
                dismissButton = {
                    TextButton(
                        onClick = { viewModel.cancelLabel() },
                        modifier = Modifier.testableClickable("btn_owned_agent_rename_cancel") { viewModel.cancelLabel() },
                    ) { Text(localizedString("mobile.confirm_cancel")) }
                },
            )
        }
    }
}
