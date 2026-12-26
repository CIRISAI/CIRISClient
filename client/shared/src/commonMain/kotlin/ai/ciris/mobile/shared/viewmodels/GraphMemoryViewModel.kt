package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.ui.screens.graph.*
import ai.ciris.mobile.shared.ui.screens.memoryFailure
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * ViewModel for the Memory Graph visualization screen.
 *
 * Manages:
 * - Graph data loading from API
 * - Force simulation state
 * - Node/edge display state
 * - Filter state
 * - Viewport state
 */
class GraphMemoryViewModel(
    private val apiClient: CIRISApiClient
) : ViewModel() {

    companion object {
        private const val TAG = "GraphMemoryViewModel"
        private const val SIMULATION_TICK_MS = 16L // ~60fps
    }

    // Graph display state
    private val _displayState = MutableStateFlow(GraphDisplayState())
    val displayState: StateFlow<GraphDisplayState> = _displayState.asStateFlow()

    // Filter state
    private val _filter = MutableStateFlow(GraphFilter())
    val filter: StateFlow<GraphFilter> = _filter.asStateFlow()

    // Stats: null until the device answered with a list
    private val _stats = MutableStateFlow<GraphStats?>(null)
    val stats: StateFlow<GraphStats?> = _stats.asStateFlow()

    // The read that is out
    private var read: Job? = null

    // Force simulation
    private val simulation = ForceSimulation()
    private var simulationJob: Job? = null

    // Cylinder layout
    val cylinderLayout = CylinderLayout()

    // Canvas dimensions
    private var canvasWidth: Float = 800f
    private var canvasHeight: Float = 600f

    init {
        PlatformLogger.d(TAG, "GraphMemoryViewModel created")
    }

    /**
     * Set canvas dimensions for layout calculations.
     */
    fun setCanvasSize(width: Float, height: Float) {
        canvasWidth = width
        canvasHeight = height
        PlatformLogger.d(TAG, "Canvas size set to ${width}x${height}")
    }

    /**
     * Lets go of the picture, its counts and the memory selected: they answered a question that is no longer the one
     * asked (CSD-028). The range, the telemetry and the layout picked stay.
     */
    fun dropPicture() {
        read?.cancel()
        stopSimulation()
        _stats.value = null
        _displayState.value = _displayState.value.copy(
            nodes = emptyList(), edges = emptyList(), selectedNodeId = null, isLoading = false, asked = false, failure = null, cut = false
        )
    }

    /**
     * Load graph data from API.
     */
    fun loadGraphData() {
        val requestStart = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
        PlatformLogger.d(TAG, ">>> API REQUEST START: hours=${_filter.value.hours}")

        dropPicture()
        _displayState.value = _displayState.value.copy(isLoading = true, asked = true)
        read = viewModelScope.launch {
            try {
                // Pass null for scope to get ALL SCOPES (multi-scope cylinder)
                // The batch edge endpoint now supports cross-scope edges
                val graphData = apiClient.getGraphData(
                    hours = _filter.value.hours,
                    scope = null,  // ALL SCOPES for multi-scope cylinder
                    nodeType = null,
                    limit = 1000,  // High limit for multi-scope cylinder view
                    includeMetrics = _filter.value.includeTelemetry  // Toggle telemetry nodes
                )

                val requestTime = kotlinx.datetime.Clock.System.now().toEpochMilliseconds() - requestStart
                PlatformLogger.d(TAG, "<<< API REQUEST DONE in ${requestTime}ms: ${graphData.nodes.size} nodes, ${graphData.edges.size} edges")
                if (graphData.edges.isEmpty()) {
                    PlatformLogger.d(TAG, "WARNING: No edges returned from API!")
                }

                // Convert to display models (use scope-based coloring for multi-scope view)
                val displayNodes = graphData.nodes.map { node ->
                    GraphNodeDisplay.fromGraphNode(node, colorByScope = true)
                }
                val displayEdges = graphData.edges.map { edge ->
                    GraphEdgeDisplay.fromGraphEdge(edge)
                }

                // A new answer is drawn in the layout picked (the cylinder places its points itself)
                place(displayNodes, _displayState.value.layout)

                // Calculate stats
                val nodesByType = displayNodes.groupBy { it.type }
                    .mapValues { it.value.size }
                val nodesByScope = displayNodes.groupBy { it.scope }
                    .mapValues { it.value.size }

                _stats.value = GraphStats(
                    totalNodes = displayNodes.size,
                    totalEdges = displayEdges.size,
                    nodesByType = nodesByType,
                    nodesByScope = nodesByScope
                )

                _displayState.value = _displayState.value.copy(
                    nodes = displayNodes,
                    edges = displayEdges,
                    isLoading = false,
                    cut = graphData.cut,
                    dataVersion = _displayState.value.dataVersion + 1  // Increment to trigger re-layout
                )

                // Start simulation
                startSimulation()

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.d(TAG, "Failed to load graph data: ${errorForLog(e)}")
                _displayState.value = _displayState.value.copy(isLoading = false, failure = memoryFailure(e))
            }
        }
    }

    /**
     * Refresh data.
     */
    fun refresh() {
        loadGraphData()
    }

    /**
     * Update filter.
     */
    fun updateFilter(newFilter: GraphFilter) {
        if (newFilter == _filter.value) return
        _filter.value = newFilter
        loadGraphData()
    }

    /**
     * Change graph layout.
     */
    fun changeLayout(layout: GraphLayout) {
        stopSimulation()

        val nodes = _displayState.value.nodes.toMutableList()
        place(nodes, layout)

        _displayState.value = _displayState.value.copy(
            nodes = nodes,
            layout = layout
        )
        // It settles in the force-directed layout only, so it starts once that is the layout; without a picture, with the answer
        if (nodes.isNotEmpty()) startSimulation()
    }

    private fun place(nodes: List<GraphNodeDisplay>, layout: GraphLayout) {
        when (layout) {
            GraphLayout.FORCE -> {
                simulation.initializePositions(nodes, canvasWidth, canvasHeight)
            }
            GraphLayout.TIMELINE -> {
                ForceSimulation.applyTimelineLayout(nodes, canvasWidth, canvasHeight)
            }
            GraphLayout.HIERARCHY -> {
                ForceSimulation.applyHierarchyLayout(nodes, canvasWidth, canvasHeight)
            }
            GraphLayout.CIRCULAR -> {
                ForceSimulation.applyCircularLayout(nodes, canvasWidth, canvasHeight)
            }
            GraphLayout.CYLINDER -> {
                // Cylinder layout is applied by CylinderCanvas
                // Just reset the rotation
                cylinderLayout.reset()
                cylinderLayout.applyLayout(nodes, canvasWidth, canvasHeight)
            }
        }
    }

    /**
     * Select a node.
     */
    fun selectNode(nodeId: String?) {
        _displayState.value = _displayState.value.copy(selectedNodeId = nodeId)
    }

    /**
     * Update viewport (pan/zoom).
     */
    fun updateViewport(viewport: GraphViewport) {
        _displayState.value = _displayState.value.copy(viewport = viewport)
    }

    /**
     * Start dragging a node (pins it in place).
     */
    fun startNodeDrag(nodeId: String) {
        val nodes = _displayState.value.nodes.map { node ->
            if (node.id == nodeId) node.copy(fixed = true) else node
        }
        _displayState.value = _displayState.value.copy(nodes = nodes)

        // Reheat simulation
        if (_displayState.value.layout == GraphLayout.FORCE) {
            simulation.reheat()
        }
    }

    /**
     * Drag a node.
     */
    fun dragNode(nodeId: String, dx: Float, dy: Float) {
        val nodes = _displayState.value.nodes.map { node ->
            // A new object: the same one moved in place compares as equal, and no step would reach the screen
            if (node.id == nodeId) node.copy(x = node.x + dx, y = node.y + dy) else node
        }
        _displayState.value = _displayState.value.copy(nodes = nodes)
    }

    /**
     * End dragging a node.
     */
    fun endNodeDrag(nodeId: String) {
        val nodes = _displayState.value.nodes.map { node ->
            if (node.id == nodeId) node.copy(fixed = false) else node
        }
        _displayState.value = _displayState.value.copy(nodes = nodes)
    }

    /**
     * Start force simulation.
     */
    fun startSimulation() {
        PlatformLogger.d(TAG, "startSimulation() called, layout=${_displayState.value.layout}, nodes=${_displayState.value.nodes.size}")
        if (simulationJob?.isActive == true) {
            PlatformLogger.d(TAG, "startSimulation(): already running, returning")
            return
        }
        if (_displayState.value.layout != GraphLayout.FORCE) {
            PlatformLogger.d(TAG, "startSimulation(): layout is not FORCE (${_displayState.value.layout}), returning")
            return
        }

        PlatformLogger.d(TAG, "Starting force simulation")
        simulation.restart()

        _displayState.value = _displayState.value.copy(isSimulationRunning = true)

        simulationJob = viewModelScope.launch {
            while (isActive && simulation.isActive()) {
                // Local CPU each tick: the layout waits for the app to return.
                ai.ciris.mobile.shared.platform.AppVisibility.awaitAwake()
                val nodes = _displayState.value.nodes
                val edges = _displayState.value.edges
                val nodeMap = _displayState.value.nodeMap

                val shouldContinue = simulation.tick(nodes, edges, nodeMap)

                // The points moved: draw them where they are now.
                _displayState.value = _displayState.value.moved()

                if (!shouldContinue) {
                    PlatformLogger.d(TAG, "Simulation stabilized")
                    break
                }

                delay(SIMULATION_TICK_MS)
            }

            _displayState.value = _displayState.value.copy(isSimulationRunning = false)
        }
    }

    /**
     * Stop force simulation.
     */
    fun stopSimulation() {
        PlatformLogger.d(TAG, "Stopping simulation")
        simulation.stop()
        simulationJob?.cancel()
        simulationJob = null
        _displayState.value = _displayState.value.copy(isSimulationRunning = false)
    }

    override fun onCleared() {
        super.onCleared()
        stopSimulation()
    }
}
