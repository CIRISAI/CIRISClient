package ai.ciris.mobile.shared.ui.primitives

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.scene.ComposeScenePointer
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.MainCoroutineDispatcher
import org.jetbrains.skia.Image
import javax.swing.SwingUtilities
import kotlin.coroutines.CoroutineContext
import androidx.compose.ui.ImageComposeScene as ComposeScene

/**
 * The thread a test draws a page on, and Main for its view models: Swing's, as in the desktop app. Compose announces every
 * change on that thread, whoever made it. A page that is drawn on another one now and then misses a change for good, and a
 * test that had nothing wrong fails: the recomposer throws away what is announced while it is still handing out earlier
 * changes (Compose 1.7.3, `Recomposer.recordComposerModifications`).
 */
internal object PageThread : MainCoroutineDispatcher() {
    override val immediate: MainCoroutineDispatcher = object : MainCoroutineDispatcher() {
        override val immediate: MainCoroutineDispatcher get() = this
        override fun isDispatchNeeded(context: CoroutineContext) = !SwingUtilities.isEventDispatchThread()
        override fun dispatch(context: CoroutineContext, block: Runnable) = SwingUtilities.invokeLater(block)
    }

    override fun dispatch(context: CoroutineContext, block: Runnable) = SwingUtilities.invokeLater(block)

    /** Does [block] there, after all that was sent there before it, and waits for it. */
    fun <T> run(block: () -> T): T {
        if (SwingUtilities.isEventDispatchThread()) return block()
        var done: Result<T>? = null
        SwingUtilities.invokeAndWait { done = runCatching(block) }
        return done!!.getOrThrow()
    }
}

/**
 * Compose's scene of the same name, made, drawn, pressed and closed on [PageThread]. A test takes this one and never
 * Compose's own (`client/tools/check_test_page_thread.py`).
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
internal class ImageComposeScene(
    width: Int,
    height: Int,
    density: Density = Density(1f),
    /** What the page's own work runs in. A test with a clock of its own gives its dispatcher here, and turns that clock in [PageThread.run]. */
    work: CoroutineContext = PageThread,
    content: @Composable () -> Unit = {},
) : AutoCloseable {
    private val scene = PageThread.run { ComposeScene(width, height, density, work, content) }

    fun setContent(content: @Composable () -> Unit) = PageThread.run { scene.setContent(content) }

    /** One frame, and what it set off: an effect of this frame has begun when this returns. */
    fun render(nanoTime: Long = 0): Image = PageThread.run { scene.render(nanoTime) }.also { PageThread.run {} }

    fun sendPointerEvent(eventType: PointerEventType, position: Offset, type: PointerType = PointerType.Mouse, scrollDelta: Offset = Offset.Zero) =
        PageThread.run { scene.sendPointerEvent(eventType, position, scrollDelta = scrollDelta, type = type) }

    fun sendPointerEvent(eventType: PointerEventType, pointers: List<ComposeScenePointer>) =
        PageThread.run { scene.sendPointerEvent(eventType, pointers) }

    fun sendKeyEvent(event: KeyEvent): Boolean = PageThread.run { scene.sendKeyEvent(event) }

    override fun close() = PageThread.run { scene.close() }
}
