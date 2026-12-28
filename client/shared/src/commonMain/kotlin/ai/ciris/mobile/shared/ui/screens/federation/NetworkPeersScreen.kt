package ai.ciris.mobile.shared.ui.screens.federation

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.OffReason
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import androidx.compose.runtime.CompositionLocalProvider
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.screens.stateWord
import ai.ciris.mobile.shared.ui.theme.CIRISColors
import ai.ciris.mobile.shared.viewmodels.AddPeerProblem
import ai.ciris.mobile.shared.viewmodels.NetworkPeersViewModel
import ai.ciris.mobile.shared.viewmodels.PageRead
import ai.ciris.mobile.shared.viewmodels.PeerTrustFilter
import ai.ciris.mobile.shared.viewmodels.PeersAnswer
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Warning
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Network → Peers sub-screen (T-E-UI Batch A).
 *
 * Lists the local federation peers (canonical + organic). Each row shows the
 * trust glyph + alias + truncated key id. Trust state and canonical chip
 * follow Sideband / Reticulum cribsheet conventions:
 *  - icon glyph = trust signal (NOT just colour)
 *  - canonical peers get a CIRIS chip overlay (NOT removed from list)
 *
 * Filter row: All / Canonical / Trusted / Unknown / Untrusted / Blocked.
 * "Show CIRIS infrastructure" toggle is independent — toggles whether
 * canonical peers are included alongside organic peers.
 *
 * FAB → ModalBottomSheet for adding a peer from a NodeCode (paste). Add asks
 * first (ConfirmSheet): no route removes a peer that was added by a code.
 * Tapping a row navigates to the parameterised peer-detail route.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkPeersScreen(
    apiClient: CIRISApiClient,
    onNavigateBack: () -> Unit,
    onPeerClick: (String) -> Unit,
    onIssueClick: (String) -> Unit = {},
) {
    val viewModel: NetworkPeersViewModel = viewModel { NetworkPeersViewModel(apiClient) }

    val list by viewModel.list.collectAsState()
    val filter by viewModel.filter.collectAsState()
    val showInfra by viewModel.showCirisInfrastructure.collectAsState()
    val sheet by viewModel.addPeerSheet.collectAsState()
    val sheetInput by viewModel.addPeerInput.collectAsState()
    val sheetProblem by viewModel.addPeerProblem.collectAsState()
    val addOut by viewModel.addPeerOut.collectAsState()

    LaunchedEffect(Unit) { viewModel.load() }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("network.peers.title")) },
                navigationIcon = {
                    // Suppressed on compact viewports — global 3-state
                    // overlay handles back there.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testableClickable("btn_network_peers_back") { onNavigateBack() },
                        ) {
                            Icon(
                                imageVector = CIRISIcons.arrowBack,
                                contentDescription = localizedString("mobile.common_back"),
                            )
                        }
                    } else {
                        // Reserve the global signet/back overlay's footprint so the
                        // TopAppBar title doesn't slide underneath it on compact.
                        Spacer(Modifier.width(56.dp))
                    }
                },
                actions = {
                    RefreshAction("btn_federation_peers_refresh", reading = list is PageRead.Loading, onRefresh = { viewModel.refresh() })
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { viewModel.openAddPeerSheet() },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(localizedString("network.peers.add_peer_fab")) },
                modifier = Modifier.testableClickable("btn_add_peer") { viewModel.openAddPeerSheet() },
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .testable("screen_federation_peers"),
        ) {
            FilterRow(
                filter = filter,
                showInfra = showInfra,
                onFilterChange = viewModel::setFilter,
                onShowInfraChange = viewModel::setShowCirisInfrastructure,
            )

            // The read's state is the block (CSD-033 `list`): one body at a time, so no row of an earlier answer stands
            // under a read that is out or that failed, and "no peers" is said only by an answer that names none.
            Box(modifier = Modifier.fillMaxSize().testable("state_network_peers_list", peersListState(list, showInfra))) {
                when (val read = list) {
                    PageRead.Idle -> Unit
                    PageRead.Loading -> Box(
                        modifier = Modifier.fillMaxSize().testable("state_network_peers_list__loading"),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                    is PageRead.Failed -> ai.ciris.mobile.shared.ui.screens.ReadFailureBlock(
                        failure = read.failure,
                        tagPrefix = "federation_peers",
                        refusedTag = "state_network_peers_list__refused",
                        modifier = Modifier.padding(16.dp),
                    )
                    is PageRead.Ok -> {
                        val peers = read.answer.drawn(showInfra)
                        if (peers.isEmpty()) {
                            EmptyState(nothingMatches = read.answer.any)
                        } else {
                            LazyColumn(
                                // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
                                state = rememberTestableLazyListState(name = "network_peers_list"),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testable("list_peers"),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(peers, key = { it.keyId }) { peer ->
                                    PeerRow(peer = peer, onClick = { onPeerClick(peer.keyId) })
                                }
                                item { Spacer(Modifier.height(80.dp)) } // FAB clearance
                            }
                        }
                    }
                }
            }
        }

        if (sheet != null) {
            var confirming by remember(sheet) { mutableStateOf(false) }
            ModalBottomSheet(
                onDismissRequest = { viewModel.closeAddPeerSheet() },
                sheetState = sheetState,
            ) {
                AddPeerSheet(
                    input = sheetInput,
                    problem = sheetProblem,
                    sending = addOut == sheet,
                    busy = addOut != null,
                    onInputChange = viewModel::setAddPeerInput,
                    onCancel = { viewModel.closeAddPeerSheet() },
                    onSubmit = { viewModel.askAddPeer(); confirming = true },
                )
            }
            if (confirming) {
                ConfirmSheet(
                    title = localizedString("network.peers.add_confirm_title"),
                    facts = listOf(
                        ConfirmFact(localizedString("network.peers.add_confirm_code"), codeEnds(sheetInput), mono = true),
                        ConfirmFact(localizedString("mobile.data_fact_changes"), localizedString("network.peers.add_confirm_changes")),
                        ConfirmFact(localizedString("network.peers.add_confirm_back"), localizedString("network.peers.add_confirm_back_value")),
                    ),
                    confirmLabel = localizedString("network.peers.add_peer_submit"),
                    onConfirm = { confirming = false; viewModel.submitAddPeer() },
                    onDismiss = { confirming = false },
                    tagPrefix = "network_peers_add_confirm",
                )
            }
        }
    }
}

