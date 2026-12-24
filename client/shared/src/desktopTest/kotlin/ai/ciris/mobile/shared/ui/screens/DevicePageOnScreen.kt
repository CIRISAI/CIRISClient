package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.testing.TestAutomationState
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import java.util.concurrent.ConcurrentHashMap
import javax.swing.SwingUtilities
import kotlin.coroutines.CoroutineContext
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The thread the pages of this kit are drawn on, and Main for their view models: Swing's, as in the desktop app. Compose
 * announces every change on that thread, whoever made it. A page that is drawn on another one now and then misses a change
 * for good, and a test that had nothing wrong fails: the recomposer throws away what is announced while it is still handing
 * out earlier changes (Compose 1.7.3, `Recomposer.recordComposerModifications`).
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
        var done: Result<T>? = null
        SwingUtilities.invokeAndWait { done = runCatching(block) }
        return done!!.getOrThrow()
    }
}

/**
 * A page of This device, drawn without a window by its own view model over a real socket, and read and pressed through
 * the tags a driver has. Answers land when they land, so a test waits for what it expects to see ([await]) and never for a
 * time. The page can be left and opened again with its view model kept, as in the app. The test sets Main to [PageThread].
 */
internal class DevicePageOnScreen(
    words: LocalizationManager = FirstRunKit.english,
    private val width: Int = 900,
    private val height: Int = 3600,
    /** How large the person set the text of their phone. */
    textScale: Float = 1f,
    content: @Composable () -> Unit,
) : AutoCloseable, ViewModelStoreOwner {
    data class Drawn(val x: Int, val y: Int, val w: Int, val h: Int, val text: String?)

    override val viewModelStore = ViewModelStore()
    private val drawn = ConcurrentHashMap<String, Drawn>()
    private val open = mutableStateOf(true)
    private val scene: ImageComposeScene
    private var clock = 0L

    init {
        TestAutomation.configure(
            onRegister = { tag, x, y, w, h, text -> drawn[tag] = Drawn(x, y, w, h, text) },
            onUnregister = { drawn.remove(it) },
            onSetScreen = {},
            onClear = { drawn.clear() },
            isEnabled = { true },
        )
        scene = PageThread.run {
            ImageComposeScene(width = width, height = height, density = Density(1f, textScale), coroutineContext = PageThread) {
                FirstRunKit.Themed {
                    CompositionLocalProvider(LocalLocalization provides words, LocalViewModelStoreOwner provides this@DevicePageOnScreen) {
                        if (open.value) content()
                    }
                }
            }
        }
        frames()
    }

    fun frames(n: Int = 5) = repeat(n) {
        PageThread.run { scene.render(clock).close() }
        clock += 100_000_000L
    }

    val tags: Set<String> get() = drawn.keys.toSet()

    operator fun contains(tag: String): Boolean = drawn.containsKey(tag)

    /** What [tag] says; null when nothing of that name is drawn. */
    operator fun get(tag: String): String? = drawn[tag]?.text

    /** What a person sees of [tag] without scrolling: its box, cut to the window and to what scrolls. */
    fun box(tag: String): Drawn = drawn[tag] ?: fail("$tag is not drawn: ${tags.sorted()}")

    fun inSight(tag: String): Boolean = drawn[tag]?.let { it.w > 0 && it.h > 0 } == true

    /** To the end of what scrolls, or of the container of that name, the way a driver does it. */
    fun scrollToEnd(of: String? = null) {
        val request = TestAutomationState.requestScroll("", "down", 100_000, of)
        await("the page is at its end") { TestAutomationState.scrollRequests.value != request }
    }

    fun canPress(tag: String): Boolean = drawn.containsKey(tag) && TestAutomation.hasClickHandler(tag)

    fun press(tag: String) {
        assertTrue(PageThread.run { TestAutomation.triggerClick(tag) }, "$tag can't be pressed; drawn: ${tags.sorted()}")
        frames()
    }

    fun type(tag: String, text: String) {
        assertTrue(TestAutomation.hasInputSink(tag), "$tag takes no text; drawn: ${tags.sorted()}")
        TestAutomation.requestTextInput(tag, text, clearFirst = true)
        frames()
    }

    fun await(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (true) {
            frames(2)
            if (condition()) return frames(2) // what was written in the same breath is drawn with it
            if (System.currentTimeMillis() > end) fail("timed out waiting for: $what; drawn: ${tags.sorted().map { "$it=${this[it]}" }}")
            Thread.sleep(10)
        }
    }

    /** The page is left; its view model lives on, as the app's does. */
    fun leave() = show(false)

    /** It opens again. */
    fun enter() = show(true)

    private fun show(now: Boolean) {
        PageThread.run { open.value = now }
        frames()
    }

    /** The pixels of the left [part] of [tag]'s box: what its label looks like. For a word that has no tag of its own. */
    fun picture(tag: String, part: Double = 1.0, lines: Int = Int.MAX_VALUE): List<Int> {
        val box = box(tag)
        val image = PageThread.run { scene.render(clock) }
        val bitmap = Bitmap()
        try {
            bitmap.allocN32Pixels(width, height)
            assertTrue(image.readPixels(bitmap, 0, 0))
            return (box.y until minOf(box.y + minOf(box.h, lines), height)).flatMap { y ->
                (box.x until minOf(box.x + (box.w * part).toInt(), width)).map { x -> bitmap.getColor(x, y) }
            }
        } finally {
            bitmap.close()
            image.close()
        }
    }

    override fun close() {
        PageThread.run {
            scene.close()
            viewModelStore.clear()
        }
        FirstRunKit.disarm()
    }

    companion object {
        /** Tells a word of the bundle from one that is written in the code. */
        val german: LocalizationManager by lazy {
            LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader()).also {
                runBlocking {
                    it.initialize()
                    it.preloadLanguages(listOf("de"))
                }
                it.setTemporaryLanguage("de")
            }
        }
    }
}
