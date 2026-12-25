package ai.ciris.mobile.shared.ui.screens.graph

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.GraphMemoryViewModel
import ai.ciris.mobile.shared.viewmodels.PageWire
import ai.ciris.mobile.shared.viewmodels.PageWire.Companion.awaitThat
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.scene.ComposeScenePointer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The memory graph's four flat layouts (CSD-028) under a finger, on the page's own view model. Frames are drawn between
 * press and release, as on a device: each press and each move changes the picture, and the finger's act goes on.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalCoroutinesApi::class)
class FlatPictureTest {
    private val made = mutableListOf<ViewModel>()

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun tearDown() { stopViewModels(made); FirstRunKit.disarm(); Dispatchers.resetMain() }

    private inner class Picture(private val vm: GraphMemoryViewModel, private val scene: ImageComposeScene) {
        private var t = 0L
        val now get() = vm.displayState.value
        fun point(id: String) = now.nodes.first { it.id == id }
        fun at(id: String) = point(id).let { Offset(now.viewport.transformX(it.x), now.viewport.transformY(it.y)) }

        fun frames(n: Int) = repeat(n) { scene.render(t).close(); t += 16_000_000L }
        /** Whether the ground is seen there, with nothing drawn on it. */
        fun bare(at: Offset) = scene.render(t).use { it.toComposeImageBitmap().toPixelMap()[at.x.toInt(), at.y.toInt()] == GraphColors.Background }

        fun press(at: Offset) { scene.sendPointerEvent(PointerEventType.Press, at); frames(2) }
        fun release(at: Offset) { scene.sendPointerEvent(PointerEventType.Release, at); frames(3) }
        /** Ten moves of [step] with a finger that is down; where it is then. */
        fun move(from: Offset, step: Offset, movesInAFrame: Int = 1): Offset {
            var at = from
            repeat(10) { at += step; scene.sendPointerEvent(PointerEventType.Move, at); if (it % movesInAFrame == 0) frames(1) }
            frames(1)
            return at
        }
        fun fingers(type: PointerEventType, vararg at: Pair<Offset, Boolean>) {
            scene.sendPointerEvent(type, at.mapIndexed { n, (where, down) -> ComposeScenePointer(PointerId(n.toLong()), where, down, PointerType.Touch) })
            frames(1)
        }
    }

    /** A fresh picture of [memories] in each of [layouts], with its points at rest. */
    private fun inEach(memories: Int = 3, layouts: List<GraphLayout> = GraphLayout.entries - GraphLayout.CYLINDER, look: Picture.(String) -> Unit) {
        val nodes = (1..memories).joinToString(",") {
            """{"id":"m$it","type":"concept","scope":"local","attributes":{"content":"note"},"version":1,"updated_by":"system","updated_at":"2026-12-24T10:${it + 10}:00Z"}"""
        }
        val answer = 200 to """{"data":{"memories":[$nodes],"edges":[],"start_time":"a","end_time":"b","total":$memories,"buckets":null}}"""
        for (layout in layouts) PageWire { answer }.use { wire ->
            val vm = GraphMemoryViewModel(CIRISApiClient(wire.url, "tok")).also { made += it }
            vm.loadGraphData()
            runBlocking { awaitThat("the picture") { vm.displayState.value.nodes.size == memories } }
            vm.changeLayout(layout)
            vm.stopSimulation()
            ImageComposeScene(width = 800, height = 600, density = Density(1f), content = {
                val state by vm.displayState.collectAsState()
                GraphCanvas(state, vm::updateViewport, vm::selectNode, vm::startNodeDrag, vm::dragNode, vm::endNodeDrag)
            }).use { scene -> Picture(vm, scene).apply { frames(5); look(layout.name) } }
        }
    }

    private val ground = Offset(700f, 560f)

    @Test
    fun aTapOpensTheMemoryOfThePointAndLetsGoOfThePoint() = inEach { layout ->
        val finger = at("m2")
        press(finger); frames(6); release(finger)
        assertEquals("m2", now.selectedNodeId, layout)
        assertFalse(point("m2").fixed, "$layout: the point is still held")
        press(ground); release(ground)
        assertNull(now.selectedNodeId, layout)
    }

    /** Thirty points in 680 px lie over each other: the one that is seen under the finger is the one that was meant. */
    @Test
    fun aTapOpensThePointThatIsSeenThereAndNotItsNeighbour() = inEach(memories = 30, layouts = listOf(GraphLayout.HIERARCHY)) { layout ->
        for (id in listOf("m1", "m12", "m30")) {
            val seen = at(id) - Offset(point(id).radius - 4f, 0f)
            press(seen); release(seen)
            assertEquals(id, now.selectedNodeId, layout)
        }
        val beside = at("m1") - Offset(point("m1").radius + 20f, 0f)
        press(beside); release(beside)
        assertEquals("m1", now.selectedNodeId, "$layout: a finger that just missed it")
    }

    @Test
    fun thePictureFollowsTheFingerUntilItIsLifted() = inEach { layout ->
        for (movesInAFrame in 1..2) {
            val before = now.viewport
            press(ground)
            release(move(ground, Offset(-10f, -10f), movesInAFrame))
            val (x, y) = (before.offsetX - now.viewport.offsetX) to (before.offsetY - now.viewport.offsetY)
            assertTrue(x in 80f..100f && y in 80f..100f, "$layout: moved $x, $y of 100 px, with $movesInAFrame moves in a frame")
            assertNull(now.selectedNodeId, "$layout: a drag is no tap")
        }
    }

    @Test
    fun aPointFollowsTheFingerAndIsSeenToDoSo() = inEach { layout ->
        val (from, picture) = at("m2") to now.viewport
        press(from)
        val finger = move(from, Offset(0f, -10f))
        assertTrue(from.y - at("m2").y in 80f..100f, "$layout: the point went from $from to ${at("m2")}")
        assertTrue(point("m2").fixed, "$layout: nothing else moves it while it is held")
        assertTrue(bare(from) && !bare(at("m2")), "$layout: it is drawn where it was")
        release(finger)
        assertFalse(point("m2").fixed, layout)
        assertNull(now.selectedNodeId, "$layout: a drag is no tap")
        assertEquals(picture, now.viewport, "$layout: the picture stays")
    }

    /** In a full picture there is hardly a place where the first of two fingers meets no point. */
    @Test
    fun twoFingersAreForThePictureAlsoWhereTheFirstIsOnAPoint() = inEach { layout ->
        val (first, before) = at("m2") to point("m2").run { x to y }
        var second = first + Offset(60f, 0f)
        fingers(PointerEventType.Press, first to true)
        fingers(PointerEventType.Press, first to true, second to true)
        repeat(10) { second += Offset(6f, 0f); fingers(PointerEventType.Move, first to true, second to true) }
        fingers(PointerEventType.Release, first to true, second to false)
        fingers(PointerEventType.Release, first to false)
        assertTrue(now.viewport.scale in 1.2f..2.1f, "$layout: the fingers went from 60 to 120 px, the picture to ${now.viewport.scale}")
        assertEquals(before, point("m2").run { x to y }, "$layout: the point stays in its place")
        assertFalse(point("m2").fixed, layout)
    }
}
