package ai.ciris.mobile.shared.ui.screens.federation

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.ceg.keyBody
import ai.ciris.mobile.shared.ceg.shortKey
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.screens.NOT_READ
import ai.ciris.mobile.shared.viewmodels.Reading
import ai.ciris.mobile.shared.viewmodels.answer
import ai.ciris.mobile.shared.viewmodels.stateWord
import ai.ciris.mobile.shared.viewmodels.federation.NetworkTrustGraphViewModel
import ai.ciris.mobile.shared.viewmodels.federation.PeerWithReachability
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Network → Trust Graph sub-screen (T-E-UI Batch D).
 *
 * Radial trust topology rendered on a Compose [Canvas]:
 *  - Self at the exact center, ring of canonical peers near the middle,
 *    organic peers on the outer ring sorted by trust state
 *    (TRUSTED top, UNKNOWN right, UNTRUSTED bottom, BLOCKED left).
 *  - Each peer node is tinted by its trust state.
 *  - Each edge from self → peer is colored by the peer's trust state
 *    and its opacity is the peer's averaged per-medium reachability
 *    ratio (with a sensible default when no measurement exists yet —
 *    we do NOT collapse "unknown" to 0.0 opacity, that would render a
 *    perfectly healthy peer as a black-out).
 *  - Canonical peers get a thicker stroke ring overlay to distinguish
 *    them from organic peers at the same trust level.
 *  - Tapping a node calls [onPeerClick] with the peer's key id; the
 *    parent dispatcher navigates to ``federation/peer/{key_id}``.
 *
 * Force-directed layout was scoped out for v1 — too much complexity
 * for a first pass; the simpler radial layout is honest about the
 * trust dimension we're actually rendering and stays readable on
 * mobile. Pinch/pan support is also deferred — Compose Multiplatform
 * `Modifier.transformable` is available but the gesture mapping to
 * raw Canvas coordinates is brittle enough that we'd rather ship a
 * static-but-correct first cut than a janky interactive one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkTrustGraphScreen(
    apiClient: CIRISApiClient,
    onPeerClick: (String) -> Unit = {},
    onIssueClick: (String) -> Unit = {},
    vm: NetworkTrustGraphViewModel = remember { NetworkTrustGraphViewModel(apiClient) },
) {
    val identity by vm.identity.collectAsState()
    val read by vm.peers.collectAsState()
    val selectedPeerId by vm.selectedPeerId.collectAsState()

    LaunchedEffect(vm) { vm.load() }

    TrustGraphPage(
        read = read,
        identity = identity,
        selectedPeerId = selectedPeerId,
        onRefresh = { vm.refresh() },
        onPeerTap = { keyId ->
            vm.selectPeer(keyId)
            onPeerClick(keyId)
        },
    )
}

