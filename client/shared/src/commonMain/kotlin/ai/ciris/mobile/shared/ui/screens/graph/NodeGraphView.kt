package ai.ciris.mobile.shared.ui.screens.graph

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.NodeProfile
import ai.ciris.mobile.shared.models.federation.DelegationDto
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.primitives.OffReason
import ai.ciris.mobile.shared.viewmodels.ConsentObjectsState
import ai.ciris.mobile.shared.viewmodels.GrantDirectionState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Node-mesh graph for the Manage Nodes screen.
 *
 * This is the GRAPH half of the graph ⇄ list toggle. It visualises the user's
 * "consent-driven network topology" as vertices + four edge types, reusing the
 * memory-graph render approach ([GraphCanvas]'s canvas/mote/edge/pan-zoom
 * pattern, [GraphColors] helpers, [GraphViewport] transform) and the agent
 * Interact page's neural animated background ([LiveGraphBackground]).
 *
 * VERTICES = { the user's Fed ID (1), each delegated Agent ID (N), each owned /
 * managed node (M) }.
 *
 * EDGES are coloured / styled by the user's FOUR relationship CATEGORIES (see
 * [EdgeCategory]). A category is the SEMANTIC of a relationship; the raw data
 * sources map onto it (owner-binding → STEWARDSHIP, delegation → PARTNERSHIP, plus
 * its agent→node half → STEWARDSHIP, consent:replication → CONSENT, trust → TRUST).
 *
 * NOTE the CC 0.5.1 distinction the renderer encodes: STEWARDSHIP is OF a node
 * (community/child) — you are responsible for it; PARTNERSHIP/delegation is TO an
 * agent (or trusted person) — you hand them a duty. Different relationships.
 * Forbidden source/target combinations are NEVER drawn even when the underlying
 * data would suggest them — see [isAllowedEdge].
 *
 * The renderer is intentionally NOT a physics engine — vertices are laid out
 * deterministically (Fed ID at the centre, owned nodes on an inner ring, agents
 * on an outer ring) so the same mesh always reads the same way.
 */

/** A vertex kind in the node mesh. */
enum class NodeVertexKind { FED_ID, NODE, AGENT }

/**
 * A clearly DISTINCT, recognizable glyph per vertex kind so the mesh reads at a
 * glance: a person for the user's Fed ID, a server box for a node, a robot head
 * for an agent.
 */
fun NodeVertexKind.glyph(): ImageVector = when (this) {
    NodeVertexKind.FED_ID -> CIRISIcons.person   // person / identity
    NodeVertexKind.NODE -> CIRISIcons.nodeBox    // server / node box
    NodeVertexKind.AGENT -> CIRISIcons.robot     // robot / agent
}

/** What the kind is called on screen (panel badge, legend, the glyph's own description). */
@Composable
private fun NodeVertexKind.word(): String = when (this) {
    NodeVertexKind.FED_ID -> localizedString("mobile.chat_you")
    NodeVertexKind.NODE -> localizedString("mobile.source_device")
    NodeVertexKind.AGENT -> localizedString("mobile.source_agent")
}

/**
 * The user's four relationship CATEGORIES. Each is a distinct semantic with its
 * own allowed/forbidden topology (enforced by [isAllowedEdge]) and its own
 * colour/style + one-sentence legend.
 */
enum class EdgeCategory {
    /**
     * STEWARDSHIP (CC 0.5.1) — you are the accountable, responsible party FOR a
     * node / community / child. Responsibility, never property. ALWAYS targets a
     * node (community / child vertices are not modelled yet). This is distinct
     * from PARTNERSHIP/delegation, which is a duty handed TO an agent or person.
     */
    STEWARDSHIP,

    /**
     * PARTNERSHIP / delegation — you hand a duty/agency TO an agent (or a trusted
     * person). The relationship is WITH whoever you delegate to, not OF a thing.
     */
    PARTNERSHIP,

    /** A scoped, revocable data flow from one point to another. */
    CONSENT,

    /** Delegated authority over a whole domain (registries, news, medical, legal…). */
    TRUST,
}

/** A laid-out vertex (world coordinates centred on origin). */
data class NodeGraphVertex(
    val id: String,
    val kind: NodeVertexKind,
    val label: String,
    val keyId: String?,
    val radius: Float,
    val color: Color,
    val x: Float,
    val y: Float,
    /** The backing profile for NODE vertices (enables switch / remove). */
    val profile: NodeProfile? = null,
    val isActive: Boolean = false,
)

