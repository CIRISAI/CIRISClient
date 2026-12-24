package ai.ciris.mobile.shared.ui.screens.graph

import ai.ciris.api.models.GraphScope
import ai.ciris.api.models.NodeType
import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The memory graph's force-directed layout (CSD-028) starts to settle with the pick, and every memory stays in the picture. */
class ForceSimulationTest {
    private val scope = GraphScope.entries.first()

    private fun points(count: Int) = (1..count).map {
        GraphNodeDisplay(id = "m$it", type = NodeType.entries.first(), scope = scope, label = "m$it", color = Color.Red)
    }
    private fun link(from: Int, to: Int) =
        GraphEdgeDisplay(source = "m$from", target = "m$to", relationship = "related_to", scope = scope, color = Color.Red, isDashed = false)

    @Test
    fun memoriesPushEachOtherApart() {
        val (a, b) = points(2)
        val simulation = ForceSimulation().apply { initializePositions(listOf(a, b), 800f, 600f) }
        a.x = 395f; a.y = 300f
        b.x = 405f; b.y = 300f
        simulation.tick(listOf(a, b), emptyList(), mapOf("m1" to a, "m2" to b))
        assertTrue(b.x - a.x > 10f, "they were 10 px apart and are ${b.x - a.x}")
    }

    /** The canvas draws nothing that lies outside, so a memory that was thrown out was in the count and not in the picture. */
    @Test
    fun aSettledPictureHoldsEveryMemory() {
        val hub = (2..101).map { link(1, it) }
        for ((count, links) in listOf(5 to emptyList(), 30 to emptyList(), 100 to emptyList(), 200 to emptyList(), 101 to hub)) repeat(5) {
            val points = points(count)
            val byId = points.associateBy { it.id }
            val simulation = ForceSimulation().apply { initializePositions(points, 800f, 600f) }
            while (simulation.tick(points, links, byId)) Unit
            val outside = points.filterNot { it.x in 0f..800f && it.y in 0f..600f }.map { "${it.id} at ${it.x}, ${it.y}" }
            assertEquals(emptyList(), outside, "$count memories with ${links.size} links")
        }
    }
}