/**
 * The graph for what the two reads came to (CSD-046): a vertex and the count line only of an answered list, and this
 * device at the centre in every state, with its key only where it answered one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrustGraphPage(
    read: Reading<List<PeerWithReachability>>,
    identity: Reading<String>,
    selectedPeerId: String?,
    onRefresh: () -> Unit,
    onPeerTap: (String) -> Unit,
) {
    val peers = read.answer().orEmpty()
    val canonicalCount = peers.count { it.peer.canonical }
    val summary = if (peers.size == 1) {
        localizedString("network.trust_graph.summary_one", "canonical", canonicalCount.toString())
    } else {
        localizedString(
            key = "network.trust_graph.summary",
            params = mapOf(
                "count" to peers.size.toString(),
                "canonical" to canonicalCount.toString(),
            ),
        )
    }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = {
                    Column {
                        Text(localizedString("network.tiles.trust_graph"))
                        if (peers.isNotEmpty()) {
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testable("stat_federation_trust_graph_count", summary),
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testableClickable("btn_trust_graph_refresh") { onRefresh() },
                    ) {
                        Icon(
                            imageVector = CIRISIcons.refresh,
                            contentDescription = localizedString("network.trust_graph.refresh"),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testable("screen_federation_trust_graph"),
        ) {
            // Always compose the Column + TrustGraphCanvas + Legend so that
            // `canvas_trust_graph` (the testable tag inside TrustGraphCanvas)
            // is reachable by the QA walk-test even on a fresh agent with no
            // peers. Loading/empty/error states overlay the same canvas so
            // the test-automation tree stays stable across state transitions
            // — matches the rendering-eagerness pattern T-T2 used on the hub.
            val peersState = read.stateWord { if (it.isEmpty()) "empty" else "populated" }
            val names = rememberNameSizes(identity, peers)
            GraphOverLegend(
                // Both rings, and the names that stand one under the other between them at the person's text size.
                least = with(LocalDensity.current) { 240.dp + (names.line * 6).toDp() },
                modifier = Modifier.fillMaxSize().testable("state_federation_trust_graph_peers", peersState),
                graph = {
                    TrustGraphCanvas(
                        peers = peers,
                        names = names,
                        selectedPeerId = selectedPeerId,
                        onPeerTap = onPeerTap,
                        modifier = Modifier.fillMaxSize(),
                    )
                    TrustGraphCentreLabel(identity)
                    TrustGraphVertexTags(peers, names, onPeerTap)
                },
                legend = { TrustGraphLegend() },
            )
            // What the peer read came to, over the canvas where it named no
            // peer. These don't suppress the canvas; they sit on top so the
            // testTag tree (canvas_trust_graph, screen_federation_trust_graph)
            // is unconditionally present.
            when (read) {
                Reading.Idle -> Box(Modifier.fillMaxSize().testable("state_federation_trust_graph_peers__idle"))
                Reading.Pending -> Box(
                    modifier = Modifier.fillMaxSize().testable("state_federation_trust_graph_peers__loading"),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                // The peer list could not be read: say which failure, never
                // "no peers" with an error line under it (CSD-046).
                is Reading.NotAnswered -> ai.ciris.mobile.shared.ui.screens.ReadFailureBlock(
                    failure = read.failure,
                    tagPrefix = "federation_trust_graph",
                    refusedTag = "state_federation_trust_graph_peers__refused",
                    modifier = Modifier.padding(32.dp),
                )
                is Reading.Answered -> if (peers.isEmpty()) NoPeersOnTheGraph()
            }
        }
    }
}

/**
 * The graph over its legend, the two as high as the page. Large text makes the legend high, and on a phone it left the graph
 * a strip: the graph keeps [least], and where the two are then higher than the page, they scroll.
 */
@Composable
private fun GraphOverLegend(least: Dp, modifier: Modifier, graph: @Composable () -> Unit, legend: @Composable () -> Unit) {
    BoxWithConstraints(modifier) {
        val page = constraints.maxHeight
        Layout(
            content = { Box { graph() }; legend() },
            modifier = Modifier.testableVerticalScroll("trust_graph"),
        ) { (canvas, card), space ->
            val under = card.measure(space.copy(minHeight = 0))
            val over = canvas.measure(Constraints.fixed(space.maxWidth, maxOf(page - under.height, least.roundToPx())))
            layout(space.maxWidth, over.height + under.height) {
                over.place(0, 0)
                under.place(0, over.height)
            }
        }
    }
}

@Composable
private fun NoPeersOnTheGraph() {
    val sentence = localizedString("network.trust_graph.empty")
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            text = sentence,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testable("empty_trust_graph", sentence),
        )
    }
}

/** How big this device's own vertex is, in the middle of a canvas of [w] by [h]. */
private fun centreRadius(w: Float, h: Float): Float = (min(w, h) / 2f * 0.075f).coerceAtMost(34f)

/** How far under this device's own vertex its name starts. */
private const val CENTRE_NAME_GAP = 8f

/** What the ring around a canonical vertex adds to its size, and what stays free around a name, so that nothing touches it. */
private const val CANONICAL_RING = 5.5f
private const val NAME_ROOM = 4f

/** How every name on the canvas is written. */
@Composable
private fun nameStyle() = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 9.sp)

/** What the names on the canvas measure at the person's text size: this device's own, how wide the canonical ones are, and one line of any. */
private class NameSizes(val own: IntSize, val canonical: Int, val line: Int)

/** Measured before this device has answered its key too, as for a key of the usual length: no vertex moves when it does. */
@Composable
private fun rememberNameSizes(identity: Reading<String>, peers: List<PeerWithReachability>): NameSizes {
    val measurer = rememberTextMeasurer()
    val style = nameStyle()
    val own = shortKey(identity.answer() ?: "0".repeat(43))
    return remember(measurer, style, own, peers) {
        val canonical = peers.filter { it.peer.canonical }.maxOfOrNull { measurer.measure(labelFor(it), style).size.width } ?: 0
        measurer.measure(own, style).size.let { NameSizes(it, canonical, it.height) }
    }
}

/**
 * This device's name under its own vertex: its key id, shortened, and the not-read glyph while it has answered none.
 * The tag is the reading's (CSD-046 `centre`), so the glyph goes without it.
 */
