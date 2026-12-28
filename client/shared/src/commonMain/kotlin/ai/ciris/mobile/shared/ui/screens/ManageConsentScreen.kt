package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ui.primitives.fromTo
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.brokeBecause
import ai.ciris.mobile.shared.api.bundleHas
import ai.ciris.mobile.shared.api.refusedBecause
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.viewmodels.ConsentObjectsState
import ai.ciris.mobile.shared.viewmodels.ConsentObjectsViewModel
import ai.ciris.mobile.shared.viewmodels.GrantDirectionState
import ai.ciris.mobile.shared.viewmodels.NodesRead
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.OffReason
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * Manage Consent — replication between the owner's own nodes (CSD-053).
 *
 * The fabric exposes one consent object through a node-driven API: the
 * **bilateral `consent:replication`** peering between two nodes A↔B, driven by
 * [ConsentObjectsViewModel] (`POST /v1/federation/peering` in each direction —
 * ratified iff both grants present). This screen renders the current grant
 * state for the two selected nodes and lets the user (re)run the set-up.
 *
 * **Set up** puts a grant at the federation, so it is asked first
 * (`sheet_manage_consent_setup_sheet`), and it is offered only by a device that
 * does it: from edition 2 on the peering POST is always refused, and the page
 * says so in the button's place.
 *
 * **Revoke** drives `POST /v1/federation/peering/revoke` on node A
 * (CIRISServer#657, ciris-server 0.5.218). It is a way out: one press, nothing
 * asked in between. The node signs the `withdraws` with the PERSON's key; the app
 * does no crypto. A grant the node wrote before the person re-signed it cannot be
 * withdrawn and renders as still active (`consent_remaining_grants`) — never as done.
 *
 * **Two consents this screen does NOT own, and points at instead.** The
 * user-data consent stream (`consent:state` — TEMPORARY / PARTNERED /
 * ANONYMOUS) lives on the Consent surface ([onOpenUserConsent], CSD-054). The
 * reasoning-traces opt-in (`PUT /v1/my-data/accord-settings`) lives on the Data
 * card ([onOpenDataSharing], CSD-039): it used to be written from here as well,
 * one act with three doors, and this one closed — the switch here documented
 * a `consent:community_trust:v1` leaf that does not exist (CC 3.3.1).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageConsentScreen(
    viewModel: ConsentObjectsViewModel,
    onBack: () -> Unit,
    onOpenUserConsent: () -> Unit = {},
    /** Navigate to the Data card (CSD-039), which owns the reasoning-traces opt-in. */
    onOpenDataSharing: () -> Unit = {},
    /** The door to what the AI assistant may do (CSD-054) is drawn only where one is attached. */
    hasAgent: Boolean = true,
) {
    val state by viewModel.state.collectAsState()
    // The question before a set-up is open. It goes when the page no longer offers the set-up.
    var confirmSetup by remember { mutableStateOf(false) }
    LaunchedEffect(viewModel) { viewModel.enter() }
    LaunchedEffect(state.offersSetup) { if (!state.offersSetup) confirmSetup = false }
    val setupLabel = localizedString(if (state.isRatified) "mobile.manage_consent_resetup" else "mobile.manage_consent_setup")

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.manage_consent_title")) },
                navigationIcon = {
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testableClickable("btn_manage_consent_back") { onBack() },
                        ) {
                            Icon(
                                imageVector = CIRISIcons.arrowBack,
                                contentDescription = localizedString("mobile.common_back"),
                            )
                        }
                    }
                },
                actions = {
                    RefreshAction("btn_manage_consent_refresh", reading = state.nodes == NodesRead.Pending, onRefresh = { viewModel.refresh() })
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .testableVerticalScroll(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = localizedString("mobile.manage_consent_subtitle"),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            state.error?.let { key ->
                MessageBar(localizedString(key), isError = true, tag = "bar_consent_error") { viewModel.clearMessages() }
            }
            state.message?.let { key ->
                val said = localizedString(key, state.messageParams.mapValues { localizedString(it.value) })
                MessageBar(said, isError = false, tag = "bar_consent_message") { viewModel.clearMessages() }
            }

            // ── consent:replication peering ──────────────────────────────────
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                // The read of the person's devices (CSD-053 `nodes`). "Add two devices" is for an answer that named one.
                val read = state.nodes
                val a = state.nodeA
                val b = state.nodeB
                val nodesState = when {
                    read == NodesRead.Idle -> "idle"
                    read == NodesRead.Pending -> "loading"
                    read is NodesRead.Failed -> "error"
                    b == null -> "empty"
                    else -> "populated"
                }
                Column(
                    Modifier.testable("state_manage_consent_nodes", nodesState).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        localizedString("mobile.manage_consent_replication_title"),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                    )
                    Text(
                        localizedString("mobile.manage_consent_replication_desc"),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (read == NodesRead.Pending) {
                        StateBlock(ListState.Loading, tag = "state_manage_consent_nodes__loading", inline = true)
                    } else if (read is NodesRead.Failed) {
                        NodesNotRead(read.failure)
                    } else if (read == NodesRead.Answered && b == null) {
                        // The EMPTY state: fewer than two owned nodes, so there is
                        // no pair to peer. An ordinary fact, in the ordinary tone —
                        // it was drawn in the danger colour (CSD-053 §2).
                        Text(
                            localizedString("mobile.manage_consent_need_two_nodes"),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable("text_consent_need_two_nodes"),
                        )
                    } else if (a != null && b != null) {
                        // Node pair + direction states.
                        DirectionRow(fromTo(a.shownName(), b.shownName()), state.aToB, state.aToBOnly, tag = "row_consent_a_to_b")
                        DirectionRow(fromTo(b.shownName(), a.shownName()), state.bToA, state.bToAOnly, tag = "row_consent_b_to_a")

                        val ratifiedText = if (state.isRatified) {
                            localizedString("mobile.manage_consent_ratified")
                        } else {
                            localizedString("mobile.manage_consent_not_ratified")
                        }
                        Surface(
                            color = if (state.isRatified) MaterialTheme.colorScheme.tertiaryContainer
                            else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(4.dp),
                            // `txt_`, not `chip_`: it is a label, not a control (check_ui_drivable).
                            modifier = Modifier.testable("txt_consent_ratified", ratifiedText),
                        ) {
                            Text(
                                text = ratifiedText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }

                        val busy = localizedString("mobile.manage_consent_busy")
                        if (state.offersSetup) {
                            val canRun = state.canRun
                            val onSetup = { confirmSetup = true }
                            Button(
                                onClick = onSetup,
                                enabled = canRun,
                                modifier = Modifier.testableWithHandler("btn_consent_setup_peering", enabled = canRun) { onSetup() },
                            ) {
                                if (state.isRunning) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp).testable("consent_peering_running"),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Text(setupLabel)
                                }
                            }
                            OffReason("btn_manage_consent_setup", off = !canRun, reason = busy, maxLines = 3)
                        } else {
                            SetupDoor(state.edition)
                        }

                        // Revoke — withdraws node A's grant to B (CIRISServer#657). One press sends it: the way back is Set up.
                        val canRevoke = state.canRevoke
                        OutlinedButton(
                            onClick = { viewModel.revokeAToB() },
                            enabled = canRevoke,
                            modifier = Modifier.testableWithHandler("btn_consent_revoke_peering", enabled = canRevoke) { viewModel.revokeAToB() },
                        ) {
                            if (state.isRevoking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp).testable("consent_revoking"),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Text(localizedString("mobile.manage_consent_revoke"))
                            }
                        }
                        // Off for one of two causes, each in its own words: no grant is named, or a change is still out.
                        RevokeNeedsGrant(state)
                        OffReason(
                            "btn_manage_consent_revoke",
                            off = !canRevoke && !state.aToBGrantId.isNullOrBlank(),
                            reason = busy,
                            maxLines = 3,
                        )
                    }
                    // What the last revoke came to stands on its own: a read of the pair that fails doesn't take it away.
                    RevokeOutcome(state)
                }
            }

            Spacer(Modifier.height(4.dp))

            // ── user-data consent pointer ────────────────────────────────────
            if (hasAgent) PointerCard(
                title = localizedString("mobile.manage_consent_userdata_title"),
                desc = localizedString("mobile.manage_consent_userdata_desc"),
                button = localizedString("mobile.manage_consent_open_userdata"),
                tag = "btn_open_user_consent",
                onClick = onOpenUserConsent,
            )

            // ── reasoning-traces opt-in pointer (CSD-039 owns the write) ─────
            PointerCard(
                title = localizedString("mobile.announce_decision_trace_title"),
                desc = localizedString("mobile.manage_consent_traces_elsewhere", mapOf("me" to localizedString("nav.destination.me"), "data" to localizedString("nav.surface.data"))),
                button = localizedString("mobile.manage_consent_open_data"),
                tag = "btn_open_data_sharing",
                onClick = onOpenDataSharing,
            )
        }
    }

    if (confirmSetup && state.canRun) {
        val from = state.nodeA?.shownName().orEmpty()
        val to = state.nodeB?.shownName().orEmpty()
        val sent = kindsInWords(ConsentObjectsViewModel.DEFAULT_A_TO_B_PREFIXES)
        val received = kindsInWords(ConsentObjectsViewModel.DEFAULT_B_TO_A_PREFIXES)
        ConfirmSheet(
            title = setupLabel,
            facts = listOf(
                ConfirmFact(localizedString("mobile.consent_withdraw_fact_who"), "$from  ↔  $to"),
                ConfirmFact(localizedString("mobile.manage_consent_setup_fact_shares"), "${fromTo(from, to)}: $sent\n${fromTo(to, from)}: $received"),
                ConfirmFact(localizedString("network.peer_detail.sas_fact_signs"), localizedString("mobile.manage_consent_setup_signs_value")),
            ),
            confirmLabel = setupLabel,
            onConfirm = { confirmSetup = false; viewModel.runBilateralPeering() },
            onDismiss = { confirmSetup = false },
            tagPrefix = "manage_consent_setup_sheet",
            // What can't be shown: a grant this page no longer knows by name can't be withdrawn here.
            note = localizedString("mobile.manage_consent_revoke_needs_grant"),
        )
    }
}