/** A directed edge between two vertices, categorised + optionally state-bearing. */
data class NodeGraphEdge(
    val source: String,
    val target: String,
    val category: EdgeCategory,
    /** Direction-state for CONSENT grants (null for the rest). */
    val state: GrantDirectionState? = null,
    /** Optional scope hint (CONSENT prefixes, or the TRUST domain). */
    val scope: String? = null,
    /** TRUST only: a blanket trust routes a whole domain's data. */
    val blanket: Boolean = false,
)

/** The fully-built mesh ready to render. */
data class NodeGraphData(
    val vertices: List<NodeGraphVertex>,
    val edges: List<NodeGraphEdge>,
) {
    val byId: Map<String, NodeGraphVertex> by lazy { vertices.associateBy { it.id } }
}

private const val NODE_RING_RADIUS = 200f
private const val AGENT_RING_RADIUS = 360f

// Vertex palette (aligned with GraphColors' type colours).
private val FedIdColor = Color(0xFF06B6D4)   // Cyan — identity
private val NodeColor = Color(0xFF3B82F6)     // Blue — node
private val AgentColor = Color(0xFF10B981)    // Green — agent

// Edge palette — one distinct colour per relationship CATEGORY.
private val StewardshipColor = Color(0xFF3B82F6)  // Blue   — responsible FOR a node/community/child
private val PartnershipColor = Color(0xFF10B981)  // Green  — delegation: a duty handed to an agent/person
private val ConsentColor = Color(0xFF8B5CF6)      // Purple — scoped, revocable flow
private val TrustColor = Color(0xFFF59E0B)        // Amber  — delegated domain authority

private const val FED_ID_VERTEX = "fedid:self"

/**
 * Enforce the relationship topology rules — return false for a FORBIDDEN
 * source/target/category combination so the renderer never draws it, even when
 * the raw data would suggest one.
 *
 *  - STEWARDSHIP : OF a node — ALWAYS targets a node (covers user→node, agent→node,
 *                  node→node; community/child are future node-like targets).
 *                  FORBIDDEN: user→user, user→agent, agent→community (≠ node).
 *  - PARTNERSHIP : delegation TO an agent (you↔agent, or agent↔agent). FORBIDDEN:
 *                  user↔user (that is FAMILY).
 *  - CONSENT     : a scoped directional flow (today node→node).
 *  - TRUST       : delegated domain authority (no in-graph constraint modelled yet).
 */
fun isAllowedEdge(category: EdgeCategory, source: NodeVertexKind, target: NodeVertexKind): Boolean =
    when (category) {
        EdgeCategory.STEWARDSHIP -> target == NodeVertexKind.NODE
        EdgeCategory.PARTNERSHIP -> {
            val kinds = listOf(source, target)
            kinds.all { it == NodeVertexKind.FED_ID || it == NodeVertexKind.AGENT } &&
                kinds.any { it == NodeVertexKind.AGENT } // excludes user↔user
        }
        EdgeCategory.CONSENT -> true
        EdgeCategory.TRUST -> true
    }

/**
 * Project the three ViewModels' state into a typed, laid-out node mesh.
 *
 * @param profiles the rows the page draws, one vertex each (NodeSwitcher).
 * @param activeProfileId the currently-active node id.
 * @param delegations device-auth grants — each delegated `client_id` IS an Agent ID. Null is a read that has not
 *   answered: nothing is drawn from it, and the page says so beside the graph.
 * @param consent the bilateral consent:replication state (node A ↔ node B); a direction is drawn once it was granted.
 * @param you what the centre vertex is called on screen; the caller localizes it.
 */