/** The list block's state, for a driver to read: `idle`, `loading`, the failure's word, `empty` or `populated`. */
internal fun peersListState(read: PageRead<PeersAnswer>, showInfra: Boolean): String = when (read) {
    PageRead.Idle -> "idle"
    PageRead.Loading -> "loading"
    is PageRead.Failed -> read.failure.stateWord()
    is PageRead.Ok -> if (read.answer.drawn(showInfra).isEmpty()) "empty" else "populated"
}

/** A pasted code runs to hundreds of characters: its two ends are what a person can compare. */
internal fun codeEnds(code: String): String = code.trim().let { if (it.length <= 40) it else "${it.take(24)}…${it.takeLast(12)}" }

// ═══════════════════════════════════════════════════════════════════════════
// Filter row
// ═══════════════════════════════════════════════════════════════════════════

@Composable
private fun FilterRow(
    filter: PeerTrustFilter,
    showInfra: Boolean,
    onFilterChange: (PeerTrustFilter) -> Unit,
    onShowInfraChange: (Boolean) -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterEntry(PeerTrustFilter.ALL, filter, "network.peers.filter_all", onFilterChange)
            FilterEntry(PeerTrustFilter.CANONICAL, filter, "network.peers.filter_canonical", onFilterChange)
            FilterEntry(PeerTrustFilter.TRUSTED, filter, "network.peers.filter_trusted", onFilterChange)
            FilterEntry(PeerTrustFilter.UNKNOWN, filter, "network.peers.filter_unknown", onFilterChange)
            FilterEntry(PeerTrustFilter.UNTRUSTED, filter, "network.peers.filter_untrusted", onFilterChange)
            FilterEntry(PeerTrustFilter.BLOCKED, filter, "network.peers.filter_blocked", onFilterChange)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(
                checked = showInfra,
                onCheckedChange = onShowInfraChange,
                modifier = Modifier.testableWithHandler("switch_show_infra") { onShowInfraChange(!showInfra) },
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = localizedString("network.peers.show_infra"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FilterEntry(
    target: PeerTrustFilter,
    selected: PeerTrustFilter,
    key: String,
    onSelect: (PeerTrustFilter) -> Unit,
) {
    FilterChip(
        selected = selected == target,
        onClick = { onSelect(target) },
        label = { Text(localizedString(key)) },
        modifier = Modifier.testableClickable("btn_filter_${target.name.lowercase()}") { onSelect(target) },
    )
}

// ═══════════════════════════════════════════════════════════════════════════
// Peer row
// ═══════════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeerRow(peer: LocalPeerState, onClick: () -> Unit) {
    val (icon, tint) = trustGlyph(peer.shownTrust)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testableWithHandler("peer_row_${peer.keyId}") { onClick() },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testableWithHandler("btn_network_peers_open_peer.${peer.keyId}") { onClick() }
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Leading: trust glyph
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = localizedString(trustWord(peer.shownTrust)),
                    tint = tint,
                    modifier = Modifier.size(22.dp),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                // The mark goes under the name where both don't fit: beside it, and with a long trust word, the name had no room.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = peer.aliasOverride ?: ai.ciris.mobile.shared.ceg.keyLabel(peer.keyId),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                    if (peer.canonical) {
                        CanonicalChip(Modifier.align(Alignment.CenterVertically))
                    }
                }
                Spacer(Modifier.height(2.dp))
                // Truncated key id render: <…last10>
                Text(
                    text = "<…${peer.keyId.takeLast(10)}>",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Trailing: trust pill
            TrustPill(peer.shownTrust, tag = "chip_network_peers_trust.${peer.keyId}")
        }
    }
}