/** The person's devices could not be read. The device's own reason where it gave one; no status and no server text. */
@Composable
private fun NodesNotRead(failure: ReadFailure) {
    StateBlock(failure.inWords(), tag = "state_manage_consent_nodes__error", inline = true)
}

/**
 * In the place of Set up while it is not offered: this device doesn't link two devices this way (every edition from 2
 * on), or it isn't known yet whether it does. Nothing is sent from here.
 */
@Composable
private fun SetupDoor(edition: NodeEdition?) {
    val word = when (edition) {
        null -> "loading"
        NodeEdition.EDITION_2 -> "not_on_this_node"
        else -> "error"
    }
    Column(Modifier.testable("state_manage_consent_door", word)) {
        if (edition == null) {
            StateBlock(ListState.Loading, tag = "state_manage_consent_door__loading", inline = true)
        } else {
            val elsewhere = edition == NodeEdition.EDITION_2
            val line = localizedString(if (elsewhere) "federation.peering_not_in_0_6" else "mobile.delegations_edition_unread")
            Text(
                line,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testable(
                    if (elsewhere) "state_manage_consent_door__not_on_this_node" else "state_manage_consent_door__error",
                    line,
                ),
            )
        }
    }
}

/** The kinds of record a grant allows, in words. One this app has no word for is drawn as the device sent it. */
@Composable
private fun kindsInWords(prefixes: List<String>): String = prefixes.map { prefix ->
    when (prefix) {
        "trace:" -> localizedString("mobile.manage_consent_kind_traces")
        "capacity:" -> localizedString("mobile.manage_consent_kind_capacity")
        "self:delegates_to:" -> localizedString("mobile.manage_consent_kind_ownership")
        "health:" -> localizedString("mobile.manage_consent_kind_health")
        else -> prefix
    }
}.joinToString(", ")

