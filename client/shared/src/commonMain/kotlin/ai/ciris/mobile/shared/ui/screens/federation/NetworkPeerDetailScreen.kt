package ai.ciris.mobile.shared.ui.screens.federation

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.EdgePeerReachability
import ai.ciris.mobile.shared.models.federation.EdgeReachabilityEntry
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerAppearance
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import androidx.compose.runtime.CompositionLocalProvider
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.theme.CIRISColors
import ai.ciris.mobile.shared.viewmodels.NetworkPeerDetailViewModel
import ai.ciris.mobile.shared.viewmodels.PeerDetailFailure
import ai.ciris.mobile.shared.viewmodels.PeerWrite
import ai.ciris.mobile.shared.viewmodels.SasOutcome
import ai.ciris.mobile.shared.viewmodels.SasOutcomeResult
import ai.ciris.mobile.shared.viewmodels.SasRead
import ai.ciris.mobile.shared.viewmodels.SasWriteRefusal
import ai.ciris.mobile.shared.viewmodels.mismatchSheetKeepsBlock
import ai.ciris.mobile.shared.viewmodels.mismatchUntrustedLineShown
import ai.ciris.mobile.shared.viewmodels.partialWriteLineShown
import ai.ciris.mobile.shared.viewmodels.sasDigitsGrouped
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.CardShell
import ai.ciris.mobile.shared.ui.primitives.CirisButton
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.FieldRow
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.Tone
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.datetime.Clock

