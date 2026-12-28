package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.NodeProfile
import ai.ciris.mobile.shared.models.federation.DelegationDto
import ai.ciris.mobile.shared.platform.DirectoryPickerDialog
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.OffReason
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.ui.screens.graph.NodeGraphView
import ai.ciris.mobile.shared.viewmodels.BootstrapPhase
import ai.ciris.mobile.shared.viewmodels.ConsentObjectsState
import ai.ciris.mobile.shared.viewmodels.ConsentObjectsViewModel
import ai.ciris.mobile.shared.viewmodels.DelegationsViewModel
import ai.ciris.mobile.shared.viewmodels.NodeBootstrapState
import ai.ciris.mobile.shared.viewmodels.NodeSwitcherViewModel
import ai.ciris.mobile.shared.viewmodels.NodesListBody
import ai.ciris.mobile.shared.viewmodels.OwnedNodesRead
import ai.ciris.mobile.shared.viewmodels.PinProblem
import ai.ciris.mobile.shared.viewmodels.nodesDrawn
import ai.ciris.mobile.shared.viewmodels.nodesListBody
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.ciris.mobile.shared.platform.rememberTestableScrollState
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * The owned-nodes read's state, as CSD-035 names it, whichever view is open. Null is the read the view model asked
 * when it was made. An answer is `empty` when it lists no node, also where a node added this session is drawn beside it,
 * and when the person took every row away.
 */
private fun ownedState(read: OwnedNodesRead?, listed: Boolean, rows: List<NodeProfile>): String = when (read) {
    null, OwnedNodesRead.Loading -> "loading"
    is OwnedNodesRead.Failed -> "error"
    is OwnedNodesRead.Refused -> "refused"
    OwnedNodesRead.Read -> if (!listed || rows.isEmpty()) "empty" else "populated"
}

/**
 * The pin's state, as CSD-035 names it. `refused` is this device declining to add the node, for a reason it can name: the
 * code can't be read, it says no address, or the device at the address is another one. No answer to go by is `error`.
 */
private fun pinState(pin: NodeBootstrapState): String = when {
    pin.inProgress -> "loading"
    pin.pinProblem == PinProblem.NO_ANSWER -> "error"
    pin.pinProblem != null -> "refused"
    pin.pinnedProfile != null -> "populated"
    else -> "idle"
}

/** The bundle's sentence for the reason the device gave, when it gave one it knows. */
@Composable
private fun ReadFailure.sentence(): String? = when (this) {
    is ReadFailure.Refused -> localizedString(textKey)
    is ReadFailure.Failed -> because?.let { localizedString(it) }
    is ReadFailure.NotOnThisNode -> null
}

/**
 * CSD-035 §2.1: what the owned-nodes read came to, drawn whichever view is open. The screen opens on the graph, and a graph
 * of one vertex after a read that did not answer would be the picture of a list nobody checked. [empty] is the sentence for
 * an answer that lists no node.
 */
@Composable
private fun OwnedNodesBlock(read: OwnedNodesRead?, empty: String?) {
    when (read) {
        null, OwnedNodesRead.Loading -> StateBlock(ListState.Loading, tag = "nodes_loading", inline = true)
        // No detail and no "Try refreshing": the device's English is not this page's, and there is no Refresh here.
        is OwnedNodesRead.Failed -> StateBlock(
            ListState.Error(title = localizedString("mobile.state_read_failed"), body = read.failure.sentence()),
            tag = "nodes_error",
            inline = true,
        )
        is OwnedNodesRead.Refused -> StateBlock(
            ListState.Error(
                title = localizedString("mobile.owned_nodes_read_refused"),
                body = ReadFailure.of(read.refusal).sentence(),
            ),
            tag = "state_nodes_owned__refused",
            inline = true,
        )
        OwnedNodesRead.Read -> if (empty != null) {
            Text(
                text = empty,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testable("nodes_empty", empty),
            )
        }
    }
    if (read is OwnedNodesRead.Failed || read is OwnedNodesRead.Refused) {
        Text(
            text = localizedString("mobile.manage_nodes_unverified"),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testable("text_nodes_unverified"),
        )
    }
}