@Composable
private fun TrustGraphCentreLabel(identity: Reading<String>) {
    val key = identity.answer()
    val label = if (key == null) NOT_READ else shortKey(key)
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        Text(
            text = label,
            // As the canvas writes the names of the other vertices.
            style = nameStyle(),
            modifier = Modifier
                .offset { IntOffset(0, (h / 2f + centreRadius(w, h) + CENTRE_NAME_GAP).roundToInt()) }
                .then(if (key == null) Modifier else Modifier.testable("txt_federation_trust_graph_centre", label)),
        )
    }
}

/** A peer's vertex: where [TrustGraphCanvas] draws it, and where [TrustGraphVertexTags] names it. */
private class PeerVertex(val peer: PeerWithReachability, val center: Offset, val radius: Float)

/**
 * Where the vertices stand on a canvas of [w] by [h]: self at center, canonical ring inside, organic ring outside.
 *
 * Layout math:
 *  - innerRadius = 0.36 * min(w, h) / 2   → canonical ring; turned or further out where the name under self needs it ([innerRing])
 *  - outerRadius = 0.62 * min(w, h) / 2   → organic ring; further out where a name does not fit between the two rings
 *  - Canonical peers are spread uniformly around the inner ring.
 *  - Organic peers are bucketed by trust state and laid out around the
 *    outer ring in fixed angular sectors:
 *      TRUSTED   centered at 270° (top)
 *      UNKNOWN   centered at   0° (right)
 *      UNTRUSTED centered at  90° (bottom)
 *      BLOCKED   centered at 180° (left)
 *    so a quick glance reveals which direction trouble is in. All of one kind have the whole ring.
 */
private fun peerVertices(peers: List<PeerWithReachability>, w: Float, h: Float, names: NameSizes): List<PeerVertex> {
    val vertices = mutableListOf<PeerVertex>()
    val cx = w / 2f
    val cy = h / 2f
    val half = min(w, h) / 2f
    val nodeRadius = (half * 0.06f).coerceAtMost(28f)

    val canonical = peers.filter { it.peer.canonical }
    val organic = peers.filter { !it.peer.canonical }

    // From one vertex to the next one straight below it: half of each, and the upper one's name between them.
    val between = 2 * nodeRadius + CANONICAL_RING + names.line + 2 * NAME_ROOM
    val outermost = min(w / 2f - nodeRadius, h / 2f - nodeRadius - NAME_ROOM - names.line).coerceAtLeast(half * 0.62f)
    val inner = innerRing(canonical.size, w, h, nodeRadius, names, farthest = outermost - between)
    val outerRadius = (inner.radius + between).coerceIn(half * 0.62f, outermost)

    // ── Canonical ring layout ────────────────────────────────────
    if (canonical.isNotEmpty()) {
        val step = (2.0 * PI) / canonical.size
        canonical.forEachIndexed { idx, p ->
            val angle = inner.start + step * idx
            val px = cx + (inner.radius * cos(angle)).toFloat()
            val py = cy + (inner.radius * sin(angle)).toFloat()
            vertices += PeerVertex(p, Offset(px, py), nodeRadius)
        }
    }

    // ── Organic ring layout (bucket by trust, distribute in sector) ──
    if (organic.isNotEmpty()) {
        val bucketCenters: Map<PeerTrustState, Double> = mapOf(
            PeerTrustState.TRUSTED to -PI / 2.0,     // top
            PeerTrustState.UNKNOWN to 0.0,           // right
            PeerTrustState.UNTRUSTED to PI / 2.0,    // bottom
            PeerTrustState.BLOCKED to PI,            // left
        )
        // Sector half-width: 70° so adjacent buckets stay distinct but
        // visually flow into each other when populated.
        val sectorHalf = (70.0 * PI / 180.0)
        val grouped = organic.groupBy { it.peer.shownTrust }
        for ((trust, group) in grouped) {
            val center = bucketCenters[trust] ?: 0.0
            val n = group.size
            group.forEachIndexed { i, p ->
                // Distribute n nodes within the sector arc.  For n==1
                // we land exactly on the bucket center; otherwise we
                // spread across [-sectorHalf, +sectorHalf].
                val t = if (n == 1) 0.0 else (i.toDouble() / (n - 1)) - 0.5
                // All alike, as where the device keeps no word for any: no direction to tell apart, so they have the whole ring.
                val angle = if (grouped.size == 1) center + 2.0 * PI * i / n else center + t * (2 * sectorHalf)
                val px = cx + (outerRadius * cos(angle)).toFloat()
                val py = cy + (outerRadius * sin(angle)).toFloat()
                vertices += PeerVertex(p, Offset(px, py), nodeRadius)
            }
        }
    }
    return vertices
}