/**
 * Why the revoke control is disabled, as a (bundle key, test tag), or null
 * when it is not. Pure, so it is tested without Compose.
 */
internal fun revokeNote(state: ConsentObjectsState): Pair<String, String>? = when {
    state.aToBGrantId.isNullOrBlank() && state.remainingGrants.isEmpty() && state.withdrawnBy == null ->
        "mobile.manage_consent_revoke_needs_grant" to "text_consent_revoke_needs_grant"
    else -> null
}

/**
 * The sentence for a revoke the node refused: its reason where the bundle has it, else that it refused. Never the
 * node's own words. A 5xx naming a cause nobody has words for says nothing about the grant. Pure, but for [known].
 */
internal fun revokeRefusalKey(refusal: NodeRefusal, known: (String) -> Boolean = ::bundleHas): String =
    refusedBecause(refusal, known = known)
        ?: brokeBecause(refusal, known)
        ?: if (refusal.statusCode >= 500) "mobile.manage_consent_revoke_no_answer" else "mobile.manage_consent_revoke_refused"

/** Why the revoke control is off when no grant is named. */
@Composable
private fun RevokeNeedsGrant(state: ConsentObjectsState) {
    revokeNote(state)?.let { (key, tag) ->
        // The card's tag goes around the line: the line keeps the one it has had, which no `was:` can name.
        Column(Modifier.testable("txt_manage_consent_revoke_needs_grant", localizedString(key))) {
            Text(
                localizedString(key),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testable(tag),
            )
        }
    }
}

