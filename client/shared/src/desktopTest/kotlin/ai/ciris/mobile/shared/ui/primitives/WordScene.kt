package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.platform.SecureStorage
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.scene.ComposeSceneContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Surface
import kotlin.math.pow

/**
 * A drawn page whose words can be read. [FirstRunKit.registered] knows the tagged parts of a page only, and most of its
 * sentences carry no tag; this scene keeps what a screen reader is told, so a test can say which sentence is there.
 */
@OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
internal class WordScene(width: Int = 390, height: Int = 844, inFull: Boolean = false, content: @Composable () -> Unit) : AutoCloseable {
    private val owners = mutableListOf<SemanticsOwner>()
    // The page is laid out at its full size and drawn onto one pixel, unless a test looks at the picture ([contrast]).
    private val surface = if (inFull) Surface.makeRasterN32Premul(width, height) else Surface.makeRasterN32Premul(1, 1)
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

    /** The tag of the control the keyboard stands on; null where it stands on none that has one. */
    fun focused(): String? {
        fun find(node: SemanticsNode): String? =
            node.config.getOrNull(SemanticsProperties.TestTag)?.takeIf { node.config.getOrNull(SemanticsProperties.Focused) == true }
                ?: node.children.firstNotNullOfOrNull(::find)
        return owners.firstNotNullOfOrNull { find(it.unmergedRootSemanticsNode) }
    }

    /** What the page says inside [tag], or all over when it is null, from top to bottom. */
    fun words(tag: String? = null): List<String> = read(tag) { node -> node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty() }

    /** What a screen reader says of the glyphs inside [tag], or all over. */
    fun spoken(tag: String? = null): List<String> = read(tag) { node -> node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }

    /** A text of the page: its words as they were laid out, and where they stand. */
    class Laid(val text: TextLayoutResult, val place: Rect) {
        override fun toString() = "'${text.layoutInput.text}' at $place"

        /**
         * It lost its end, or its place has less height than it needs. (`hasVisualOverflow` is also true of a whole text that is
         * narrower than its room.) A text that left height unused got all it asked for: it is laid out anew for this question, and
         * at one width in a hundred an Urdu one then comes out a few pixels higher than the one that is drawn.
         */
        val cut: Boolean get() = text.didOverflowHeight &&
            (text.multiParagraph.didExceedMaxLines || text.size.height >= text.layoutInput.constraints.maxHeight)

        /** The words a line ends inside of, each with a bar where it is broken. For a language that has spaces between its words. */
        fun broken(): List<String> {
            fun Char.isPart() = !isWhitespace() && this !in "-–—/·:" && Character.UnicodeScript.of(code) !in NO_SPACES_IN
            val said = text.layoutInput.text.text
            return (0 until text.lineCount - 1).map { text.getLineEnd(it) }
                .filter { it in 1 until said.length && said[it - 1].isPart() && said[it].isPart() }
                .map { end -> said.substring(0, end).takeLastWhile { it.isPart() } + "|" + said.substring(end).takeWhile { it.isPart() } }
        }
    }

    /** The texts inside [tag], or all over, from top to bottom. */
    fun laid(tag: String? = null): List<Laid> = read(tag) { node ->
        val texts = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(texts)
        texts.map { Laid(it, node.boundsInRoot) }
    }

    /**
     * How far the words in [place] stand out from what they stand on, as WCAG counts it, read from the picture itself (of a
     * scene that is drawn in full): the ground is most of what is there, the words are what differs from it most.
     */
    fun contrast(place: Rect): Double = Bitmap().use { picture ->
        picture.allocN32Pixels(place.width.toInt(), place.height.toInt())
        check(surface.readPixels(picture, place.left.toInt(), place.top.toInt())) { "$place is not in the picture" }
        val colours = (0 until picture.height).flatMap { y -> (0 until picture.width).map { x -> picture.getColor(x, y) } }.groupingBy { it }.eachCount()
        val ground = light(colours.maxBy { it.value }.key)
        colours.keys.maxOf { (maxOf(light(it), ground) + 0.05) / (minOf(light(it), ground) + 0.05) }
    }

    /**
     * What is drawn in [place], from its first ink to its last: how much of each column of the picture is ink (of a scene
     * that is drawn in full). For the ORDER of what stands there: [laid] is made anew for a screen reader without the
     * page's direction, and says "482 915" of a number that is drawn "915 482".
     */
    fun ink(place: Rect): List<Int> = Bitmap().use { picture ->
        picture.allocN32Pixels(place.width.toInt(), place.height.toInt())
        check(surface.readPixels(picture, place.left.toInt(), place.top.toInt())) { "$place is not in the picture" }
        val ground = picture.getColor(0, 0)
        val columns = (0 until picture.width).map { x -> (0 until picture.height).count { y -> kotlin.math.abs(light(picture.getColor(x, y)) - light(ground)) > 0.3 } }
        columns.dropWhile { it == 0 }.dropLastWhile { it == 0 }
    }

    private fun light(colour: Int): Double {
        fun part(shift: Int) = ((colour shr shift and 0xFF) / 255.0).let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * part(16) + 0.7152 * part(8) + 0.0722 * part(0)
    }

    private fun <T> read(tag: String?, what: (SemanticsNode) -> List<T>): List<T> = buildList {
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
        /** Written without spaces between the words, or broken inside them by custom: a line may end anywhere. */
        val NO_SPACES = setOf("zh", "ja", "th", "my", "ko")

        /** Letters a line may end beside, in any language: one of them stands inside an Amharic word by mistake. */
        private val NO_SPACES_IN = setOf(
            Character.UnicodeScript.HANGUL, Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
        )

        /** The app's own words in [language], loaded the way the app loads them. */
        fun wordsIn(language: String): LocalizationManager =
            LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader()).also {
                runBlocking { it.initialize(); it.preloadLanguages(listOf(language)) }
                it.setTemporaryLanguage(language)
            }
    }
}