/**
 * The two lines the view model keeps: what went wrong last, and what went right. In both views: Set active is pressed in
 * the graph too, and its answer belongs beside the press.
 */
@Composable
private fun NodesLines(viewModel: NodeSwitcherViewModel) {
    val notice by viewModel.notice.collectAsState()
    NodesWrongLine(viewModel)
    notice?.let { msg ->
        NodesLine(
            msg,
            tag = "card_nodes_notice",
            closeTag = "btn_nodes_notice_close",
            container = MaterialTheme.colorScheme.tertiaryContainer,
            ink = MaterialTheme.colorScheme.onTertiaryContainer,
            onClose = { viewModel.clearNotice() },
        )
    }
}

/** What went wrong last. The AI assistant's page draws it too, under the pill a switch was pressed on. */
@Composable
internal fun NodesWrongLine(viewModel: NodeSwitcherViewModel) {
    val error by viewModel.error.collectAsState()
    error?.let { msg ->
        NodesLine(
            msg,
            tag = "card_nodes_banner",
            closeTag = "btn_nodes_banner_close",
            container = MaterialTheme.colorScheme.errorContainer,
            ink = MaterialTheme.colorScheme.onErrorContainer,
            onClose = { viewModel.clearError() },
        )
    }
}

@Composable
private fun NodesLine(text: String, tag: String, closeTag: String, container: Color, ink: Color, onClose: () -> Unit) {
    Surface(
        color = container,
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier.fillMaxWidth().testable(tag, text),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = text, fontSize = 12.sp, color = ink, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose, modifier = Modifier.testableWithHandler(closeTag) { onClose() }) {
                Text(localizedString("mobile.common_close"))
            }
        }
    }
}