/**
 * What the last revoke did. Every line here is something the NODE said, or that it
 * said nothing: the grant is still active (node-authored, so not the person's to
 * withdraw), the node refused, or the node signed the withdrawal.
 */
@Composable
private fun RevokeOutcome(state: ConsentObjectsState) {
    // Still active: in the NORMAL tone, never struck through or greyed as if gone.
    if (state.remainingGrants.isNotEmpty()) {
        Column(
            modifier = Modifier.fillMaxWidth().testable("consent_remaining_grants"),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                localizedString("mobile.consent_remaining_title"),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            state.remainingGrants.forEach { grant ->
                Text(
                    localizedString("mobile.consent_remaining_row"),
                    fontSize = 12.sp,
                )
                Text(grant, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    // No answer is said as that, never as a refusal and never as raw exception text.
    val refused = state.revokeRefused
    val undone = if (state.revokeNotKnown) "mobile.manage_consent_revoke_no_answer" else refused?.let { revokeRefusalKey(it) }
    if (undone != null) {
        Text(
            localizedString(undone),
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testable("consent_revoke_refusal", localizedString(undone)),
        )
    }

    // The success line appears only with the node's `withdraws` id and nothing remaining.
    if (state.withdrawnBy != null && state.remainingGrants.isEmpty()) {
        Text(
            localizedString("mobile.manage_consent_withdrawn", "id", state.withdrawnBy.take(16)),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testable("text_consent_withdrawn"),
        )
    }
}

/** A card that names another card as the owner of a consent and opens it. */
@Composable
private fun PointerCard(title: String, desc: String, button: String, tag: String, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(desc, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(
                onClick = onClick,
                modifier = Modifier.testableClickable(tag) { onClick() },
            ) {
                Icon(CIRISIcons.lock, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(button)
            }
        }
    }
}

@Composable
private fun DirectionRow(label: String, grant: GrantDirectionState, only: List<String>?, tag: String) {
    val (text, color) = when (grant) {
        GrantDirectionState.GRANTED ->
            localizedString("mobile.manage_consent_granted") to MaterialTheme.colorScheme.primary
        GrantDirectionState.IN_PROGRESS ->
            localizedString("mobile.manage_consent_in_progress") to MaterialTheme.colorScheme.onSurfaceVariant
        GrantDirectionState.FAILED ->
            localizedString("mobile.manage_consent_failed") to MaterialTheme.colorScheme.error
        GrantDirectionState.IDLE ->
            localizedString("mobile.manage_consent_idle") to MaterialTheme.colorScheme.onSurfaceVariant
    }
    // A grant that covers less than was asked for is drawn as less: the kinds that landed are the device's answer.
    val narrower = only?.let { localizedString("mobile.manage_consent_narrower", "kinds", kindsInWords(it)) }
    Column(Modifier.fillMaxWidth().testable(tag, listOfNotNull(text, narrower).joinToString("\n"))) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(label, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(text, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = color)
        }
        if (narrower != null) Text(narrower, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MessageBar(msg: String, isError: Boolean, tag: String, onDismiss: () -> Unit) {
    Surface(
        color = if (isError) MaterialTheme.colorScheme.errorContainer
        else MaterialTheme.colorScheme.tertiaryContainer,
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier.fillMaxWidth().testable(tag, msg),
    ) {
        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = msg,
                fontSize = 12.sp,
                color = if (isError) MaterialTheme.colorScheme.onErrorContainer
                else MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testableWithHandler("btn_manage_consent_message_dismiss") { onDismiss() },
            ) { Text(localizedString("mobile.common_close")) }
        }
    }
}