fun buildNodeGraph(
    profiles: List<NodeProfile>,
    activeProfileId: String?,
    delegations: List<DelegationDto>?,
    consent: ConsentObjectsState,
    you: String,
    ownerKeyId: String? = null,
    /** What the local profile is called on screen, when its stored name is the default one; the caller localizes it. */
    localName: String? = null,
): NodeGraphData {
    val vertices = mutableListOf<NodeGraphVertex>()
    val edges = mutableListOf<NodeGraphEdge>()

    fun nodeVid(p: NodeProfile) = "node:${p.id}"
    fun agentVid(clientId: String) = "agent:$clientId"

    // ── Vertex: the person (centre), always ─────────────────────────────────
    // [ownerShortName] is the bound owner's name when the device names one; the
    // full key_id rides in `keyId` for the detail panel.
    vertices += NodeGraphVertex(
        id = FED_ID_VERTEX,
        kind = NodeVertexKind.FED_ID,
        label = you,
        keyId = ownerKeyId?.takeIf { it.isNotBlank() },
        radius = 40f,
        color = FedIdColor,
        x = 0f,
        y = 0f,
    )

    // ── Vertices: owned / managed nodes (inner ring) ────────────────────────
    val nodeCount = profiles.size.coerceAtLeast(1)
    profiles.forEachIndexed { i, p ->
        val angle = -PI / 2 + 2 * PI * i / nodeCount
        vertices += NodeGraphVertex(
            id = nodeVid(p),
            kind = NodeVertexKind.NODE,
            label = (if (p.isLocal && p.name == NodeProfile.LOCAL_STORED_NAME) localName else null)
                ?: p.name.ifBlank { p.baseUrl.ifBlank { p.id } },
            keyId = p.pinnedKeyId,
            radius = if (p.isLocal) 32f else 28f,
            color = NodeColor,
            x = (NODE_RING_RADIUS * cos(angle)).toFloat(),
            y = (NODE_RING_RADIUS * sin(angle)).toFloat(),
            profile = p,
            isActive = p.id == activeProfileId,
        )
    }

    // ── Vertices: delegated agents (outer ring) ─────────────────────────────
    val agentIds = delegations.orEmpty().map { it.clientId }.distinct()
    val agentCount = agentIds.size.coerceAtLeast(1)
    agentIds.forEachIndexed { i, clientId ->
        // Offset the agent ring so agents interleave between the node spokes.
        val angle = -PI / 2 + 2 * PI * i / agentCount + PI / agentCount
        vertices += NodeGraphVertex(
            id = agentVid(clientId),
            kind = NodeVertexKind.AGENT,
            label = clientId,
            keyId = clientId,
            radius = 24f,
            color = AgentColor,
            x = (AGENT_RING_RADIUS * cos(angle)).toFloat(),
            y = (AGENT_RING_RADIUS * sin(angle)).toFloat(),
        )
    }

    val present = vertices.map { it.id }.toSet()
    val byId = vertices.associateBy { it.id }

    // Single funnel for every candidate edge: enforce the topology rules so a
    // FORBIDDEN combination is never drawn, even if the data suggests it.
    fun addEdge(
        source: String,
        target: String,
        category: EdgeCategory,
        state: GrantDirectionState? = null,
        scope: String? = null,
        blanket: Boolean = false,
    ) {
        if (source == target) return
        val s = byId[source] ?: return
        val t = byId[target] ?: return
        if (!isAllowedEdge(category, s.kind, t.kind)) return
        edges += NodeGraphEdge(source, target, category, state, scope, blanket)
    }

    // ── STEWARDSHIP: you → node (owner-binding) ─────────────────────────────
    // Source: the steward-binding (delegates_to user→node) projected into
    // NodeProfile.isOwned, which holds only for a node the device's answer lists.
    // You are responsible FOR the node → always targets a node → allowed.
    profiles.filter { it.isOwned }.forEach { p ->
        addEdge(FED_ID_VERTEX, nodeVid(p), EdgeCategory.STEWARDSHIP)
    }

    // ── PARTNERSHIP: you → agent (delegation TO an agent) ────────────────────
    // Source: a device-auth grant. you↔agent is allowed; you↔user would be
    // FAMILY (forbidden here) and is excluded by isAllowedEdge.
    agentIds.forEach { clientId ->
        addEdge(FED_ID_VERTEX, agentVid(clientId), EdgeCategory.PARTNERSHIP)
    }

    // ── STEWARDSHIP: agent → node (the grant's responsibility for a node) ────
    // A delegation whose target is a node = responsibility for that
    // infrastructure. Delegations are issued by the LOCAL node, so the agent's
    // stewardship lands on the local node (fallback: active, then first).
    val authorityNode = profiles.firstOrNull { it.isLocal }
        ?: profiles.firstOrNull { it.id == activeProfileId }
        ?: profiles.firstOrNull()
    if (authorityNode != null) {
        agentIds.forEach { clientId ->
            addEdge(agentVid(clientId), nodeVid(authorityNode), EdgeCategory.STEWARDSHIP)
        }
    }

    // ── CONSENT: node → node (scoped, revocable consent:replication) ─────────
    // A directional, heavily-scoped, easily-revoked data flow A → B and B → A.
    // A pair the Consent page has only named is no consent: a line is drawn for
    // a direction that was granted, and for no other.
    val ca = consent.nodeA
    val cb = consent.nodeB
    if (ca != null && cb != null) {
        if (consent.aToB == GrantDirectionState.GRANTED) addEdge(nodeVid(ca), nodeVid(cb), EdgeCategory.CONSENT, consent.aToB)
        if (consent.bToA == GrantDirectionState.GRANTED) addEdge(nodeVid(cb), nodeVid(ca), EdgeCategory.CONSENT, consent.bToA)
    }

    // ── TRUST: delegated authority over a whole domain ──────────────────────
    // No trust objects are surfaced by the current ViewModels yet, so none are
    // drawn — but the category stays in the legend so the model is legible. A
    // trust edge (when wired) bundles consent objects; a blanket trust routes a
    // whole domain (medical/legal/financial/governance/advisory). Add via
    // addEdge(..., EdgeCategory.TRUST, scope = "<domain>", blanket = <bool>).

    // Defensive: keep the renderer total (addEdge already guards, belt+braces).
    val safeEdges = edges.filter { it.source in present && it.target in present }
    return NodeGraphData(vertices, safeEdges)
}