/**
 * Network → Peer Detail sub-screen (T-E-UI Batch A).
 *
 * Sections:
 *  - Header: trust glyph + alias + full 32-char hex key id with copy
 *  - Trust state segmented control (BLOCKED guarded by confirm dialog)
 *  - Reachability per medium (ratio bar + last-ok-relative timestamp)
 *  - SAS verification ceremony (CSD-104): the code, the recorded outcome,
 *    "they match" / "they don't match" / withdraw, each behind a ConfirmSheet
 *  - Appearance editor (collapsible — icon + fg/bg hex picker)
 *  - Notes (read-only render today)
 *
 * Backend endpoints: getFederationPeer, getFederationPeerSAS, setFederationPeerSASVerified,
 * setFederationPeerTrust, setFederationPeerAppearance.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkPeerDetailScreen(
    apiClient: CIRISApiClient,
    keyId: String,
    viewModel: NetworkPeerDetailViewModel = viewModel(key = "peer_detail_$keyId") { NetworkPeerDetailViewModel(apiClient, keyId) },
) {
    val detail by viewModel.detail.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val pendingTrust by viewModel.pendingTrust.collectAsState()
    val detailFailure by viewModel.detailFailure.collectAsState()
    val sasRead by viewModel.sasRead.collectAsState()
    val pendingOutcome by viewModel.pendingOutcome.collectAsState()
    val writeInFlight by viewModel.writeInFlight.collectAsState()
    val recordedMismatch by viewModel.recordedMismatch.collectAsState()
    val lastOutcome by viewModel.lastOutcome.collectAsState()
    val writeNote by viewModel.writeNote.collectAsState()
    val appearanceExpanded by viewModel.appearanceExpanded.collectAsState()
    val appearanceDraft by viewModel.appearanceDraft.collectAsState()
    val appearanceSaving by viewModel.appearanceSaving.collectAsState()

    LaunchedEffect(Unit) { viewModel.load() }
    // Where the device refuses a blocked person, blocking and unblocking go through the one panel that says what they do
    // (CSD-152), and the peer is read again when it did something. Elsewhere `blocked` is the mark it was.
    val blocking = ai.ciris.mobile.shared.ui.components.blockingOffered()
    ai.ciris.mobile.shared.ui.components.blockedPeople(setOf(keyId))
    val refusedNow = ai.ciris.mobile.shared.ui.components.blockedHere(keyId)
    var refusedBefore by remember(keyId) { mutableStateOf(refusedNow) }
    LaunchedEffect(refusedNow) {
        if (refusedNow != refusedBefore) {
            refusedBefore = refusedNow
            viewModel.refresh()
        }
    }

    pendingTrust?.let { target ->
        AlertDialog(
            onDismissRequest = { viewModel.cancelPendingTrust() },
            title = { Text(localizedString("network.peer_detail.confirm_block_title")) },
            // Drawn only on a device that does not name `peer:block`: there `blocked` is a label, nothing is refused
            // because of it, and the body says exactly that.
            text = { Text(localizedString("network.peer_detail.confirm_block_body")) },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.confirmPendingTrust() },
                    modifier = Modifier.testableClickable("btn_confirm_block") { viewModel.confirmPendingTrust() },
                ) {
                    Text(
                        text = localizedString("network.peer_detail.confirm_block_button"),
                        color = CIRISColors.ErrorRed,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.cancelPendingTrust() },
                    modifier = Modifier.testableClickable("btn_cancel_block") { viewModel.cancelPendingTrust() },
                ) {
                    Text(localizedString("network.peer_detail.cancel_button"))
                }
            },
        )
    }

    // CSD-104: every recorded outcome goes behind a ConfirmSheet naming who,
    // what changes, and who signs / who sees. Dismissing it writes nothing.
    pendingOutcome?.let { outcome ->
        SasOutcomeSheet(
            outcome = outcome,
            who = detail?.peer?.let { it.aliasOverride ?: it.keyId } ?: keyId,
            trust = detail?.peer?.trust,
            onConfirm = { viewModel.confirmOutcome() },
            onDismiss = { viewModel.cancelOutcome() },
        )
    }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("network.peer_detail.title")) },
                actions = {
                    RefreshAction("btn_federation_peer_detail_refresh", reading = loading, onRefresh = { viewModel.refresh() })
                },
            )
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier.padding(paddingValues).fillMaxSize()
                .testable("state_peer_detail_peer", peerReadState(loading, hasPeer = detail != null, detailFailure)),
        ) {
            val current = detail
            if (current == null && loading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (current == null) {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    // CSD-104 §3a.5: a failed read is not "not found".
                    when (val f = detailFailure) {
                        // Not asked yet: nothing is known about this peer, so nothing is said.
                        null -> Unit
                        PeerDetailFailure.Failed -> StateBlock(
                            state = ListState.Error(
                                title = localizedString("mobile.state_read_failed"),
                                body = localizedString("mobile.state_read_failed_body"),
                            ),
                            tag = "peer_detail_error",
                        )
                        is PeerDetailFailure.Refused -> StateBlock(
                            state = ListState.Empty(localizedString(f.textKey), glyph = GlyphName.LOCK),
                            tag = "state_peer_detail_peer__refused",
                        )
                        PeerDetailFailure.NotFound -> StateBlock(
                            state = ListState.Empty(localizedString("network.peer_detail.not_in_directory"), glyph = GlyphName.INFO),
                            tag = "peer_detail_not_found",
                        )
                    }
                }
            } else {
                // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
                val list = rememberTestableLazyListState(name = "network_peer_detail_list")
                // The banner is the first thing in the list; the control it answers may stand far below it.
                LaunchedEffect(writeNote) { if (writeNote != null) list.scrollToItem(0) }
                LazyColumn(
                    state = list,
                    modifier = Modifier
                        .fillMaxSize()
                        .testable("screen_federation_peer_detail"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // What came of a change that did not simply go through. A read that failed is the page's own state.
                    // The sections below have keys: the line comes and goes over them, and each stays the one it is.
                    writeNote?.let { note ->
                        item(key = "line") {
                            ErrorBanner(
                                message = localizedString(note.textKey),
                                onDismiss = { viewModel.dismissBanner() },
                                tag = "txt_peer_detail_banner", dismissTag = "btn_peer_detail_banner_dismiss",
                            )
                        }
                    }
                    item(key = "peer") { PeerHeader(peer = current.peer) }
                    item(key = "code") {
                        SasVerifySection(
                            read = sasRead,
                            lastOutcome = lastOutcome,
                            recordedMismatch = recordedMismatch,
                            trust = current.peer.trust,
                            inFlight = writeInFlight,
                            onOutcome = { viewModel.requestOutcome(it) },
                        )
                    }
                    if (!current.peer.keepsAWord) blocking?.let { b ->
                        item(key = "block") {
                            BlockSection(blocked = current.peer.refused) { b.ask(keyId, current.peer.aliasOverride, lifting = current.peer.refused) }
                        }
                    }
                    if (current.peer.keepsAWord) item(key = "trust") {
                        TrustStateSection(
                            currentTrust = current.peer.trust,
                            // One flag for both groups: a manual trust change must not
                            // race a mismatch's untrust on the same sideband row.
                            inFlight = writeInFlight,
                            onTrustChange = { word ->
                                val toBlock = word == PeerTrustState.BLOCKED
                                when {
                                    blocking == null -> viewModel.requestTrust(word)
                                    toBlock != current.peer.refused -> blocking.ask(keyId, current.peer.aliasOverride, lifting = !toBlock)
                                    !toBlock -> viewModel.requestTrust(word)
                                }
                            },
                        )
                    }
                    item(key = "reachability") { ReachabilitySection(reachability = current.reachability) }
                    item(key = "look") {
                        AppearanceSection(
                            expanded = appearanceExpanded,
                            draft = appearanceDraft,
                            saving = appearanceSaving,
                            writeInFlight = writeInFlight,
                            onToggle = { viewModel.toggleAppearanceExpanded() },
                            onAppearanceChange = { viewModel.setAppearance(it) },
                            onSave = { viewModel.saveAppearance() },
                        )
                    }
                    item(key = "notes") { NotesSection(notes = current.peer.notes) }
                }
            }
        }
    }
}

/** What the peer read came to, in one word (CSD-104). */
private fun peerReadState(loading: Boolean, hasPeer: Boolean, failure: PeerDetailFailure?): String = when {
    loading -> "loading"
    hasPeer -> "populated"
    else -> when (failure) {
        null -> "idle"
        PeerDetailFailure.Failed -> "error"
        is PeerDetailFailure.Refused -> "refused"
        PeerDetailFailure.NotFound -> "empty"
    }
}

