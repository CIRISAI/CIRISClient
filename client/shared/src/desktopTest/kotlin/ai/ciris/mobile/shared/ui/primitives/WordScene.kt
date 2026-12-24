package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.platform.SecureStorage
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.scene.ComposeSceneContext
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Surface

/**
 * A drawn page whose words can be read. [FirstRunKit.registered] knows the tagged parts of a page only, and most of its
 * sentences carry no tag; this scene keeps what a screen reader is told, so a test can say which sentence is there.
 */
@OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
internal class WordScene(width: Int = 390, height: Int = 844, content: @Composable () -> Unit) : AutoCloseable {
    private val owners = mutableListOf<SemanticsOwner>()
    // The page is laid out at its full size and drawn onto one pixel: nobody looks at the picture.
    private val surface = Surface.makeRasterN32Premul(1, 1)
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
    private val scene = PageThread.run {
        CanvasLayersComposeScene(
            density = Density(1f),
            size = IntSize(width, height),
            coroutineContext = PageThread,
            composeSceneContext = object : ComposeSceneContext { override val platformContext: PlatformContext get() = platform },
        ).also { it.setContent(content) }
    }
    private var at = 0L

    /** Draw on, about 16 ms of the page's own clock a frame. */
    fun frames(n: Int = 20) = repeat(n) {
        PageThread.run {
            surface.canvas.clear(0)
            scene.render(surface.canvas.asComposeCanvas(), at)
        }
        at += 16_000_000L
    }

    /** Draw on until [ready], for what another thread answers. */
    fun until(what: String, ready: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000L
        while (!ready()) {
            check(System.nanoTime() < end) { "not in time: $what; words: ${words()}" }
            Thread.sleep(5)
            frames(1)
        }
        frames(5)
    }

    /** One key, pressed and let go. */
    fun key(key: Key, shift: Boolean = false) {
        for (type in listOf(KeyEventType.KeyDown, KeyEventType.KeyUp)) PageThread.run { scene.sendKeyEvent(KeyEvent(key, type, isShiftPressed = shift)) }
        frames(1)
    }

    /** What the page says inside [tag], or all over when it is null, from top to bottom. */
    fun words(tag: String? = null): List<String> = read(tag) { node -> node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty() }

    /** What a screen reader says of the glyphs inside [tag], or all over. */
    fun spoken(tag: String? = null): List<String> = read(tag) { node -> node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }

    private fun read(tag: String?, what: (SemanticsNode) -> List<String>): List<String> = buildList {
        fun walk(node: SemanticsNode, within: Boolean) {
            val here = within || node.config.getOrNull(SemanticsProperties.TestTag) == tag
            if (here) addAll(what(node))
            node.children.forEach { walk(it, here) }
        }
        owners.forEach { walk(it.unmergedRootSemanticsNode, within = tag == null) }
    }

    override fun close() {
        PageThread.run { scene.close() }
        surface.close()
    }

    companion object {
        /** The app's own words in [language], loaded the way the app loads them. */
        fun wordsIn(language: String): LocalizationManager =
            LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader()).also {
                runBlocking { it.initialize(); it.preloadLanguages(listOf(language)) }
                it.setTemporaryLanguage(language)
            }
    }
}