/** The person's name in the key id the device names as its owner: the id is `<label>-<fingerprint>`. Null when it names none. */
fun ownerShortName(ownerKeyId: String?): String? =
    ownerKeyId?.takeIf { it.isNotBlank() }?.substringBeforeLast('-')

private fun EdgeCategory.color(): Color = when (this) {
    EdgeCategory.STEWARDSHIP -> StewardshipColor
    EdgeCategory.PARTNERSHIP -> PartnershipColor
    EdgeCategory.CONSENT -> ConsentColor
    EdgeCategory.TRUST -> TrustColor
}

private fun NodeGraphEdge.dashed(): Boolean = when (category) {
    // CONSENT is scoped + revocable — always rendered dashed to read as such.
    EdgeCategory.CONSENT -> true
    else -> false
}

/** The category's name alone, for a line of the detail panel. */
@Composable
private fun EdgeCategory.word(): String = when (this) {
    EdgeCategory.STEWARDSHIP -> localizedString("mobile.manage_nodes_graph_stewardship")
    EdgeCategory.PARTNERSHIP -> localizedString("mobile.manage_nodes_graph_partnership")
    EdgeCategory.CONSENT -> localizedString("mobile.manage_nodes_graph_consent")
    EdgeCategory.TRUST -> localizedString("mobile.manage_nodes_graph_trust")
}

/** One plain sentence per category, for the legend. */
@androidx.compose.runtime.Composable
private fun EdgeCategory.legendLabel(): String = when (this) {
    EdgeCategory.STEWARDSHIP -> localizedString("mobile.graph_legend_stewardship")
    EdgeCategory.PARTNERSHIP -> localizedString("mobile.graph_legend_partnership")
    EdgeCategory.CONSENT -> localizedString("mobile.graph_legend_consent")
    EdgeCategory.TRUST -> localizedString("mobile.graph_legend_trust")
}

/**
 * The node-mesh graph composable. It asks nothing: it draws the page's rows and
 * what other pages' reads have answered (CSD-035).
 *
 * Uses the [GraphCanvas]-style canvas renderer for the mesh. NOTE: the agent
 * Interact page's animated neural backdrop ([LiveGraphBackground]) is
 * deliberately NOT drawn here — it depicts an agent's cognitive/processing
 * state, which a fabric node does not have. Tappable vertices select; a detail
 * panel surfaces the selected vertex's name / key_id / edges and (for nodes)
 * the switch + remove actions.
 */