@Composable
private fun CanonicalChip(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(CIRISColors.SignetTeal.copy(alpha = 0.25f))
            .border(
                width = 1.dp,
                color = CIRISColors.SignetTeal.copy(alpha = 0.5f),
                shape = RoundedCornerShape(4.dp),
            )
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = localizedString("network.peers.canonical_chip"),
            style = MaterialTheme.typography.labelSmall,
            color = CIRISColors.SignetTeal,
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            letterSpacing = 0.5.sp,
        )
    }
}

/** The bundle's word for a trust: what the pill says, and what the glyph beside it says aloud. */
private fun trustWord(trust: PeerTrustState): String = when (trust) {
    PeerTrustState.TRUSTED -> "network.peers.trust_trusted"
    PeerTrustState.UNKNOWN -> "network.peers.trust_unknown"
    PeerTrustState.UNTRUSTED -> "network.peers.trust_untrusted"
    PeerTrustState.BLOCKED -> "network.peers.trust_blocked"
}

@Composable
private fun TrustPill(trust: PeerTrustState, tag: String) {
    val (_, color) = trustGlyph(trust)
    val key = trustWord(trust)
    Box(
        modifier = Modifier
            .testableResting(tag, localizedString(key))
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = localizedString(key),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontSize = 10.sp,
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// Add Peer bottom sheet
// ═══════════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddPeerSheet(
    input: String,
    problem: AddPeerProblem?,
    /** The add on its way was sent from this sheet: its code stands as it was sent. */
    sending: Boolean,
    /** An add is on its way, from this sheet or an earlier one: another waits for its answer. */
    busy: Boolean,
    onInputChange: (String) -> Unit,
    onCancel: () -> Unit,
    onSubmit: () -> Unit,
) {
    var scanSaid by remember { mutableStateOf(false) }
    val canAdd = input.isNotBlank() && !busy
    val error = when (problem) {
        null -> null
        is AddPeerProblem.Refused -> localizedString(problem.textKey)
        AddPeerProblem.NotKnown -> localizedString("network.peers.add_error_not_known")
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp)
            .testable("sheet_add_peer")
            // Also expose dialog_add_peer here so the QA walk-test's
            // `wait_for_element(DIALOG_ADD_PEER)` resolves once the
            // ModalBottomSheet renders. Compose Multiplatform renders the
            // sheet content in a Popup tree on desktop, so the outer
            // ModalBottomSheet modifier doesn't necessarily reach `/tree`.
            .testable("dialog_add_peer"),
    ) {
        Text(
            text = localizedString("network.peers.add_peer_title"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            // Mirror the dialog_add_peer tag on a Text inside the sheet
            // content so it's reliably discoverable across Compose
            // Multiplatform's popup composition boundary.
            modifier = Modifier.testable("dialog_add_peer"),
        )
        Spacer(Modifier.height(12.dp))

        // The input sink: without it `/input` refuses the field (CIRISClient#30).
        ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver(
            tag = "input_add_peer_code", value = input, onValueChange = onInputChange,
        )
        OutlinedTextField(
            value = input,
            onValueChange = onInputChange,
            readOnly = sending,
            label = { Text(localizedString("network.peers.add_peer_paste_label")) },
            placeholder = { Text(localizedString("network.peers.add_peer_paste_placeholder")) },
            modifier = Modifier
                .fillMaxWidth()
                .testable("input_add_peer_code", input),
            minLines = 3,
            maxLines = 5,
            singleLine = false,
        )

        // The slot is always laid out, empty while there is no error; its tag is there only while it says one, so
        // seeing `text_add_peer_error` means the add did not land (CSD-033 `add_error`).
        Spacer(Modifier.height(8.dp))
        Text(
            text = error.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = CIRISColors.ErrorRed,
            modifier = if (error != null) Modifier.testable("text_add_peer_error", error) else Modifier,
        )

        Spacer(Modifier.height(12.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            OutlinedButton(
                onClick = { scanSaid = true },
                modifier = Modifier.testableClickable("btn_scan_qr") { scanSaid = true },
            ) {
                Text(localizedString("network.peers.add_peer_scan_qr"))
            }
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.testableClickable("btn_add_peer_cancel") { onCancel() },
            ) {
                Text(localizedString("network.peers.add_peer_cancel"))
            }
            Button(
                onClick = onSubmit,
                enabled = canAdd,
                modifier = Modifier.testableClickable("btn_add_peer_submit", enabled = canAdd) { onSubmit() },
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(localizedString("network.peers.add_peer_submit"))
                }
            }
        }
        // Why Add is off (CSD/5 L5): the field's own label.
        OffReason("btn_add_peer_submit", off = input.isBlank() && !busy, reason = localizedString("network.peers.add_peer_paste_label"))
        // In the sheet, which covers the page: a message at the foot of the page would be behind it.
        if (scanSaid) {
            val said = localizedString("network.peers.add_peer_scan_qr_unavailable")
            Text(
                said,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp).testable("txt_network_peers_scan_unavailable", said),
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// Empty state
// ═══════════════════════════════════════════════════════════════════════════

/** An answer that names no peer to draw: none at all, or none that the filter and the switch let through. */
@Composable
private fun EmptyState(nothingMatches: Boolean) {
    val title = localizedString(if (nothingMatches) "network.peers.nothing_matches" else "network.peers.empty_title")
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp)
            .testable("empty_peers", title),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface,
            ),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Filled.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(36.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!nothingMatches) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = localizedString("network.peers.empty_subtitle"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// Shared helpers (also used by NetworkPeerDetailScreen)
// ═══════════════════════════════════════════════════════════════════════════

/**
 * Return the (icon, tint) pair for a trust state. The icon IS the signal —
 * colour tint only reinforces. Mirrors Sideband convention.
 *
 * `account-check`/`account-question`/`account-cancel`/`account-alert` are
 * not present in the base material-icons set we ship; we substitute close
 * equivalents that read at-a-glance the same way:
 *  - TRUSTED  → Check (+ green) — affirmative
 *  - UNKNOWN  → Person (+ neutral) — placeholder, no judgement yet
 *  - BLOCKED  → Close (+ red) — refuse
 *  - UNTRUSTED → Warning (+ amber) — caution
 */
internal fun trustGlyph(trust: PeerTrustState): Pair<ImageVector, Color> = when (trust) {
    PeerTrustState.TRUSTED -> Icons.Filled.Check to CIRISColors.SuccessGreen
    PeerTrustState.UNKNOWN -> Icons.Filled.Person to CIRISColors.TextSecondary
    PeerTrustState.UNTRUSTED -> Icons.Filled.Warning to CIRISColors.WarningYellow
    PeerTrustState.BLOCKED -> CIRISIcons.close to CIRISColors.ErrorRed
}