/** What the comparison code's read came to, in one word (CSD-104). */
private fun sasReadState(read: SasRead): String = when (read) {
    SasRead.Loading -> "loading"
    SasRead.NotInDirectory -> "empty"
    is SasRead.RouteAbsent -> "not_on_this_node"
    is SasRead.Failed -> "error"
    is SasRead.Ready -> "populated"
}

// ═══════════════════════════════════════════════════════════════════════════
// Header
// ═══════════════════════════════════════════════════════════════════════════

@Composable
private fun PeerHeader(peer: LocalPeerState) {
    val clipboard = LocalClipboardManager.current
    val (icon, tint) = trustGlyph(peer.shownTrust)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testable("card_peer_header"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(tint.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = trustWord(peer.shownTrust),
                        tint = tint,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = peer.aliasOverride ?: ai.ciris.mobile.shared.ceg.keyLabel(peer.keyId),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (peer.canonical) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = localizedString("network.peers.canonical_chip"),
                            style = MaterialTheme.typography.labelSmall,
                            color = CIRISColors.SignetTeal,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SelectionContainer(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "<${peer.keyId}>",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testable("text_peer_detail_key_id"),
                    )
                }
                IconButton(
                    onClick = { clipboard.setText(AnnotatedString(peer.keyId)) },
                    modifier = Modifier.testableClickable("btn_copy_peer_key") {
                        clipboard.setText(AnnotatedString(peer.keyId))
                    },
                ) {
                    Icon(
                        imageVector = CIRISMaterialIcons.Filled.ContentCopy,
                        contentDescription = localizedString("network.peer_detail.copy_key_id"),
                        tint = CIRISColors.AccentCyan,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// Trust state section
// ═══════════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrustStateSection(
    currentTrust: PeerTrustState,
    inFlight: Boolean,
    onTrustChange: (PeerTrustState) -> Unit,
) {
    SectionCard(titleKey = "network.peer_detail.trust_state_title") {
        val options = listOf(
            PeerTrustState.TRUSTED,
            PeerTrustState.UNKNOWN,
            PeerTrustState.UNTRUSTED,
            PeerTrustState.BLOCKED,
        )
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .testable("seg_trust_state"),
        ) {
            options.forEachIndexed { index, state ->
                SegmentedButton(
                    selected = state == currentTrust,
                    onClick = { if (!inFlight) onTrustChange(state) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    enabled = !inFlight,
                    modifier = Modifier.testableClickable("btn_trust_${state.wire}", enabled = !inFlight) {
                        onTrustChange(state)
                    },
                ) {
                    Text(
                        text = trustWord(state).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
        if (inFlight) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            SavingLine("txt_peer_detail_trust_saving")
        }
    }
}

/** A peer for whom no word is kept: they can be blocked on this device, and unblocked, and nothing else is offered. */
@Composable
private fun BlockSection(blocked: Boolean, onPress: () -> Unit) {
    SectionCard(titleKey = "network.peer_detail.trust_state_title") {
        if (blocked) {
            val said = localizedString("mobile.block_row")
            Text(said, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testable("txt_peer_detail_blocked", said))
        }
        TextButton(onClick = onPress, modifier = Modifier.testableClickable("btn_peer_detail_block") { onPress() }) {
            Text(localizedString(if (blocked) "mobile.block_menu_unblock" else "mobile.block_menu"))
        }
    }
}

/** The word the peers list says for one peer. */
@Composable
private fun trustWord(state: PeerTrustState): String = localizedString(
    when (state) {
        PeerTrustState.TRUSTED -> "network.peers.trust_trusted"
        PeerTrustState.UNKNOWN -> "network.peers.trust_unknown"
        PeerTrustState.UNTRUSTED -> "network.peers.trust_untrusted"
        PeerTrustState.BLOCKED -> "network.peers.trust_blocked"
    },
)

/** Why the control above is off: one change to this peer at a time, and one is on its way (CSD/5 L5). */
@Composable
private fun SavingLine(tag: String) {
    val why = localizedString("mobile.settings_saving")
    Text(
        why,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp).testable(tag, why),
    )
}

// ═══════════════════════════════════════════════════════════════════════════
// Reachability section
// ═══════════════════════════════════════════════════════════════════════════

@Composable
private fun ReachabilitySection(reachability: EdgePeerReachability?) {
    SectionCard(titleKey = "network.peer_detail.reachability_title") {
        val byMedium = reachability?.byMedium.orEmpty()
        if (byMedium.isEmpty()) {
            Text(
                text = localizedString("network.peer_detail.reachability_empty"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                byMedium.forEach { (medium, entry) ->
                    ReachabilityRow(medium = medium, entry = entry)
                }
            }
        }
    }
}

@Composable
private fun ReachabilityRow(medium: String, entry: EdgeReachabilityEntry) {
    val ratio = entry.ratio.coerceIn(0.0, 1.0)
    val pct = (ratio * 100).toInt()

    Column(modifier = Modifier.testable("text_reachability_$medium")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = medium,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$pct%",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = ratioColor(ratio),
            )
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { ratio.toFloat() },
            modifier = Modifier.fillMaxWidth(),
            color = ratioColor(ratio),
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = formatLastOk(entry.lastOkTs),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp,
        )
    }
}

private fun ratioColor(ratio: Double): Color = when {
    ratio >= 0.8 -> CIRISColors.SuccessGreen
    ratio >= 0.4 -> CIRISColors.WarningYellow
    else -> CIRISColors.ErrorRed
}

@Composable
private fun formatLastOk(lastOkTs: Long): String {
    if (lastOkTs <= 0L) return localizedString("network.peer_detail.last_ok_never")
    val nowMs = Clock.System.now().toEpochMilliseconds()
    val deltaMs = nowMs - lastOkTs
    if (deltaMs < 60_000L) return localizedString("network.peer_detail.last_ok_just_now")
    val minutes = deltaMs / 60_000L
    if (minutes < 60L) {
        return localizedString("network.peer_detail.last_ok_min_ago", mapOf("n" to minutes.toString()))
    }
    val hours = minutes / 60L
    if (hours < 24L) {
        return localizedString("network.peer_detail.last_ok_hours_ago", mapOf("n" to hours.toString()))
    }
    val days = hours / 24L
    return localizedString("network.peer_detail.last_ok_days_ago", mapOf("n" to days.toString()))
}

// ═══════════════════════════════════════════════════════════════════════════
// SAS section + modal
// ═══════════════════════════════════════════════════════════════════════════

@Composable
private fun SasVerifySection(
    read: SasRead,
    lastOutcome: SasOutcomeResult?,
    recordedMismatch: Boolean,
    trust: PeerTrustState?,
    inFlight: Boolean,
    onOutcome: (SasOutcome) -> Unit,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    // A recorded mismatch is shown ABOVE the code and stays until the screen is
    // left or a later match supersedes it — a safety event, drawn in the error
    // tone, never as a closed dialog, and never replaced by a refused write.
    if (recordedMismatch) {
        StateBlock(
            state = ListState.Error(
                title = localizedString("network.peer_detail.sas_mismatch_title"),
                body = localizedString("network.peer_detail.sas_mismatch_advice"),
            ),
            tag = "sas_result_mismatch",
            inline = true,
        )
        if (mismatchUntrustedLineShown(recordedMismatch, trust)) {
            FieldRow(
                label = localizedString("network.peer_detail.sas_mismatch_untrusted_label"),
                value = localizedString("network.peer_detail.sas_mismatch_untrusted"),
                tone = Tone.DANGER,
                tag = "txt_peer_detail_mismatch_untrusted",
            )
        }
        Spacer(Modifier.height(12.dp))
    }
    if (lastOutcome is SasOutcomeResult.Refused) {
        StateBlock(
            state = ListState.Error(
                title = localizedString(
                    when (lastOutcome.reason) {
                        SasWriteRefusal.NOT_OWNER -> "network.peer_detail.sas_write_not_owner"
                        SasWriteRefusal.NOT_IN_DIRECTORY -> "network.peer_detail.sas_not_in_directory"
                        SasWriteRefusal.ROUTE_ABSENT -> "network.peer_detail.sas_not_offered"
                        SasWriteRefusal.FAILED -> "network.peer_detail.sas_write_failed"
                    },
                ),
                // A mismatch whose untrust landed but whose record did not is
                // still a mismatch: say what did change.
                body = if (partialWriteLineShown(lastOutcome, trust)) {
                    localizedString("network.peer_detail.sas_write_partial")
                } else null,
                detail = lastOutcome.detail,
            ),
            tag = "sas_write_error",
            inline = true,
        )
        Spacer(Modifier.height(12.dp))
    }
    CardShell(tag = "card_sas_verify", accent = t.brand) {
        Text(localizedString("network.peer_detail.sas_ceremony_title"), style = type.title, color = t.ink)
        Spacer(Modifier.height(8.dp))
        Column(Modifier.fillMaxWidth().testable("state_peer_detail_sas", sasReadState(read))) {
        when (read) {
            SasRead.Loading -> StateBlock(ListState.Loading, tag = "sas_loading", inline = true)
            SasRead.NotInDirectory -> StateBlock(
                ListState.Empty(localizedString("network.peer_detail.sas_not_in_directory"), glyph = GlyphName.INFO),
                tag = "sas_not_in_directory",
                inline = true,
            )
            is SasRead.RouteAbsent -> StateBlock(
                ListState.Empty(localizedString("network.peer_detail.sas_not_offered"), glyph = GlyphName.INFO),
                tag = "sas_not_on_this_node",
                inline = true,
            )
            is SasRead.Failed -> StateBlock(
                ListState.Error(
                    title = localizedString("mobile.state_read_failed"),
                    body = localizedString("mobile.state_read_failed_body"),
                    detail = read.detail,
                ),
                tag = "sas_error",
                inline = true,
            )
            is SasRead.Ready -> {
                Text(localizedString("network.peer_detail.sas_ceremony_instructions"), style = type.body, color = t.dim)
                Spacer(Modifier.height(10.dp))
                FieldRow(
                    label = localizedString("network.peer_detail.sas_words_label"),
                    value = read.sas.words.joinToString(" · "),
                    mono = true,
                    tag = "text_sas_words",
                )
                FieldRow(
                    label = localizedString("network.peer_detail.sas_digits_label"),
                    value = sasDigitsGrouped(read.sas.digits),
                    mono = true,
                    fromTheLeft = true,
                    tag = "text_sas_digits",
                )
                FieldRow(
                    label = localizedString("network.peer_detail.sas_state_label"),
                    value = if (read.verified) {
                        localizedString(
                            "network.peer_detail.sas_state_verified",
                            mapOf("date" to (read.sas.verifiedAt?.take(10) ?: "—")),
                        )
                    } else {
                        localizedString("network.peer_detail.sas_state_not_verified")
                    },
                    tone = if (read.verified) Tone.OK else Tone.INK,
                    tag = "text_sas_state",
                )
                FieldRow(
                    label = localizedString("network.peer_detail.sas_scope_label"),
                    value = localizedString("network.peer_detail.sas_scope_value"),
                    gloss = localizedString("network.peer_detail.sas_covers"),
                    tag = "text_sas_scope",
                    divider = false,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CirisButton(
                        localizedString("network.peer_detail.sas_match"),
                        tag = "btn_sas_match",
                        enabled = !inFlight,
                        onClick = { onOutcome(SasOutcome.MATCH) },
                    )
                    // Its own button, its own sheet, the danger fill: a mismatch
                    // is a report, and must never read as "cancel".
                    CirisButton(
                        localizedString("network.peer_detail.sas_mismatch"),
                        tag = "btn_sas_mismatch",
                        enabled = !inFlight,
                        danger = true,
                        onClick = { onOutcome(SasOutcome.MISMATCH) },
                    )
                }
                if (read.verified) {
                    Spacer(Modifier.height(4.dp))
                    CirisTextButton(
                        localizedString("network.peer_detail.sas_withdraw"),
                        tag = "btn_sas_withdraw",
                        enabled = !inFlight,
                        onClick = { onOutcome(SasOutcome.WITHDRAW) },
                    )
                }
                if (inFlight) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
        }
    }
}

/** The ConfirmSheet for one outcome: exactly three facts — who, what changes, who signs / who sees. */
@Composable
private fun SasOutcomeSheet(
    outcome: SasOutcome,
    who: String,
    trust: PeerTrustState?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Literal keys, one row per outcome, so the localization checks can see every one.
    val prefix: String
    val titleKey: String
    val changesKey: String
    val buttonKey: String
    when (outcome) {
        SasOutcome.MATCH -> {
            prefix = "sas_match"
            titleKey = "network.peer_detail.sas_confirm_match_title"
            changesKey = "network.peer_detail.sas_confirm_match_changes"
            buttonKey = "network.peer_detail.sas_confirm_match_button"
        }
        SasOutcome.MISMATCH -> {
            prefix = "sas_mismatch"
            titleKey = "network.peer_detail.sas_confirm_mismatch_title"
            changesKey = if (mismatchSheetKeepsBlock(trust)) "network.peer_detail.sas_confirm_mismatch_changes_blocked"
            else "network.peer_detail.sas_confirm_mismatch_changes"
            buttonKey = "network.peer_detail.sas_confirm_mismatch_button"
        }
        SasOutcome.WITHDRAW -> {
            prefix = "sas_withdraw"
            titleKey = "network.peer_detail.sas_confirm_withdraw_title"
            changesKey = "network.peer_detail.sas_confirm_withdraw_changes"
            buttonKey = "network.peer_detail.sas_confirm_withdraw_button"
        }
    }
    ConfirmSheet(
        title = localizedString(titleKey),
        facts = listOf(
            ConfirmFact(localizedString("network.peer_detail.sas_fact_who"), who, mono = true),
            ConfirmFact(
                localizedString("network.peer_detail.sas_fact_changes"),
                localizedString(changesKey),
            ),
            ConfirmFact(
                localizedString("network.peer_detail.sas_fact_signs"),
                localizedString("network.peer_detail.sas_fact_signs_value"),
            ),
        ),
        confirmLabel = localizedString(buttonKey),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        destructive = outcome == SasOutcome.MISMATCH,
        tagPrefix = prefix,
    )
}

// ═══════════════════════════════════════════════════════════════════════════
// Appearance section
// ═══════════════════════════════════════════════════════════════════════════

@Composable
private fun AppearanceSection(
    expanded: Boolean,
    draft: PeerAppearance,
    saving: Boolean,
    writeInFlight: Boolean,
    onToggle: () -> Unit,
    onAppearanceChange: (PeerAppearance) -> Unit,
    onSave: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testable("card_appearance"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testableClickable("btn_appearance_expand") { onToggle() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = localizedString("network.peer_detail.appearance_title"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (expanded) CIRISIcons.arrowUp else CIRISIcons.arrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }

            if (expanded) {
                Spacer(Modifier.height(12.dp))
                rememberTextInputDriver("input_appearance_icon", draft.icon ?: "") {
                    onAppearanceChange(draft.copy(icon = it.ifBlank { null }))
                }
                OutlinedTextField(
                    value = draft.icon ?: "",
                    onValueChange = { onAppearanceChange(draft.copy(icon = it.ifBlank { null })) },
                    label = { Text(localizedString("network.peer_detail.appearance_icon_label")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("input_appearance_icon"),
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                rememberTextInputDriver("input_appearance_fg", draft.fgColor ?: "") {
                    onAppearanceChange(draft.copy(fgColor = it.ifBlank { null }))
                }
                OutlinedTextField(
                    value = draft.fgColor ?: "",
                    onValueChange = { onAppearanceChange(draft.copy(fgColor = it.ifBlank { null })) },
                    label = { Text(localizedString("network.peer_detail.appearance_fg_label")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("input_appearance_fg"),
                    singleLine = true,
                    placeholder = { Text("#00d4ff") },
                )
                Spacer(Modifier.height(8.dp))
                rememberTextInputDriver("input_appearance_bg", draft.bgColor ?: "") {
                    onAppearanceChange(draft.copy(bgColor = it.ifBlank { null }))
                }
                OutlinedTextField(
                    value = draft.bgColor ?: "",
                    onValueChange = { onAppearanceChange(draft.copy(bgColor = it.ifBlank { null })) },
                    label = { Text(localizedString("network.peer_detail.appearance_bg_label")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("input_appearance_bg"),
                    singleLine = true,
                    placeholder = { Text("#1a1a2e") },
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onSave,
                    enabled = !saving && !writeInFlight,
                    modifier = Modifier.testableClickable("btn_save_appearance", enabled = !saving && !writeInFlight) { onSave() },
                ) {
                    if (saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(localizedString("network.peer_detail.appearance_save"))
                    }
                }
                if (writeInFlight) SavingLine("txt_peer_detail_appearance_saving")
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// Notes section
// ═══════════════════════════════════════════════════════════════════════════

@Composable
private fun NotesSection(notes: String?) {
    SectionCard(titleKey = "network.peer_detail.notes_title") {
        if (notes.isNullOrBlank()) {
            Text(
                text = localizedString("network.peer_detail.notes_empty"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            SelectionContainer {
                Text(
                    text = notes,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// Shared section card
// ═══════════════════════════════════════════════════════════════════════════

@Composable
private fun SectionCard(titleKey: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testable("card_section_${titleKey.substringAfterLast('.')}"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = localizedString(titleKey),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}
