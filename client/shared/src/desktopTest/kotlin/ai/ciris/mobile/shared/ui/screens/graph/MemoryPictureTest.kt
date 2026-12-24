package ai.ciris.mobile.shared.ui.screens.graph

import ai.ciris.api.models.GraphScope
import ai.ciris.api.models.NodeType
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The memory graph (CSD-028): a point is opened where it is drawn, and a picture that settles is seen settling. */
@OptIn(ExperimentalComposeUiApi::class)
class MemoryPictureTest {

    @BeforeTest fun setUp() = FirstRunKit.arm()
    @AfterTest fun tearDown() = FirstRunKit.disarm()

    private fun point(id: String, x: Float = 0f, y: Float = 0f) =
        GraphNodeDisplay(id = id, type = NodeType.entries.first(), scope = GraphScope.entries.first(), label = id, color = Color.Red, x = x, y = y)

    @Test
    fun aTapAfterASidewaysDragOpensThePointThatIsDrawnThere() {
        val picked = mutableListOf<String?>()
        val picture = GraphDisplayState(nodes = listOf(point("m1")), dataVersion = 1)
        val layout = CylinderLayout()
        ImageComposeScene(width = 700, height = 700, density = Density(1f), content = {
            FirstRunKit.Themed { CylinderCanvas(picture, layout, onNodeSelected = { picked += it }, onLayoutApplied = {}, autoRotate = false) }
        }).use { scene ->
            var t = 0L
            fun frames(n: Int) = repeat(n) { _ -> scene.render(t).close(); t += 16_000_000L; Thread.sleep(4) }
            fun box() = FirstRunKit.registered["btn_graph_memory_select.m1"]
            fun centre() = assertNotNull(box(), "the point is drawn; have ${FirstRunKit.registered.keys}").let { Offset(it.x + it.w / 2f, it.y + it.h / 2f) }
            fun tap(at: Offset) { scene.sendPointerEvent(PointerEventType.Press, at); scene.sendPointerEvent(PointerEventType.Release, at); frames(30) }
            var n = 0
            while (box() == null) { check(n++ < 200) { "no picture; have ${FirstRunKit.registered.keys}" }; frames(2) }

            val before = centre()
            tap(before)
            assertEquals(listOf<String?>("m1"), picked, "where it was drawn at first")

            // Drag the picture 200 px to the right, along its lower edge, and let it come to rest.
            var at = Offset(200f, 660f)
            scene.sendPointerEvent(PointerEventType.Press, at); frames(2)
            repeat(20) { at = Offset(at.x + 10f, at.y); scene.sendPointerEvent(PointerEventType.Move, at); frames(1) }
            scene.sendPointerEvent(PointerEventType.Release, at)
            var last = centre(); var still = 0
            while (still < 20) { frames(2); val now = centre(); still = if (abs(now.x - last.x) < 0.5f) still + 1 else 0; last = now }
            assertTrue(last.x - before.x > 120f, "the drag moved the point: $before to $last")

            tap(last)
            assertEquals(listOf<String?>("m1", "m1"), picked, "where it is drawn now")
        }
    }

    @Test
    fun everyStepOfASettlingPictureIsNews() {
        val points = listOf(point("a", 100f, 100f), point("b", 104f, 100f))
        val shown = MutableStateFlow(GraphDisplayState(nodes = points, layout = GraphLayout.FORCE))
        val seen = mutableListOf<Float>()
        val job: Job = CoroutineScope(Dispatchers.Unconfined).launch { shown.collect { s -> seen += s.nodes.first().x } }
        repeat(3) { points.first().x += 5f; shown.value = shown.value.moved() }
        job.cancel()
        assertEquals(listOf(100f, 105f, 110f, 115f), seen, "the points are the same objects, moved in place")
    }
}
