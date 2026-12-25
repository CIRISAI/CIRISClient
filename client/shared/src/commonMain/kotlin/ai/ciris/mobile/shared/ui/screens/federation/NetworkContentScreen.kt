package ai.ciris.mobile.shared.ui.screens.federation

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.ceg.messageTime
import ai.ciris.mobile.shared.ceg.shortKey
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.FederationContentResponse
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.screens.NOT_READ
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.ReadFailureBlock
import ai.ciris.mobile.shared.viewmodels.Reading
import ai.ciris.mobile.shared.viewmodels.federation.ContentStep
import ai.ciris.mobile.shared.viewmodels.federation.NetworkContentViewModel
import ai.ciris.mobile.shared.viewmodels.federation.SAID_OF_THE_PEER
import ai.ciris.mobile.shared.viewmodels.federation.peersMatching
import ai.ciris.mobile.shared.viewmodels.stateWord
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * Network → Content sub-screen.
 *
 * Two-step flow:
 *  1. PICK_PEER — search/list peers, tap one to advance.
 *  2. FETCH    — read-only peer chip, content_id field, timeout slider,
 *                Fetch button, result panel.
 *
 * Backend contract: ``peer_key_id`` is required on every fetch; there is
 * no global content directory, so the peer must be picked first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkContentScreen(
    apiClient: CIRISApiClient,
    onIssueClick: (String) -> Unit = {},
    vm: NetworkContentViewModel = remember { NetworkContentViewModel(apiClient) },
) {
    val step by vm.step.collectAsState()

    LaunchedEffect(vm) { vm.loadPeers() }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = {
                    Text(
                        when (step) {
                            ContentStep.PICK_PEER -> localizedString("network.content.step1.title")
                            ContentStep.FETCH -> localizedString("network.content.step2.title")
                        },
                    )
                },
                flowNavigationIcon = {
                    if (step == ContentStep.FETCH) {
                        IconButton(
                            onClick = { vm.backToPicker() },
                            modifier = Modifier.testableWithHandler("btn_federation_content_back") { vm.backToPicker() },
                        ) {
                            Icon(
                                imageVector = CIRISIcons.arrowBack,
                                contentDescription = localizedString("network.content.back"),
                            )
                        }
                    }
                },
                actions = {
                    if (step == ContentStep.PICK_PEER) {
                        IconButton(
                            onClick = { vm.loadPeers() },
                            modifier = Modifier.testableWithHandler("btn_federation_content_refresh") { vm.loadPeers() },
                        ) {
                            Icon(
                                imageVector = CIRISIcons.refresh,
                                contentDescription = localizedString("network.content.refresh"),
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testable("screen_federation_content"),
        ) {
            when (step) {
                ContentStep.PICK_PEER -> {
                    val peers by vm.peers.collectAsState()
                    val search by vm.peerSearch.collectAsState()
                    PeerPickerStep(peers = peers, search = search, onSearch = { vm.setPeerSearch(it) }, onPick = { vm.selectPeer(it) })
                }
                ContentStep.FETCH -> FetchStep(vm = vm)
            }
        }
    }
}

// ─── Step 1: Peer picker ─────────────────────────────────────────────────

@Composable
internal fun PeerPickerStep(
    peers: Reading<List<LocalPeerState>>,
    search: String,
    onSearch: (String) -> Unit,
    onPick: (LocalPeerState) -> Unit,
) {
    // The peer read's state (CSD-047 `peer_list`).
    val peerListState = peers.stateWord { if (it.isEmpty()) "empty" else "populated" }
    Column(modifier = Modifier.fillMaxSize().testable("state_federation_content_peer_list", peerListState)) {
        // Search box
        ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver(
            tag = "input_peer_search", value = search, onValueChange = onSearch,
        )
        OutlinedTextField(
            value = search,
            onValueChange = onSearch,
            label = { Text(localizedString("network.content.peer.search")) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testable("input_peer_search", search),
        )

        when (peers) {
            Reading.Idle -> Box(Modifier.fillMaxSize().testable("state_federation_content_peer_list__idle"))
            Reading.Pending -> Box(
                modifier = Modifier.fillMaxSize().testable("state_federation_content_peer_list__loading"),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            // Could not read the peer list: say which failure, never the
            // "no peers" sentence (CSD-047).
            is Reading.NotAnswered -> ReadFailureBlock(
                failure = peers.failure,
                tagPrefix = "federation_content_peers",
                refusedTag = "state_federation_content_peer_list__refused",
                modifier = Modifier.padding(16.dp),
            )
            is Reading.Answered -> {
                val filtered = remember(peers, search) { peersMatching(peers.value, search) }
                when {
                    peers.value.isEmpty() -> NobodyToPick("empty_content_peers", localizedString("network.content.peer.empty"))
                    // The device knows peers, and the search leaves none of them.
                    filtered.isEmpty() -> NobodyToPick(
                        "txt_federation_content_no_match",
                        localizedString("network.content.peer.no_match", "query", search.trim()),
                    )
                    else -> LazyColumn(
                        // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
                        state = rememberTestableLazyListState(name = "peer_picker_step_list"),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(filtered, key = { it.keyId }) { peer ->
                            PeerRow(peer = peer, onClick = { onPick(peer) })
                        }
                    }
                }
            }
        }
    }
}

/** Why there is no row to pick, in place of the rows. */
@Composable
private fun NobodyToPick(tag: String, why: String) {
    Box(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        Text(
            text = why,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.testable(tag, why),
        )
    }
}

@Composable
private fun PeerRow(peer: LocalPeerState, onClick: () -> Unit) {
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .testableClickable("peer_pick_row_${peer.keyId}") { onClick() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testable("row_federation_content_peer.${peer.keyId}", peer.aliasOverride ?: shortKey(peer.keyId))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrustGlyph(peer.trust)
            Spacer(Modifier.size(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = peer.aliasOverride ?: shortKey(peer.keyId),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = shortKey(peer.keyId),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = CIRISIcons.arrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TrustGlyph(trust: PeerTrustState) {
    val color = when (trust) {
        PeerTrustState.TRUSTED -> Color(0xFF2E7D32)
        PeerTrustState.UNTRUSTED -> Color(0xFFF9A825)
        PeerTrustState.BLOCKED -> Color(0xFFC62828)
        PeerTrustState.UNKNOWN -> MaterialTheme.colorScheme.outline
    }
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(color),
        )
    }
}

// ─── Step 2: Content fetch ───────────────────────────────────────────────

@Composable
private fun FetchStep(vm: NetworkContentViewModel) {
    val peer = vm.selectedPeer.collectAsState().value ?: return
    val contentId by vm.contentIdInput.collectAsState()
    val timeoutMs by vm.timeoutMs.collectAsState()
    val content by vm.content.collectAsState()
    val fetching = content == Reading.Pending
    val contentIdValid = vm.validateContentId(contentId)
    // The fetch's state (CSD-047 `result`), by what is drawn under the form.
    val resultState = content.stateWord { "populated" }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testableVerticalScroll()
            .testable("state_federation_content_result", resultState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Selected-peer chip + change link
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrustGlyph(peer.trust)
                Spacer(Modifier.size(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val pickedName = peer.aliasOverride ?: shortKey(peer.keyId)
                    Text(
                        text = pickedName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testable("txt_federation_content_picked", pickedName),
                    )
                    Text(
                        text = shortKey(peer.keyId),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = { vm.backToPicker() },
                    modifier = Modifier.testableWithHandler("btn_federation_content_change") { vm.backToPicker() },
                ) {
                    Text(localizedString("network.content.peer.change"))
                }
            }
        }

        // Content ID input — tagged and drivable: it had neither, so no flow
        // could type a content id (CSD-047).
        ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver(
            tag = "input_content_id", value = contentId, onValueChange = { vm.setContentId(it) },
        )
        OutlinedTextField(
            value = contentId,
            onValueChange = { vm.setContentId(it) },
            label = { Text(localizedString("network.content.fetch.content_id_label")) },
            placeholder = { Text(localizedString("network.content.fetch.content_id_placeholder")) },
            // Fetch says what is wrong with it, below (CSD/5 L5).
            isError = contentId.isNotEmpty() && !contentIdValid,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
            modifier = Modifier.fillMaxWidth().testable("input_content_id", contentId),
        )

        // Timeout slider
        ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver(
            tag = "input_federation_content_timeout",
            value = timeoutMs.toString(),
            onValueChange = { ms -> ms.toIntOrNull()?.let { vm.setTimeout(it) } },
        )
        Column {
            Text(
                text = "${localizedString("network.content.fetch.timeout_label")}: ${timeoutMs}ms",
                style = MaterialTheme.typography.bodyMedium,
            )
            Slider(
                value = timeoutMs.toFloat(),
                onValueChange = { vm.setTimeout(it.toInt()) },
                valueRange = 1_000f..30_000f,
                steps = 28,
                modifier = Modifier.testable("input_federation_content_timeout", timeoutMs.toString()),
            )
        }

        val canFetch = !fetching && contentIdValid
        Button(
            onClick = { vm.fetch() },
            enabled = canFetch,
            modifier = Modifier.fillMaxWidth().testableClickable("btn_content_fetch", enabled = canFetch) { vm.fetch() },
        ) {
            if (fetching) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.size(8.dp))
            }
            Text(localizedString("network.content.fetch.button"))
        }
        // Why Fetch is off (CSD/5 L5): no content id to ask for yet, or a fetch that is out.
        if (!canFetch) {
            val why = localizedString(if (fetching) "network.content.fetch.waiting" else "network.content.fetch.invalid_id")
            Text(
                text = why,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testable("btn_content_fetch__reason", why),
            )
        }

        FetchOutcome(content)
    }
}

/** What the fetch came to: the bytes, or why there are none, and never both. The button above says that one is out. */
@Composable
internal fun FetchOutcome(content: Reading<FederationContentResponse>) {
    when (content) {
        Reading.Idle, Reading.Pending -> Unit
        is Reading.NotAnswered -> when (content.failure) {
            // A fact about this device, not a miss at the peer it was to ask.
            is ReadFailure.NotOnThisNode -> StateBlock(
                state = ListState.Empty(localizedString("network.content.error.not_on_this_device"), glyph = GlyphName.INFO),
                tag = "state_federation_content_result__not_on_this_node",
                inline = true,
            )
            is ReadFailure.Refused -> StateBlock(
                state = ListState.Empty(
                    localizedString(content.failure.textKey),
                    // A lock is for what this session may not do, not for a peer without the bytes.
                    glyph = if (content.failure.textKey in SAID_OF_THE_PEER.values) GlyphName.INFO else GlyphName.LOCK,
                ),
                tag = "state_federation_content_result__refused",
                inline = true,
            )
            // Fetch, above, is what asks again.
            is ReadFailure.Failed -> ReadFailureWithoutRefresh(
                failure = content.failure,
                tag = "text_content_fetch_error",
                again = localizedString("network.content.error.not_fetched"),
            )
        }
        is Reading.Answered -> ResultPanel(content.value)
    }
}

@OptIn(ExperimentalEncodingApi::class)
@Composable
private fun ResultPanel(res: FederationContentResponse) {
    val payloadPreview = remember(res.payloadBase64) { decodePreview(res.payloadBase64) }
    ElevatedCard(modifier = Modifier.fillMaxWidth().testable("card_content_result", res.contentId)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = localizedString("network.content.result.title"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            ResultRow(
                key = localizedString("network.content.result.content_type"),
                value = res.contentType ?: "—",
            )
            ResultRow(
                key = localizedString("network.content.result.size"),
                value = "${res.sizeBytes} B",
            )
            ResultRow(
                key = localizedString("network.content.result.fetched_at"),
                value = messageTime(res.fetchedAt.toString()),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = localizedString("network.content.result.preview"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(8.dp),
            ) {
                Text(
                    text = payloadPreview ?: NOT_READ,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun ResultRow(key: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = key,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
        )
    }
}

/**
 * Decode the first 200 bytes of a base64 payload — render as ASCII when
 * printable, otherwise hex. We intentionally cap the visible window so a
 * multi-MB asset doesn't blow up composition. Null for a payload that is none.
 */
@OptIn(ExperimentalEncodingApi::class)
internal fun decodePreview(payloadBase64: String): String? {
    return try {
        val bytes = Base64.decode(payloadBase64)
        val window = bytes.take(200).toByteArray()
        if (window.all { it.toInt().toChar().let { c -> c == '\n' || c == '\r' || c == '\t' || c.code in 32..126 } }) {
            window.decodeToString()
        } else {
            window.joinToString(" ") { byte ->
                val v = byte.toInt() and 0xFF
                v.toString(16).padStart(2, '0')
            }
        }
    } catch (_: Throwable) {
        null
    }
}