@Composable
fun NodeGraphView(
    profiles: List<NodeProfile>,
    activeProfileId: String?,
    /** The owner the device names in the page's own read; null while that has not answered, and when it names none. */
    ownerKeyId: String?,
    /** Null while the read of the delegations has not answered. */
    delegations: List<DelegationDto>?,
    consent: ConsentObjectsState,
    /** A switch is out: no other node can be made active until it is through. */
    switching: Boolean,
    onSwitchNode: (NodeProfile) -> Unit,
    onRemoveNode: (NodeProfile) -> Unit,
    modifier: Modifier = Modifier,
) {
    val localName = localizedString("mobile.identity_node_this")
    val ownerName = ownerShortName(ownerKeyId)
    val you = if (ownerName == null) {
        localizedString("mobile.chat_you")
    } else {
        localizedString("mobile.manage_nodes_graph_you_named", "name", ownerName)
    }
    val data = remember(profiles, activeProfileId, delegations, consent, ownerKeyId, you, localName) {
        buildNodeGraph(profiles, activeProfileId, delegations, consent, you, ownerKeyId, localName)
    }
    val textMeasurer = rememberTextMeasurer()

    var viewport by remember { mutableStateOf(GraphViewport()) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var selectedId by remember { mutableStateOf<String?>(null) }

    // Drop a stale selection if the mesh changed underneath us.
    if (selectedId != null && data.byId[selectedId] == null) {
        selectedId = null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(12.dp))
            .background(GraphColors.Background)
            .onSizeChanged { sz ->
                // What is in the middle stays there, first of all the person: the lines above the graph come and go, and with
                // them its height.
                viewport = viewport.copy(
                    offsetX = viewport.offsetX + (sz.width - canvasSize.width) / 2f / viewport.scale,
                    offsetY = viewport.offsetY + (sz.height - canvasSize.height) / 2f / viewport.scale,
                )
                canvasSize = sz
            },
    ) {
        // ── (No neural/"rings" backdrop here) ───────────────────────────────
        // The agent Interact page's animated neural background (LiveGraphBackground)
        // visualises an AGENT's cognitive/processing state. This is the fabric
        // NODE mesh card — a node has no agent processing, so the rings must NOT
        // render here. LiveGraphBackground stays intact for the agent-mode
        // Interact screen; it is simply not drawn on the nodes card.

        // ── Mesh canvas (pan / zoom / tap-select) ───────────────────────────
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .testable("canvas_nodes_mesh")
                .pointerInput(data) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (viewport.scale * zoom).coerceIn(0.3f, 3f)
                        viewport = viewport.copy(
                            offsetX = viewport.offsetX + pan.x / viewport.scale,
                            offsetY = viewport.offsetY + pan.y / viewport.scale,
                            scale = newScale,
                        )
                    }
                }
                .pointerInput(data) {
                    detectTapGestures(
                        onTap = { offset ->
                            val worldX = viewport.inverseTransformX(offset.x)
                            val worldY = viewport.inverseTransformY(offset.y)
                            val hit = findVertexAtPosition(
                                data.vertices, worldX, worldY,
                                touchRadius = 24f / viewport.scale,
                            )
                            selectedId = hit?.id
                        },
                    )
                },
        ) {
            // Edges first (behind vertices).
            data.edges.forEach { edge ->
                val s = data.byId[edge.source] ?: return@forEach
                val t = data.byId[edge.target] ?: return@forEach
                val highlighted = selectedId == edge.source || selectedId == edge.target
                drawMeshEdge(
                    edge = edge,
                    sourceX = viewport.transformX(s.x),
                    sourceY = viewport.transformY(s.y),
                    targetX = viewport.transformX(t.x),
                    targetY = viewport.transformY(t.y),
                    targetRadius = t.radius * viewport.scale,
                    scale = viewport.scale,
                    isHighlighted = highlighted,
                )
            }
            // Vertices.
            data.vertices.forEach { v ->
                drawMeshVertex(
                    vertex = v,
                    x = viewport.transformX(v.x),
                    y = viewport.transformY(v.y),
                    radius = v.radius * viewport.scale,
                    isSelected = selectedId == v.id,
                )
                drawMeshLabel(
                    textMeasurer = textMeasurer,
                    label = v.label,
                    x = viewport.transformX(v.x),
                    y = viewport.transformY(v.y) + v.radius * viewport.scale + 8f,
                    scale = viewport.scale,
                    isSelected = selectedId == v.id,
                )
            }
        }

        // ── Per-vertex glyph overlay + tap/test targets ─────────────────────
        // Canvas-drawn motes can't host an ImageVector or carry testTags, so we
        // overlay a clickable box per vertex (tag node_graph_node_<key_id>) that
        // also renders the kind's distinct glyph (person / server / robot) on top
        // of the drawn disc. These also drive selection on platforms without
        // gesture pointers.
        val density = LocalDensity.current
        data.vertices.forEach { v ->
            val screenX = viewport.transformX(v.x)
            val screenY = viewport.transformY(v.y)
            val rPx = (v.radius * viewport.scale).coerceAtLeast(14f)
            val sizeDp = with(density) { (rPx * 2).toDp() }
            val glyphDp = with(density) { (rPx * 1.1f).toDp() }
            val tagKey = (v.keyId ?: v.id).replace(Regex("[^A-Za-z0-9_-]"), "_")
            Box(
                // From the left in every language, as the canvas draws: counted from the right, a device's own sign and
                // tap target would stand on another device.
                modifier = Modifier
                    .align(AbsoluteAlignment.TopLeft)
                    .absoluteOffset { IntOffset((screenX - rPx).roundToInt(), (screenY - rPx).roundToInt()) }
                    .size(sizeDp)
                    .testableClickable("node_graph_node_$tagKey") { selectedId = v.id },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = v.kind.glyph(),
                    contentDescription = v.kind.word(),
                    tint = Color.White,
                    modifier = Modifier.size(glyphDp),
                )
            }
        }

        // ── Legend (top-start) — COLLAPSED by default ───────────────────────
        // The full legend (vertex kinds + four relationship categories) is tall
        // enough to eclipse the mesh on narrow viewports, so it starts collapsed
        // behind a small "Legend" chip the user taps to expand. (Distinct from
        // the NetworkIdentityScreen node-KEY "?" expander — this is the graph
        // relationship legend.)
        var legendExpanded by remember { mutableStateOf(false) }
        Surface(
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
            color = GraphColors.BackgroundLight.copy(alpha = 0.9f),
            shape = RoundedCornerShape(8.dp),
        ) {
            if (!legendExpanded) {
                // Collapsed: a compact tappable chip.
                Row(
                    modifier = Modifier
                        .testableClickable("btn_graph_legend_toggle") { legendExpanded = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = CIRISIcons.info,
                        contentDescription = null,
                        tint = GraphColors.LabelColor,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = localizedString("mobile.manage_nodes_graph_legend"),
                        style = MaterialTheme.typography.labelMedium,
                        color = GraphColors.LabelColor,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                Column(
                    Modifier.testable("card_nodes_legend_panel").testableVerticalScroll(name = "nodes_legend").padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // Header row doubles as the collapse toggle.
                    Row(
                        modifier = Modifier
                            .testableClickable("btn_graph_legend_toggle") { legendExpanded = false },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = localizedString("mobile.manage_nodes_graph_legend"),
                            style = MaterialTheme.typography.labelMedium,
                            color = GraphColors.LabelColor,
                            fontWeight = FontWeight.Bold,
                        )
                        Icon(
                            imageVector = CIRISIcons.close,
                            contentDescription = null,
                            tint = GraphColors.LabelColorMuted,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                    LegendIconRow(NodeVertexKind.FED_ID.glyph(), FedIdColor, NodeVertexKind.FED_ID.word())
                    LegendIconRow(NodeVertexKind.NODE.glyph(), NodeColor, NodeVertexKind.NODE.word())
                    LegendIconRow(NodeVertexKind.AGENT.glyph(), AgentColor, NodeVertexKind.AGENT.word())
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = localizedString("mobile.manage_nodes_graph_relationships"),
                        style = MaterialTheme.typography.labelSmall,
                        color = GraphColors.LabelColor,
                        fontWeight = FontWeight.Bold,
                    )
                    // One plain sentence per relationship category. TRUST is
                    // always listed even when no trust objects exist yet, so the
                    // four-category model stays legible.
                    EdgeCategory.entries.forEach { cat -> LegendRow(cat.color(), cat.legendLabel()) }
                    Spacer(Modifier.height(2.dp))
                    // The CC 0.5.1 distinction, in one line: you DELEGATE to people /
                    // agents, but you STEWARD nodes / communities / children.
                    Text(
                        text = localizedString("mobile.graph_legend_delegate_steward"),
                        style = MaterialTheme.typography.labelSmall,
                        color = GraphColors.LabelColorMuted,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // ── Selected-vertex detail panel (bottom) ───────────────────────────
        selectedId?.let { id ->
            data.byId[id]?.let { v ->
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(8.dp)
                        .testable("card_nodes_vertex_panel", v.label),
                    color = GraphColors.BackgroundLight.copy(alpha = 0.96f),
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                ) {
                    VertexDetailPanel(
                        vertex = v,
                        data = data,
                        switching = switching,
                        onClose = { selectedId = null },
                        onSwitchNode = onSwitchNode,
                        onRemoveNode = onRemoveNode,
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendRow(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = GraphColors.LabelColorMuted)
    }
}

/** Legend row for a vertex KIND — shows the kind's distinct glyph, tinted. */
@Composable
private fun LegendIconRow(icon: ImageVector, color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = GraphColors.LabelColorMuted)
    }
}

/** The arrow before the other end's name: from here to it, or from it to here. The name stands after the arrow, so to its
 *  left where one reads from the right, and an arrow is not mirrored by itself. */
internal fun linkArrow(outgoing: Boolean, reads: LayoutDirection): String =
    if (outgoing == (reads == LayoutDirection.Ltr)) "→" else "←"

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VertexDetailPanel(
    vertex: NodeGraphVertex,
    data: NodeGraphData,
    switching: Boolean,
    onClose: () -> Unit,
    onSwitchNode: (NodeProfile) -> Unit,
    onRemoveNode: (NodeProfile) -> Unit,
) {
    val incident = data.edges.filter { it.source == vertex.id || it.target == vertex.id }
    Column(
        // It scrolls where the graph is lower than it is: its buttons are at its end.
        modifier = Modifier.testableVerticalScroll(name = "nodes_vertex_panel").padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(vertex.color)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = vertex.kind.word(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                    )
                }
                if (vertex.isActive) {
                    Text(
                        localizedString("mobile.manage_nodes_active"),
                        style = MaterialTheme.typography.labelSmall,
                        color = GraphColors.LabelColorMuted,
                    )
                }
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.testableWithHandler("btn_nodes_vertex_close") { onClose() },
            ) {
                Icon(CIRISIcons.close, contentDescription = localizedString("mobile.common_close"), tint = GraphColors.LabelColorMuted)
            }
        }

        Text(
            text = vertex.label,
            style = MaterialTheme.typography.titleSmall,
            color = GraphColors.LabelColor,
            fontWeight = FontWeight.Bold,
        )
        vertex.keyId?.let {
            Text(
                text = localizedString("mobile.accord_ceremony_key_id_label") + ": ${it.take(28)}${if (it.length > 28) "…" else ""}",
                style = MaterialTheme.typography.labelSmall,
                color = GraphColors.LabelColorMuted,
            )
        }

        if (incident.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            Text(
                localizedString("mobile.manage_nodes_graph_connections"),
                style = MaterialTheme.typography.labelMedium,
                color = GraphColors.LabelColorMuted,
            )
            incident.forEach { e ->
                val outgoing = e.source == vertex.id
                val otherId = if (outgoing) e.target else e.source
                val other = data.byId[otherId]?.label ?: otherId
                val arrow = linkArrow(outgoing, LocalLayoutDirection.current)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(e.category.color()))
                    Text(
                        text = "$arrow $other · ${e.category.word()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = GraphColors.LabelColorMuted,
                    )
                }
            }
        }

        // Node actions (switch / remove) — reuse the existing NodeSwitcher ops.
        vertex.profile?.let { p ->
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!vertex.isActive) {
                    OutlinedButton(
                        onClick = { onSwitchNode(p) },
                        enabled = !switching,
                        modifier = Modifier.testableWithHandler("btn_graph_node_switch_${p.id}", enabled = !switching) { onSwitchNode(p) },
                    ) {
                        Text(localizedString("mobile.manage_nodes_set_active"))
                    }
                }
                OutlinedButton(
                    onClick = { onRemoveNode(p); onClose() },
                    modifier = Modifier.testableWithHandler("btn_graph_node_remove_${p.id}") { onRemoveNode(p); onClose() },
                ) {
                    Icon(CIRISIcons.delete, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(localizedString("mobile.manage_nodes_remove"))
                }
            }
            // The panel is dark in either theme, so the reason takes the panel's own ink.
            CompositionLocalProvider(LocalContentColor provides GraphColors.LabelColorMuted) {
                OffReason("btn_graph_node_switch_${p.id}", off = switching && !vertex.isActive)
            }
        }
    }
}