/**
 * Manage Nodes (CRUD) — the management surface for every saved fabric node.
 *
 * In fabric terms there is no "server list" — the user participates in several
 * **nodes** (their local node, node A, node B, …). This screen is the CRUD over
 * the LIVE [NodeProfile]s held in memory by [NodeSwitcherViewModel] (read from the
 * local node's owned-nodes projection each session; not persisted — CIRISServer#125):
 *
 *  - **list** every node (name, URL, key_id, pinned status, active marker)
 *  - **add** a node by NodeCode (identity-pinned via
 *    [NodeSwitcherViewModel.connectByNodeCode]) or by raw URL
 *    ([NodeSwitcherViewModel.saveProfile])
 *  - **edit** — rename ([NodeSwitcherViewModel.renameProfile]) / retoken
 *    ([NodeSwitcherViewModel.retokenProfile])
 *  - **remove** ([NodeSwitcherViewModel.removeProfile])
 *  - **set-active / switch** ([NodeSwitcherViewModel.switchTo])
 *  - **claim ownership** → routes to [ClaimNodeScreen] via [onClaimNode]
 *
 * The app performs NO crypto here: adding by NodeCode only decodes + identity-pins
 * locally and persists the profile; the actual owner-binding claim is the local
 * node's job, reached through [onClaimNode].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageNodesScreen(
    viewModel: NodeSwitcherViewModel,
    onBack: () -> Unit,
    /** Navigate to the claim-ownership flow (ClaimNodeScreen). */
    onClaimNode: () -> Unit,
    /** Routes to [VerifyAgentScreen] — look a build up in the registry. */
    onVerifyAgent: () -> Unit = {},
    /** Navigate to the guided "Add Federation ID" catch-up flow (AddFederationIdScreen).
     *  Only surfaced when the logged-in owner has NO fed-ID. */
    onAddFederationId: () -> Unit = {},
    /** Delegations (owner → agent edges) — drives the graph's delegation/agent vertices. */
    delegationsViewModel: DelegationsViewModel? = null,
    /** consent:replication peering (node ↔ node) — drives the graph's consent edges. */
    consentObjectsViewModel: ConsentObjectsViewModel? = null,
) {
    // graph ⇄ list toggle — defaults to GRAPH (the headline node-mesh view).
    var view by remember { mutableStateOf("graph") }
    val ownedRead by viewModel.ownedNodesRead.collectAsState()
    val answer by viewModel.ownedAnswer.collectAsState()
    val profiles by viewModel.profiles.collectAsState()
    val listed = !answer?.nodes.isNullOrEmpty()
    val rows = nodesDrawn(ownedRead, listed, profiles)
    val state = ownedState(ownedRead, listed, rows)

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.manage_nodes_title")) },
                navigationIcon = {
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testableWithHandler("btn_manage_nodes_back") { onBack() },
                        ) {
                            Icon(
                                imageVector = CIRISIcons.arrowBack,
                                contentDescription = localizedString("mobile.common_back"),
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testable("state_nodes_owned", state),
        ) {
            // ── Graph / List segmented selector ──────────────────────────────
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ViewTab(localizedString("mobile.manage_nodes_view_graph"), view == "graph", "btn_nodes_view_graph") { view = "graph" }
                ViewTab(localizedString("mobile.manage_nodes_view_list"), view == "list", "btn_nodes_view_list") { view = "list" }
            }

            // Whichever view is open: an answer that lists no node says so, and beside a node added this session it says
            // what becomes of that one.
            val empty = when {
                state != "empty" -> null
                rows.isNotEmpty() -> localizedString("mobile.manage_nodes_empty_added")
                view == "graph" -> localizedString("mobile.manage_nodes_empty_graph")
                else -> localizedString("mobile.manage_nodes_empty")
            }

            val delegations = if (view == "graph") delegationsViewModel?.answered() else null
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // What is said stands above the graph and above the list, never at the end of what scrolls: Save to USB is
                // pressed at the end of the list, Set active on any row, and an answer out of sight reads as none. It scrolls
                // on its own and takes at most half of the room, so in a small window or in large text it doesn't push the
                // graph or the list out of reach.
                val most = maxHeight / 2
                val said = rememberTestableScrollState(name = "nodes_lines")
                val banner by viewModel.error.collectAsState()
                val notice by viewModel.notice.collectAsState()
                // The outcome of a press stands at its top: a new one brings that back into sight.
                LaunchedEffect(banner, notice) { said.scrollTo(0) }
                Column(Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = most)
                            .verticalScroll(said)
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NodesLines(viewModel)
                        if (view == "graph") {
                            OwnedNodesBlock(ownedRead, empty)
                            // A line that is not there is no "no": this page asks for none of these, so it says which are
                            // missing.
                            val unread = localizedString(
                                if (delegations == null) "mobile.manage_nodes_graph_unread" else "mobile.manage_nodes_graph_unread_consent",
                            )
                            Text(
                                text = unread,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testable("txt_nodes_links_unread", unread),
                            )
                        }
                    }
                    if (view == "graph") {
                        val activeId by viewModel.activeProfileId.collectAsState()
                        val isSwitching by viewModel.isSwitching.collectAsState()
                        val consent = if (consentObjectsViewModel != null) {
                            consentObjectsViewModel.state.collectAsState().value
                        } else {
                            ConsentObjectsState()
                        }
                        NodeGraphView(
                            profiles = rows,
                            activeProfileId = activeId,
                            ownerKeyId = answer?.owner?.takeIf { ownedRead == OwnedNodesRead.Read },
                            delegations = delegations,
                            consent = consent,
                            switching = isSwitching,
                            onSwitchNode = { viewModel.switchTo(it) },
                            onRemoveNode = { viewModel.removeProfile(it.id) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 8.dp),
                        )
                    } else {
                        NodesListView(
                            viewModel = viewModel,
                            ownedNodesRead = ownedRead,
                            rows = rows,
                            empty = empty,
                            onClaimNode = onClaimNode,
                            onVerifyAgent = onVerifyAgent,
                            onAddFederationId = onAddFederationId,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * What the read of the delegations answered (AI assistants the person handed a duty to), or null while it has not: that read
 * belongs to its own page, and this one only draws what is known of it.
 */
@Composable
private fun DelegationsViewModel.answered(): List<DelegationDto>? {
    val answer by this.delegations.collectAsState()
    val asked by this.loaded.collectAsState()
    val reading by this.loading.collectAsState()
    val failure by this.listError.collectAsState()
    return answer.takeIf { asked && !reading && failure == null }
}

/** One segmented selector button. Selected = filled-tonal, unselected = outlined. */
@Composable
private fun RowScope.ViewTab(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    if (selected) {
        FilledTonalButton(
            onClick = onClick,
            modifier = Modifier.weight(1f).testableWithHandler(testTag) { onClick() },
        ) {
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier.weight(1f).testableWithHandler(testTag) { onClick() },
        ) {
            Text(label, fontSize = 12.sp)
        }
    }
}

/**
 * The LIST half of the toggle — the original Manage Nodes CRUD surface, intact.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NodesListView(
    viewModel: NodeSwitcherViewModel,
    ownedNodesRead: OwnedNodesRead?,
    rows: List<NodeProfile>,
    empty: String?,
    onClaimNode: () -> Unit,
    onVerifyAgent: () -> Unit = {},
    onAddFederationId: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeId by viewModel.activeProfileId.collectAsState()
    val isSwitching by viewModel.isSwitching.collectAsState()
    val bootstrap by viewModel.bootstrap.collectAsState()
    val profiles by viewModel.profiles.collectAsState()

    // USB node-list save/restore folder pickers (private/offline sneakernet).
    var showSaveUsbPicker by remember { mutableStateOf(false) }
    var showRestoreUsbPicker by remember { mutableStateOf(false) }

    // Add-by-* panel state.
    var showAddByCode by remember { mutableStateOf(false) }
    var showAddByUrl by remember { mutableStateOf(false) }
    var codeInput by remember { mutableStateOf("") }
    var codeUrlOverride by remember { mutableStateOf("") }
    var urlName by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf("") }

    // Per-row edit state — id of the profile currently being edited (rename).
    var editingId by remember { mutableStateOf<String?>(null) }
    var editName by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .testableVerticalScroll(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = localizedString("mobile.manage_nodes_subtitle"),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

            // ── Node list ────────────────────────────────────────────────────
            // CSD-035 §2.2: loading, empty, a read list and an UNVERIFIED list
            // (the owned-nodes read failed; the rows are the local fallback)
            // are four different screens, never one.
            OwnedNodesBlock(ownedNodesRead, empty)
            val body = nodesListBody(ownedNodesRead, rows)
            if (body == NodesListBody.LIST || body == NodesListBody.LIST_UNVERIFIED) Column(
                modifier = Modifier.fillMaxWidth().testable("nodes_list", body.name.lowercase()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rows.forEach { profile ->
                    NodeRow(
                        profile = profile,
                        isActive = profile.id == activeId,
                        isSwitching = isSwitching,
                        isEditing = editingId == profile.id,
                        editName = editName,
                        onEditNameChange = { editName = it },
                        onStartEdit = {
                            editingId = profile.id
                            editName = profile.name
                        },
                        onCancelEdit = { editingId = null },
                        onSaveEdit = {
                            viewModel.renameProfile(profile.id, editName)
                            editingId = null
                        },
                        onSwitch = { viewModel.switchTo(profile) },
                        onRemove = { viewModel.removeProfile(profile.id) },
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            // ── Add actions ──────────────────────────────────────────────────
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val toggleByCode = {
                    showAddByCode = !showAddByCode
                    showAddByUrl = false
                    codeUrlOverride = ""
                    viewModel.clearBootstrap()
                }
                val toggleByUrl = {
                    showAddByUrl = !showAddByUrl
                    showAddByCode = false
                }
                OutlinedButton(
                    onClick = toggleByCode,
                    modifier = Modifier.testableWithHandler("btn_add_node_by_code") { toggleByCode() },
                ) {
                    Icon(CIRISIcons.add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(localizedString("mobile.manage_nodes_add_by_code"))
                }
                OutlinedButton(
                    onClick = toggleByUrl,
                    modifier = Modifier.testableWithHandler("btn_add_node_by_url") { toggleByUrl() },
                ) {
                    Text(localizedString("mobile.manage_nodes_add_by_url"))
                }
            }

            if (showAddByCode) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        Modifier.testable("state_nodes_pin", pinState(bootstrap)).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            localizedString("mobile.manage_nodes_add_by_code"),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                        )
                        // An answer belongs to the code it was asked for: another code lets it go, and the address
                        // that was typed for the first one with it.
                        val editCode = { typed: String ->
                            if (typed != codeInput) {
                                codeUrlOverride = ""
                                viewModel.clearBootstrap()
                            }
                            codeInput = typed
                        }
                        rememberTextInputDriver("input_add_node_code", codeInput, onValueChange = editCode)
                        OutlinedTextField(
                            value = codeInput,
                            onValueChange = editCode,
                            label = { Text(localizedString("mobile.manage_nodes_node_code")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testable("input_add_node_code"),
                        )
                        // Shown when the code carries no transport hint, and sent only while it is.
                        val asksAddress = bootstrap.phase == BootstrapPhase.NEED_URL
                        if (asksAddress) {
                            rememberTextInputDriver("input_add_node_code_url", codeUrlOverride) { codeUrlOverride = it }
                            OutlinedTextField(
                                value = codeUrlOverride,
                                onValueChange = { codeUrlOverride = it },
                                label = { Text(localizedString("mobile.manage_nodes_node_url")) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testable("input_add_node_code_url"),
                            )
                        }
                        bootstrap.pinProblem?.let { problem ->
                            val why = localizedString(problem.messageKey, "address", bootstrap.pinAddress.orEmpty())
                            Text(
                                why,
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 12.sp,
                                modifier = if (problem == PinProblem.NO_ANSWER) {
                                    Modifier.testable("state_nodes_pin__error", why)
                                } else {
                                    Modifier.testable("state_nodes_pin__refused", why)
                                },
                            )
                        }
                        bootstrap.pinnedProfile?.let { pinned ->
                            val done = localizedString("mobile.manage_nodes_pinned_ok") + " ${pinned.shownName()}"
                            Text(
                                done,
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 12.sp,
                                modifier = Modifier.testable("state_nodes_pin__populated", done),
                            )
                        }
                        val connect = {
                            viewModel.connectByNodeCode(
                                code = codeInput.trim(),
                                overrideUrl = codeUrlOverride.trim().takeIf { asksAddress && it.isNotBlank() },
                            )
                        }
                        // Said before the press: it goes there. An address typed for a code without one is the person's own.
                        val leads = remember(codeInput, profiles) { viewModel.leadsTo(codeInput) }
                        if (leads != null && bootstrap.pinnedProfile == null) {
                            ai.ciris.mobile.shared.ui.components.CodeLeadsLine(leads, "txt_nodes_code_leads")
                        }
                        // While a pin is out its loading stands where the button was, so the one reason the button
                        // carries is true whenever it is drawn.
                        if (bootstrap.inProgress) {
                            StateBlock(ListState.Loading, tag = "state_nodes_pin__loading", inline = true)
                        } else if (leads?.refused != true) {
                            Button(
                                onClick = connect,
                                enabled = codeInput.isNotBlank(),
                                modifier = Modifier.testableWithHandler(
                                    "btn_add_node_code_connect",
                                    enabled = codeInput.isNotBlank(),
                                ) { connect() },
                            ) {
                                Text(localizedString("mobile.manage_nodes_connect_pin"))
                            }
                            OffReason(
                                "btn_add_node_code_connect",
                                off = codeInput.isBlank(),
                                reason = localizedString("mobile.common_required"),
                            )
                        }
                    }
                }
            }

            if (showAddByUrl) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            localizedString("mobile.manage_nodes_add_by_url"),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                        )
                        Text(
                            localizedString("mobile.manage_nodes_add_by_url_note"),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        rememberTextInputDriver("input_add_node_name", urlName) { urlName = it }
                        OutlinedTextField(
                            value = urlName,
                            onValueChange = { urlName = it },
                            label = { Text(localizedString("mobile.manage_nodes_name")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testable("input_add_node_name"),
                        )
                        rememberTextInputDriver("input_add_node_url", urlInput) { urlInput = it }
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it },
                            label = { Text(localizedString("mobile.manage_nodes_node_url")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testable("input_add_node_url"),
                        )
                        val save = {
                            viewModel.saveProfile(name = urlName, baseUrl = urlInput)
                            urlName = ""
                            urlInput = ""
                            showAddByUrl = false
                        }
                        Button(
                            onClick = save,
                            enabled = urlInput.isNotBlank(),
                            modifier = Modifier.testableWithHandler("btn_add_node_url_save", enabled = urlInput.isNotBlank()) { save() },
                        ) {
                            Text(localizedString("mobile.manage_nodes_save"))
                        }
                        OffReason(
                            "btn_add_node_url_save",
                            off = urlInput.isBlank(),
                            reason = localizedString("mobile.common_required"),
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // ── Claim ownership affordance ───────────────────────────────────
            // Verify a build against the registry. Sits beside claim because
            // both are registry-shaped questions about a node's identity, and
            // this is where an operator already comes to ask them.
            Button(
                onClick = onVerifyAgent,
                modifier = Modifier.fillMaxWidth().testableClickable("btn_manage_nodes_verify") { onVerifyAgent() },
            ) {
                Text(localizedString("mobile.verify_title"))
            }
            Spacer(Modifier.height(8.dp))

            Button(
                onClick = onClaimNode,
                modifier = Modifier.fillMaxWidth().testableClickable("btn_manage_nodes_claim") { onClaimNode() },
            ) {
                Icon(CIRISIcons.keySecure, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(localizedString("mobile.manage_nodes_claim"))
            }
            Text(
                text = localizedString("mobile.manage_nodes_claim_note"),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(12.dp))

            // ── Add Federation ID (WAs-need-fed-IDs migration, catch-up flow) ─
            // For a node owned the legacy way (a password/OAuth WA with NO fed-ID):
            // route to the GUIDED AddFederationIdScreen (name → announce decision →
            // confirm) instead of a bare one-tap mint. Shown ONLY when the logged-in
            // owner has no fed-ID (ownerHasFedId == false); hidden once they have one
            // (true) or when it can't be determined (null, or the read is out again — fail-closed).
            val ownerHasFedId by viewModel.ownerHasFedId.collectAsState()
            if (ownedNodesRead == OwnedNodesRead.Read && ownerHasFedId == false) {
                OutlinedButton(
                    onClick = onAddFederationId,
                    modifier = Modifier.fillMaxWidth().testableClickable("btn_add_federation_id") { onAddFederationId() },
                ) {
                    Icon(CIRISIcons.keySecure, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(localizedString("mobile.manage_nodes_upgrade_fed_id"))
                }
                Text(
                    text = localizedString("mobile.manage_nodes_upgrade_fed_id_note"),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(12.dp))
            }

            // ── Carry your nodes to another device (USB sneakernet) ──────────
            // Private/offline owners don't announce, so owned-node bindings never
            // self-replicate to their other devices. Save the node list to a USB
            // folder here and restore it on the other device — no federation
            // announce required.
            Text(
                text = localizedString("mobile.manage_nodes_usb_title"),
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
            )
            Text(
                text = localizedString("mobile.manage_nodes_usb_note"),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { showSaveUsbPicker = true },
                    modifier = Modifier.testableWithHandler("btn_nodes_save_usb") { showSaveUsbPicker = true },
                ) {
                    Text(localizedString("mobile.manage_nodes_save_usb"))
                }
                OutlinedButton(
                    onClick = { showRestoreUsbPicker = true },
                    modifier = Modifier.testableWithHandler("btn_nodes_restore_usb") { showRestoreUsbPicker = true },
                ) {
                    Text(localizedString("mobile.manage_nodes_restore_usb"))
                }
            }
        }

    DirectoryPickerDialog(
        show = showSaveUsbPicker,
        purpose = ai.ciris.mobile.shared.platform.DirectoryPickerPurpose.UsbCustody,
        onDirectoryPicked = { dir ->
            showSaveUsbPicker = false
            if (dir.isNotBlank()) viewModel.saveNodeListToUsb(dir)
        },
        onDismiss = { showSaveUsbPicker = false },
    )
    DirectoryPickerDialog(
        show = showRestoreUsbPicker,
        purpose = ai.ciris.mobile.shared.platform.DirectoryPickerPurpose.UsbCustody,
        onDirectoryPicked = { dir ->
            showRestoreUsbPicker = false
            if (dir.isNotBlank()) viewModel.restoreNodeListFromUsb(dir)
        },
        onDismiss = { showRestoreUsbPicker = false },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NodeRow(
    profile: NodeProfile,
    isActive: Boolean,
    isSwitching: Boolean,
    isEditing: Boolean,
    editName: String,
    onEditNameChange: (String) -> Unit,
    onStartEdit: () -> Unit,
    onCancelEdit: () -> Unit,
    onSaveEdit: () -> Unit,
    onSwitch: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        color = if (isActive) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().testable("row_node_${profile.id}"),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(
                            color = if (isActive) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline,
                            shape = CircleShape,
                        ),
                )
                Spacer(Modifier.width(8.dp))
                if (isEditing) {
                    rememberTextInputDriver("input_edit_node_name", editName, onValueChange = onEditNameChange)
                    OutlinedTextField(
                        value = editName,
                        onValueChange = onEditNameChange,
                        singleLine = true,
                        modifier = Modifier.weight(1f).testable("input_edit_node_name"),
                    )
                } else {
                    Text(
                        text = profile.shownName() + if (isActive) "  (" + localizedString("mobile.manage_nodes_active") + ")" else "",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Text(profile.baseUrl, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

            // key_id + pinned/auth status line.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                profile.pinnedKeyId?.let {
                    Text(
                        text = localizedString("mobile.accord_ceremony_key_id_label") + ": ${it.take(20)}…",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }
                StatusChip(
                    label = if (profile.isPinned) localizedString("mobile.manage_nodes_pinned")
                    else localizedString("mobile.manage_nodes_unpinned"),
                    on = profile.isPinned,
                )
                StatusChip(
                    label = if (profile.isAuthenticated) localizedString("mobile.manage_nodes_authed")
                    else localizedString("mobile.manage_nodes_no_session"),
                    on = profile.isAuthenticated,
                )
            }

            // Action row. It wraps, as the line above it: on a phone the last button had no room left to be seen.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isEditing) {
                    Button(onClick = onSaveEdit, modifier = Modifier.testableWithHandler("btn_node_save_${profile.id}") { onSaveEdit() }) {
                        Text(localizedString("mobile.manage_nodes_save"))
                    }
                    OutlinedButton(
                        onClick = onCancelEdit,
                        modifier = Modifier.testableWithHandler("btn_nodes_rename_cancel.${profile.id}") { onCancelEdit() },
                    ) {
                        Text(localizedString("mobile.common_cancel"))
                    }
                } else {
                    if (!isActive) {
                        OutlinedButton(
                            onClick = onSwitch,
                            enabled = !isSwitching,
                            modifier = Modifier.testableWithHandler("btn_node_switch_${profile.id}", enabled = !isSwitching) { onSwitch() },
                        ) {
                            Text(localizedString("mobile.manage_nodes_set_active"))
                        }
                    }
                    OutlinedButton(
                        onClick = onStartEdit,
                        modifier = Modifier.testableWithHandler("btn_node_edit_${profile.id}") { onStartEdit() },
                    ) {
                        Icon(CIRISIcons.edit, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(localizedString("mobile.manage_nodes_rename"))
                    }
                    OutlinedButton(
                        onClick = onRemove,
                        modifier = Modifier.testableWithHandler("btn_node_remove_${profile.id}") { onRemove() },
                    ) {
                        Icon(CIRISIcons.delete, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(localizedString("mobile.manage_nodes_remove"))
                    }
                }
            }
            OffReason("btn_node_switch_${profile.id}", off = isSwitching && !isActive && !isEditing)
        }
    }
}

@Composable
private fun StatusChip(label: String, on: Boolean) {
    Surface(
        color = if (on) MaterialTheme.colorScheme.tertiaryContainer
        else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(4.dp),
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            color = if (on) MaterialTheme.colorScheme.onTertiaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/**
 * The name a screen draws for a node profile. The local profile's stored default
 * is drawn in the person's language; a name the person gave it, and every other
 * profile's name, is drawn as stored.
 */
@Composable
internal fun NodeProfile.shownName(): String =
    if (isLocal && name == NodeProfile.LOCAL_STORED_NAME) localizedString("mobile.identity_node_this") else name
