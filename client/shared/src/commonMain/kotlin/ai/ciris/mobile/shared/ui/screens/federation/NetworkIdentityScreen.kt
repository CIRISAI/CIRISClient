package ai.ciris.mobile.shared.ui.screens.federation

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.FederationIdentity
import ai.ciris.mobile.shared.models.federation.NodeCodeShareResponse
import ai.ciris.mobile.shared.models.federation.ownKey
import ai.ciris.mobile.shared.models.federation.peersCanonicalReading
import ai.ciris.mobile.shared.models.federation.peersTotalReading
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.components.FederationIdBlock
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.QrCode
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.screens.NOT_READ
import ai.ciris.mobile.shared.ui.screens.ReadFailureBlock
import androidx.compose.runtime.CompositionLocalProvider
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.theme.CIRISColors
import ai.ciris.mobile.shared.viewmodels.NetworkIdentityViewModel
import ai.ciris.mobile.shared.viewmodels.PageRead
import ai.ciris.mobile.shared.viewmodels.answer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * Network → Identity sub-screen (T-E-UI Batch A).
 *
 * Exposes:
 *  - Federation signer key (32-char hex inside `<...>` per Reticulum cribsheet)
 *    with copy-to-clipboard and a QR placeholder.
 *  - Stats row: Edge crate version, total peers, canonical peer count.
 *  - Capabilities chip row.
 *  - "This device's code" sub-card with copy, its QR and what it is for.
 *  - The AI assistant's Federation ID.
 *
 * Each block follows its own read (CSD-032 §2.1): what one of them came to is said in its place, and an earlier answer
 * is never drawn while the next one is out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkIdentityScreen(
    apiClient: CIRISApiClient,
    onNavigateBack: () -> Unit,
    onIssueClick: (String) -> Unit = {},
) {
    val viewModel: NetworkIdentityViewModel = viewModel { NetworkIdentityViewModel(apiClient) }

    val identity by viewModel.identity.collectAsState()
    val nodeCode by viewModel.nodeCode.collectAsState()
    val federationId by viewModel.federationId.collectAsState()
    val owner by viewModel.owner.collectAsState()
    // Refresh asks all four again, so it is off while any of them is out.
    val reading = listOf(identity, nodeCode, federationId, owner).any { it is PageRead.Loading }

    LaunchedEffect(Unit) { viewModel.load() }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("network.identity_card.title")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation
                    // there to avoid the prior "back arrow + signet stacked"
                    // bug. Wider viewports (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testableClickable("btn_network_identity_back") { onNavigateBack() },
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
                    RefreshAction("btn_federation_identity_refresh", reading = reading, onRefresh = { viewModel.refresh() })
                },
            )
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier.padding(paddingValues).fillMaxSize()
                .testable("state_network_identity_identity", identityBlockState(identity)),
        ) {
            // Bounded content (4 cards) — switched from LazyColumn to
            // Column.verticalScroll for the same reason as T-T4 on the hub:
            // narrow mobile viewports pushed NodeCodeCard below the
            // LazyColumn's compose window, so text_my_node_code and
            // btn_copy_my_node_code never reached /tree and the iOS
            // federation walk-test reported them missing.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .testableVerticalScroll()
                    .padding(16.dp)
                    .testable("screen_federation_identity"),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (val read = identity) {
                    PageRead.Idle -> Unit
                    PageRead.Loading -> StateBlock(
                        ListState.Loading,
                        tag = "state_network_identity_identity__loading",
                        inline = true,
                    )
                    // The device did not answer for its identity: that stands in place of the header, the counts and
                    // the capabilities, never beside a header of dashes (CSD-032).
                    is PageRead.Failed -> ReadFailureBlock(
                        failure = read.failure,
                        tagPrefix = "federation_identity",
                        refusedTag = null,
                    )
                    // It answered that it can't read its own key: said, and not a read that failed.
                    is PageRead.Ok -> if (read.answer.ownKey == null) {
                        StateBlock(
                            ListState.Empty(localizedString("network.identity_card.key_unread"), glyph = GlyphName.INFO),
                            tag = "state_network_identity_identity__unknown",
                            inline = true,
                        )
                    }
                }
                if (identity !is PageRead.Failed) {
                    IdentityHeaderCard(identity = identity.answer, ownerKeyId = owner.answer)
                    StatsRow(identity = identity.answer)
                    CapabilitiesCard(identity = identity.answer)
                }
                NodeCodeCard(nodeCode)
                FederationIdBlock(
                    federationId,
                    tag = "state_network_identity_federation_id",
                    refusedTag = "state_network_identity_federation_id__refused",
                )
            }
        }
    }
}

/** The state the identity block is in, as CSD-032 names it. Pure. */
internal fun identityBlockState(read: PageRead<FederationIdentity>): String = when (read) {
    PageRead.Idle -> "idle"
    PageRead.Loading -> "loading"
    is PageRead.Failed -> "error"
    is PageRead.Ok -> if (read.answer.ownKey == null) "unknown" else "populated"
}