// ── Canvas drawing (adapted from GraphCanvas) ───────────────────────────────

private fun DrawScope.drawMeshEdge(
    edge: NodeGraphEdge,
    sourceX: Float,
    sourceY: Float,
    targetX: Float,
    targetY: Float,
    targetRadius: Float,
    scale: Float,
    isHighlighted: Boolean,
) {
    val base = edge.category.color()
    val color = if (isHighlighted) GraphColors.lighten(base, 0.3f) else base.copy(alpha = 0.7f)
    // A blanket TRUST edge bundles a whole domain → render it heavier.
    val baseWidth = if (edge.category == EdgeCategory.TRUST && edge.blanket) 3f else 2f
    val strokeWidth = if (isHighlighted) (baseWidth + 1.5f) * scale else baseWidth * scale
    val pathEffect = if (edge.dashed()) {
        PathEffect.dashPathEffect(floatArrayOf(10f * scale, 6f * scale), 0f)
    } else null

    val dx = targetX - sourceX
    val dy = targetY - sourceY
    val dist = sqrt(dx * dx + dy * dy).coerceAtLeast(0.001f)

    // Gentle curve (matches the memory graph's bezier feel).
    val curvature = 0.12f
    val midX = (sourceX + targetX) / 2
    val midY = (sourceY + targetY) / 2
    val perpX = -dy / dist * curvature * dist
    val perpY = dx / dist * curvature * dist
    val controlX = midX + perpX
    val controlY = midY + perpY

    val path = Path().apply {
        moveTo(sourceX, sourceY)
        quadraticBezierTo(controlX, controlY, targetX, targetY)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round, pathEffect = pathEffect),
    )

    // Direction arrowhead, placed just outside the target vertex along the
    // curve's incoming tangent (control-point → target).
    val tx = targetX - controlX
    val ty = targetY - controlY
    val tdist = sqrt(tx * tx + ty * ty).coerceAtLeast(0.001f)
    val ux = tx / tdist
    val uy = ty / tdist
    val tipX = targetX - ux * (targetRadius + 2f)
    val tipY = targetY - uy * (targetRadius + 2f)
    val angle = atan2(uy, ux)
    val headLen = 10f * scale
    val spread = (PI / 7).toFloat()
    val leftX = tipX - headLen * cos(angle - spread)
    val leftY = tipY - headLen * sin(angle - spread)
    val rightX = tipX - headLen * cos(angle + spread)
    val rightY = tipY - headLen * sin(angle + spread)
    drawLine(color, Offset(tipX, tipY), Offset(leftX, leftY), strokeWidth = strokeWidth, cap = StrokeCap.Round)
    drawLine(color, Offset(tipX, tipY), Offset(rightX, rightY), strokeWidth = strokeWidth, cap = StrokeCap.Round)

    // CONSENT scope/lock affordance: a small "gate" glyph sitting on the curve
    // midpoint marks the flow as scoped + revocable. A ratified grant gets a
    // filled gate; a pending/failed one stays an open outline.
    if (edge.category == EdgeCategory.CONSENT) {
        val gateR = 5f * scale
        val granted = edge.state == GrantDirectionState.GRANTED
        // Backing disc so the gate reads against the edge line.
        drawCircle(GraphColors.Background, radius = gateR + 2f, center = Offset(controlX, controlY))
        if (granted) {
            drawCircle(color, radius = gateR, center = Offset(controlX, controlY))
        } else {
            drawCircle(
                color,
                radius = gateR,
                center = Offset(controlX, controlY),
                style = Stroke(width = 1.5f * scale),
            )
        }
    }
}