/** The ring of canonical vertices: the angle its first one stands at, and how far out it is. */
private class InnerRing(val start: Double, val radius: Float)

/**
 * The first of [count] vertices stands at the top, and the ring 0.36 of half the canvas out. Where that leaves this device's
 * own name no room, the ring is turned by half a step, or moves out as far as [farthest], whichever needs less: with three,
 * two stood beside the name, and with larger text on a phone it ran over them; with four or six it ran over their names.
 */
private fun innerRing(count: Int, w: Float, h: Float, nodeRadius: Float, names: NameSizes, farthest: Float): InnerRing {
    val top = centreRadius(w, h) + CENTRE_NAME_GAP

    /** What is free between the name and the vertex next to it, or that vertex's own name, where [NAME_ROOM] is all that is wanted. */
    fun free(ring: InnerRing): Float = (0 until count).minOfOrNull { at ->
        val angle = ring.start + 2.0 * PI / count * at
        val aside = abs(ring.radius * cos(angle)).toFloat() - names.own.width / 2f
        val below = (ring.radius * sin(angle)).toFloat() - top
        val itsName = below + nodeRadius + NAME_ROOM
        minOf(
            hypot(maxOf(aside, 0f), maxOf(-below, below - names.own.height, 0f)) - nodeRadius - CANONICAL_RING,
            hypot(maxOf(aside - names.canonical / 2f, 0f), maxOf(-itsName - names.line, itsName - names.own.height, 0f)),
            NAME_ROOM,
        )
    } ?: NAME_ROOM

    fun from(start: Double): InnerRing {
        var ring = InnerRing(start, min(w, h) / 2f * 0.36f)
        while (ring.radius < farthest && free(ring) < NAME_ROOM) ring = InnerRing(start, ring.radius + 1f)
        return ring
    }
    return listOf(from(-PI / 2.0), from(-PI / 2.0 + PI / count)).minWith(compareBy({ it.radius }, { -free(it) }))
}

/**
 * The name of every vertex, on the spot where the canvas draws it (CSD-046 `open_peer`). Draws nothing and takes no
 * touch: a tap there still lands on the canvas below, which finds the vertex itself.
 */
@Composable
private fun TrustGraphVertexTags(peers: List<PeerWithReachability>, names: NameSizes, onPeerTap: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val vertices = remember(peers, names, constraints) {
            peerVertices(peers, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), names)
        }
        val density = LocalDensity.current
        vertices.forEach { v ->
            Box(
                Modifier
                    .offset { IntOffset((v.center.x - v.radius).roundToInt(), (v.center.y - v.radius).roundToInt()) }
                    .size(with(density) { (v.radius * 2).toDp() })
                    .testableWithHandler("btn_federation_trust_graph_open_peer.${v.peer.peer.keyId}") {
                        onPeerTap(v.peer.peer.keyId)
                    },
            )
        }
    }
}