/** The state the block of this device's code is in, as CSD-032 names it. Pure. */
internal fun codeBlockState(read: PageRead<NodeCodeShareResponse>): String = when (read) {
    PageRead.Idle -> "idle"
    PageRead.Loading -> "loading"
    is PageRead.Failed -> "error"
    is PageRead.Ok -> "populated"
}

// ═══════════════════════════════════════════════════════════════════════════
// Identity header card
// ═══════════════════════════════════════════════════════════════════════════

@Composable
private fun IdentityHeaderCard(identity: FederationIdentity?, ownerKeyId: String?) {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testable("card_identity_header"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // PRIMARY = the OWNER/USER fed-ID (the human's identity, e.g.
            // `eric-moore-v1-<fp>`), sourced from the local node's owner-binding
            // (`GET /v1/setup/owned-nodes` → `owner`). The node's own signer key is
            // shown SECONDARY below ("This node"). When the node is still unclaimed
            // (`ownerKeyId == null`) we fall back to the node key here so the card
            // never shows an empty primary — but it is then explicitly labeled as
            // the node, not the owner.
            val ownerAvailable = !ownerKeyId.isNullOrBlank()
            Text(
                text = if (ownerAvailable) {
                    localizedString("network.identity_card.owner_key_label").ifEmpty { "Your fed-ID" }
                } else {
                    localizedString("network.identity_card.signer_key_label")
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))

            // Primary key id = owner fed-ID when claimed, else the node key.
            val keyId = if (ownerAvailable) ownerKeyId else identity?.ownKey
            val hasKey = !keyId.isNullOrBlank()
            var copied by remember(keyId) { mutableStateOf(false) }
            // Collapsed by default — the full Ed25519 fedcode is long enough to
            // eclipse the rest of the card on narrow viewports, so we show a
            // truncated form (first 8 … last 6) and gate the full key behind a
            // "?" expander. It is open only as long as there is a key to show.
            var keyExpanded by remember(hasKey) { mutableStateOf(false) }
            val truncatedKey = if (!hasKey) {
                NOT_READ
            } else {
                val k = keyId!!
                if (k.length > 16) "<${k.take(8)}…${k.takeLast(6)}>" else "<$k>"
            }
            val shortKey = if (keyExpanded && hasKey) "<$keyId>" else truncatedKey
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = shortKey,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f).testable("text_signer_key_id_short", shortKey),
                )
                // The "?" and Copy stand beside a key only: without one there is nothing to open or to copy (CSD-032).
                if (hasKey) {
                    // "?" affordance toggles the full-key expander. Tapping it
                    // expands/collapses the full monospace fedcode below.
                    IconButton(
                        onClick = { keyExpanded = !keyExpanded },
                        modifier = Modifier.testableWithHandler("btn_node_key_expand") { keyExpanded = !keyExpanded },
                    ) {
                        Text(
                            text = "?",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = CIRISColors.AccentCyan,
                        )
                    }
                    val copy = {
                        clipboard.setText(AnnotatedString(keyId!!))
                        copied = true
                        scope.launch {
                            delay(1500)
                            copied = false
                        }
                        Unit
                    }
                    IconButton(
                        onClick = copy,
                        modifier = Modifier.testableWithHandler("btn_copy_signer_key") { copy() },
                    ) {
                        Icon(
                            imageVector = CIRISMaterialIcons.Filled.ContentCopy,
                            contentDescription = localizedString("network.identity_card.copy_address"),
                            tint = CIRISColors.AccentCyan,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            // Full, selectable monospace key — only when the "?" expander is
            // toggled open. Keeps the SelectionContainer/copy behavior intact.
            if (keyExpanded && hasKey) {
                Spacer(Modifier.height(8.dp))
                SelectionContainer(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "<$keyId>",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        modifier = Modifier.testable("text_signer_key_id", keyId),
                    )
                }
            }
            if (copied) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = localizedString("network.identity_card.copied"),
                    style = MaterialTheme.typography.labelSmall,
                    color = CIRISColors.SuccessGreen,
                )
            }

            // SECONDARY = THIS node's own federation signer key. Only shown when
            // the primary above is the owner fed-ID (claimed); pre-claim the
            // primary already IS the node key, so we don't duplicate it.
            val nodeKeyId = identity?.ownKey
            if (ownerAvailable && nodeKeyId != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = localizedString("network.identity_card.node_key_label").ifEmpty { "This node" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                SelectionContainer(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "<$nodeKeyId>",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        modifier = Modifier.testable("text_node_key_id", nodeKeyId),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // QR placeholder
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                QrPlaceholder(modifier = Modifier.testable("img_identity_qr_placeholder"))
                Column {
                    Text(
                        text = localizedString("network.identity_card.qr_placeholder_label"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = localizedString("network.stats_strip.awaiting_edge_1_0"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp,
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// Stats row (crate / peers total / peers canonical)
// ═══════════════════════════════════════════════════════════════════════════

@Composable
private fun StatsRow(identity: FederationIdentity?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testable("row_identity_stats"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StatChip(
            tag = "text_crate_version",
            label = localizedString(
                "network.identity_card.crate_version",
                mapOf("version" to (identity?.crateVersion ?: NOT_READ)),
            ),
            modifier = Modifier.weight(1f),
        )
        StatChip(
            tag = "text_peer_count_total",
            // A zero the node says it did not measure is drawn as not read, not
            // as 0 (CIRISServer#372, CSD-032). An unreadable store leaves the
            // total a reading, and only the canonical count unread.
            label = localizedString("network.identity_card.peers_total") + ": " + (identity?.peersTotalReading() ?: NOT_READ),
            modifier = Modifier.weight(1f),
        )
        StatChip(
            tag = "text_peer_count_canonical",
            label = localizedString("network.identity_card.peers_canonical") + ": " + (identity?.peersCanonicalReading() ?: NOT_READ),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatChip(tag: String, label: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.testable(tag, label),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        tonalElevation = 2.dp,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
            )
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// Capabilities card
// ═══════════════════════════════════════════════════════════════════════════

@Composable
private fun CapabilitiesCard(identity: FederationIdentity?) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testable("card_identity_capabilities"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = localizedString("network.identity_card.capabilities_title"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            val capabilities = identity?.capabilities.orEmpty()
            if (capabilities.isEmpty()) {
                Text(
                    text = NOT_READ,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                FlowRowChips(capabilities)
            }
        }
    }
}

/**
 * Simple wrapping chip row — Compose Multiplatform doesn't expose the
 * experimental FlowRow on every platform, so we hand-wrap into rows.
 */
@Composable
private fun FlowRowChips(items: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Render chips inline; rely on Row's overflow with wrapped Surface chips.
        // We split into chunks of 3 to keep things tidy on narrow widths.
        items.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { cap ->
                    AssistChip(
                        onClick = {},
                        label = {
                            Text(
                                text = cap,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                            )
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = CIRISColors.SignetTeal.copy(alpha = 0.15f),
                            labelColor = CIRISColors.AccentCyan,
                        ),
                        modifier = Modifier.testableResting("chip_capability_$cap"),
                    )
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// Node Code card
// ═══════════════════════════════════════════════════════════════════════════

/** The card follows the code's own read: what that came to is said here, under this title, and nowhere else (CSD-032). */
@Composable
private fun NodeCodeCard(read: PageRead<NodeCodeShareResponse>) {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testable("card_node_code"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.testable("state_network_identity_code_read", codeBlockState(read)).padding(16.dp)) {
            Text(
                text = localizedString("network.identity_card.device_code_title"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))

            when (read) {
                PageRead.Idle, is PageRead.Ok -> Unit
                PageRead.Loading -> StateBlock(
                    ListState.Loading,
                    tag = "state_network_identity_code_read__loading",
                    inline = true,
                )
                is PageRead.Failed -> {
                    ReadFailureBlock(
                        failure = read.failure,
                        tagPrefix = "network_identity_code",
                        refusedTag = null,
                        inline = true,
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }

            // This device's code, for adding a device and for claiming. Never a person's
            // contact code: that is People's "Share my code" (CSD-092).
            val sent = read.answer
            val code = sent?.shareCode?.takeIf { it.isNotBlank() }
            sent?.shareQrPayload?.let { payload ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    QrCode(
                        value = payload,
                        contentDescription = localizedString("network.identity_card.device_code_title"),
                        tag = "qr_network_identity_code_qr",
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            SelectionContainer {
                Text(
                    text = code ?: NOT_READ,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 12.sp,
                    modifier = Modifier.testable("text_my_node_code", code ?: NOT_READ),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = localizedString("network.identity_card.device_code_hint"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 16.sp,
            )

            // Copy stands beside a code only.
            if (code != null) {
                var copied by remember(code) { mutableStateOf(false) }
                val copy = {
                    clipboard.setText(AnnotatedString(code))
                    copied = true
                    scope.launch {
                        delay(1500)
                        copied = false
                    }
                    Unit
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(
                        onClick = copy,
                        modifier = Modifier.testableWithHandler("btn_copy_my_node_code") { copy() },
                    ) {
                        Icon(
                            imageVector = CIRISMaterialIcons.Filled.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(localizedString("network.identity_card.copy_node_code"))
                    }
                    if (copied) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = localizedString("network.identity_card.copied"),
                            style = MaterialTheme.typography.labelSmall,
                            color = CIRISColors.SuccessGreen,
                        )
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// Shared helpers
// ═══════════════════════════════════════════════════════════════════════════

@Composable
private fun QrPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(64.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(
                width = 1.dp,
                color = CIRISColors.AccentCyan.copy(alpha = 0.4f),
                shape = RoundedCornerShape(8.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = CIRISIcons.identity,
            contentDescription = null,
            tint = CIRISColors.AccentCyan,
            modifier = Modifier.size(36.dp),
        )
    }
}