private fun DrawScope.drawMeshVertex(
    vertex: NodeGraphVertex,
    x: Float,
    y: Float,
    radius: Float,
    isSelected: Boolean,
) {
    if (isSelected) {
        drawCircle(
            color = GraphColors.SelectionColor,
            radius = radius + 4f,
            center = Offset(x, y),
            style = Stroke(width = 3f),
        )
    }
    drawCircle(
        color = GraphColors.darken(vertex.color, 0.3f),
        radius = radius,
        center = Offset(x, y),
    )
    drawCircle(
        color = if (isSelected) GraphColors.lighten(vertex.color, 0.2f) else vertex.color,
        radius = radius - 2f,
        center = Offset(x, y),
    )
    // Active node gets a small inner ring marker.
    if (vertex.isActive) {
        drawCircle(
            color = Color.White.copy(alpha = 0.8f),
            radius = radius * 0.4f,
            center = Offset(x, y),
            style = Stroke(width = 2f),
        )
    }
}

private fun DrawScope.drawMeshLabel(
    textMeasurer: TextMeasurer,
    label: String,
    x: Float,
    y: Float,
    scale: Float,
    isSelected: Boolean,
) {
    val display = if (label.length > 22) label.take(19) + "…" else label
    val fontSize = (10f * scale).coerceIn(8f, 14f)
    val layout = textMeasurer.measure(
        text = display,
        style = TextStyle(
            color = if (isSelected) GraphColors.LabelColor else GraphColors.LabelColorMuted,
            fontSize = fontSize.sp,
            textDirection = TextDirection.Content, // a name or a key, in its own order on every page
        ),
    )
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(x - layout.size.width / 2, y),
    )
}

private fun findVertexAtPosition(
    vertices: List<NodeGraphVertex>,
    x: Float,
    y: Float,
    touchRadius: Float,
): NodeGraphVertex? {
    return vertices.lastOrNull { v ->
        val dx = v.x - x
        val dy = v.y - y
        sqrt(dx * dx + dy * dy) <= v.radius + touchRadius
    }
}