/** The graph itself, drawn from [peerVertices]. */
@Composable
private fun TrustGraphCanvas(
    peers: List<PeerWithReachability>,
    names: NameSizes,
    selectedPeerId: String?,
    onPeerTap: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val outlineColor = MaterialTheme.colorScheme.outline
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val surfaceColor = MaterialTheme.colorScheme.surface
    val primaryColor = MaterialTheme.colorScheme.primary
    val canonicalStrokeColor = MaterialTheme.colorScheme.tertiary

    val trustedColor = primaryColor
    val unknownColor = outlineColor
    val untrustedColor = Color(0xFFF9A825)
    val blockedColor = Color(0xFFC62828)

    fun colorFor(trust: PeerTrustState): Color = when (trust) {
        PeerTrustState.TRUSTED -> trustedColor
        PeerTrustState.UNKNOWN -> unknownColor
        PeerTrustState.UNTRUSTED -> untrustedColor
        PeerTrustState.BLOCKED -> blockedColor
    }

    // Pre-compute node positions outside the canvas draw so we can hit-test
    // them in the pointerInput modifier.  Recomputed when peers list changes.
    data class NodePosition(
        val keyId: String,
        val center: Offset,
        val radius: Float,
        val color: Color,
        val canonical: Boolean,
        val reach: Float,
        val label: String,
    )

    val positions = remember(peers) { mutableListOf<NodePosition>() }

    Canvas(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .testable("canvas_trust_graph")
            .pointerInput(peers) {
                detectTapGestures { offset ->
                    val hit = positions.firstOrNull { node ->
                        val dx = offset.x - node.center.x
                        val dy = offset.y - node.center.y
                        dx * dx + dy * dy <= (node.radius + 18f) * (node.radius + 18f)
                    }
                    if (hit != null) onPeerTap(hit.keyId)
                }
            },
    ) {
        positions.clear()

        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val selfRadius = centreRadius(w, h)

        for (v in peerVertices(peers, w, h, names)) {
            positions += NodePosition(
                keyId = v.peer.peer.keyId,
                center = v.center,
                radius = v.radius,
                color = colorFor(v.peer.peer.shownTrust),
                canonical = v.peer.peer.canonical,
                reach = v.peer.avgRatio?.toFloat() ?: DEFAULT_REACH,
                label = labelFor(v.peer),
            )
        }

        // ── Draw edges from self to every node ──────────────────────
        for (node in positions) {
            // Reachability ratio drives edge opacity; floor at 0.18 so a
            // peer with bad-but-present reachability is still visible.
            val alpha = (node.reach.coerceIn(0f, 1f) * 0.8f + 0.18f).coerceAtMost(1f)
            drawLine(
                color = node.color.copy(alpha = alpha),
                start = Offset(cx, cy),
                end = node.center,
                strokeWidth = 2f,
            )
        }

        // ── Draw nodes ──────────────────────────────────────────────
        for (node in positions) {
            // Body fill
            drawCircle(
                color = node.color,
                radius = node.radius,
                center = node.center,
            )
            // Canonical stroke overlay
            if (node.canonical) {
                drawCircle(
                    color = canonicalStrokeColor,
                    radius = node.radius + 4f,
                    center = node.center,
                    style = Stroke(width = 3f),
                )
            }
            // Selection highlight
            if (node.keyId == selectedPeerId) {
                drawCircle(
                    color = onSurfaceColor,
                    radius = node.radius + 8f,
                    center = node.center,
                    style = Stroke(width = 2f),
                )
            }

            // Compact label below the node (first 6 chars of key id, or
            // alias if set on the underlying peer).
            val labelLayout = textMeasurer.measure(
                text = node.label,
                style = TextStyle(
                    color = onSurfaceColor,
                    fontSize = 9.sp,
                    textDirection = TextDirection.Content, // a name or a key, in its own order on every page
                ),
            )
            drawText(
                textLayoutResult = labelLayout,
                topLeft = Offset(
                    // Under its vertex, and whole: at the edge of the canvas it moves in.
                    (node.center.x - labelLayout.size.width / 2f).coerceIn(0f, maxOf(w - labelLayout.size.width, 0f)),
                    node.center.y + node.radius + NAME_ROOM,
                ),
            )
        }

        // ── Self node at center (drawn LAST so it sits on top of edges) ──
        drawCircle(
            color = surfaceColor,
            radius = selfRadius + 4f,
            center = Offset(cx, cy),
        )
        drawCircle(
            color = primaryColor,
            radius = selfRadius,
            center = Offset(cx, cy),
        )
        drawCircle(
            color = onSurfaceColor,
            radius = selfRadius,
            center = Offset(cx, cy),
            style = Stroke(width = 2f),
        )
    }
}

/** Compact node label — alias override wins if present, else short key id, cut from the part that tells two keys apart. */
internal fun labelFor(peer: PeerWithReachability): String {
    val alias = peer.peer.aliasOverride
    if (!alias.isNullOrBlank()) return alias.take(10)
    return keyBody(peer.peer.keyId).take(6)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrustGraphLegend() {
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    val amber = Color(0xFFF9A825)
    val red = Color(0xFFC62828)

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .testable("card_federation_trust_graph_legend"),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = localizedString("network.trust_graph.legend.title"),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            // Wraps: on a phone the four words don't fit one row in every language, nor with large text.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                LegendDot(primary, localizedString("network.trust_graph.legend.trusted"))
                LegendDot(outline, localizedString("network.trust_graph.legend.unknown"))
                LegendDot(amber, localizedString("network.trust_graph.legend.untrusted"))
                LegendDot(red, localizedString("network.trust_graph.legend.blocked"))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = localizedString("network.trust_graph.legend.canonical_hint"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = localizedString("network.trust_graph.legend.edge_hint"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

/**
 * Fallback edge-opacity factor for peers that have never had a measured
 * reachability sample.  Picked above 0 (so they're visibly drawn) and
 * below 1 (so they don't outshine measured-healthy peers).
 */
private const val DEFAULT_REACH: Float = 0.45f
