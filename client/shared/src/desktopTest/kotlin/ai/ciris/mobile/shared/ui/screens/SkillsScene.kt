package ai.ciris.mobile.shared.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.scene.ComposeSceneContext
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineDispatcher
import org.jetbrains.skia.Surface
import java.awt.EventQueue
import kotlin.coroutines.CoroutineContext

/**
 * A page a test reads and presses as a person does: every word on it, tagged or not, and a finger. A tag says only what it
 * was handed, and a driver's click reaches a control that a finger on the same place does not.
 *
 * It is drawn on the UI thread, as in the app. Compose takes a page's changes up on one thread: of a page drawn on the test's
 * own, one that came meanwhile from the thread of an answer was sometimes dropped, and the page said "loading" for good.
 */
@OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
internal class SkillsScene(width: Int, height: Int, content: @Composable () -> Unit) : AutoCloseable {
    /** The page's own and one for each dialog, sheet and menu open over it. */
    private val owners = linkedSetOf<SemanticsOwner>()
    private val platform = object : PlatformContext by PlatformContext.Empty {
        override val windowInfo: WindowInfo = object : WindowInfo {
            override val isWindowFocused = true
            override val containerSize = IntSize(width, height)
        }
        override val semanticsOwnerListener: PlatformContext.SemanticsOwnerListener = object : PlatformContext.SemanticsOwnerListener {
            override fun onSemanticsOwnerAppended(semanticsOwner: SemanticsOwner) { owners += semanticsOwner }
            override fun onSemanticsOwnerRemoved(semanticsOwner: SemanticsOwner) { owners -= semanticsOwner }
            override fun onSemanticsChange(semanticsOwner: SemanticsOwner) = Unit
            override fun onLayoutChange(semanticsOwner: SemanticsOwner, semanticsNodeId: Int) = Unit
        }
    }
    // Laid out at its full size and drawn onto one pixel: nobody looks at the picture.
    private val surface = Surface.makeRasterN32Premul(1, 1)
    private val scene = onUiThread {
        CanvasLayersComposeScene(
            density = Density(1f),
            size = IntSize(width, height),
            coroutineContext = UiThread,
            composeSceneContext = object : ComposeSceneContext { override val platformContext: PlatformContext get() = platform },
        ).also { it.setContent(content) }
    }
    private var at = 0L

    private object UiThread : CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable) = EventQueue.invokeLater(block)
    }

    private fun <T> onUiThread(what: () -> T): T {
        if (EventQueue.isDispatchThread()) return what()
        var came: Result<T>? = null
        EventQueue.invokeAndWait { came = runCatching(what) }
        return came!!.getOrThrow()
    }

    /** Draws on, about 16 ms of the page's own clock a frame. */
    fun frames(n: Int) = onUiThread {
        repeat(n) {
            scene.render(surface.canvas.asComposeCanvas(), at)
            at += 16_000_000L
        }
    }

    private fun said(node: SemanticsNode): List<String> = buildList {
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { add(it.text) }
        node.config.getOrNull(SemanticsProperties.EditableText)?.let { add(it.text) }
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.let(::addAll)
    }

    private fun nodes(): List<SemanticsNode> = owners.flatMap { it.getAllSemanticsNodes(mergingEnabled = false) }

    /** How wide each thing that says [word] was laid out, on a page where nothing moves any more: 0 is one that nobody can see. */
    fun widthsOf(word: String): List<Int> = nodes().filter { word in said(it) }.map { it.size.width }

    /** Every word on the page now: drawn, held by a field, or said for a picture. */
    fun words(): List<String> = onUiThread { nodes().flatMap(::said).filter { it.isNotBlank() } }

    /** A finger down and up at a place. */
    fun tap(x: Float, y: Float) = onUiThread {
        for (type in listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release)) {
            scene.sendPointerEvent(type, Offset(x, y))
            frames(1)
        }
        frames(6)
    }

    /** A finger on the last thing that says [word]: of an entry and what lies under it, the entry. */
    fun tapOn(word: String) = onUiThread {
        val box = nodes().last { word in said(it) }.boundsInWindow
        tap(box.center.x, box.center.y)
    }

    override fun close() {
        onUiThread { scene.close() }
        surface.close()
    }
}
