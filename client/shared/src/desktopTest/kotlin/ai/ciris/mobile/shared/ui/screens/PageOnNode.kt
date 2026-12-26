package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.testing.TestAutomationState
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.setup.ReadableScene
import ai.ciris.mobile.shared.ui.screens.setup.SetupCase
import ai.ciris.mobile.shared.viewmodels.GroupNode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.TextLayoutResult
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * A page drawn over a node on a real socket: read, pressed and typed into by its tags. In English, and tall enough that none
 * of it is out of view, unless a test asks for another language or a real window. What the node answers on another thread is
 * waited for, never slept for.
 */
internal class PageOnNode(
    width: Int = 420,
    private val height: Int = 6000,
    language: LocalizationManager = FirstRunKit.english,
    content: @Composable () -> Unit,
) : AutoCloseable {
    private val scene = ReadableScene(width, height) {
        FirstRunKit.Themed { CompositionLocalProvider(LocalLocalization provides language, content = content) }
    }

    fun tags(): List<String> = FirstRunKit.registered.keys.toList().sorted()
    fun drawn(tag: String): Boolean = tag in FirstRunKit.registered
    /** What a state's root, or a line, says of itself. */
    fun text(tag: String): String? = FirstRunKit.registered[tag]?.text
    /** Every text drawn inside [tag], or on the whole page. */
    fun words(tag: String? = null): List<String> = scene.words(tag)
    /** What a state's block says, title first; the label every failure wears ("Something went wrong") left out. */
    fun said(tag: String): List<String> = words(tag).filterNot { it == english("mobile.state_error").uppercase() }
    /** How each text inside [tag] was set, and in how many lines. */
    fun set(tag: String): List<TextLayoutResult> = scene.layouts(tag)
    /** The texts inside [tag] that didn't fit and lost their end. (`hasVisualOverflow` is also true of a whole text that is narrower than its room.) */
    fun cut(tag: String): List<String> = set(tag).filter { it.didOverflowHeight }.map { it.layoutInput.text.text }
    /** All of [tag] is inside the window. */
    fun inView(tag: String): Boolean = FirstRunKit.registered[tag]?.let { it.h > 0 && it.y >= 0 && it.y + it.h <= height } ?: false
    /** Drawn, and it takes a press: a disabled control has no handler. */
    fun pressable(tag: String): Boolean = drawn(tag) && TestAutomation.hasClickHandler(tag)

    fun until(what: String, holds: () -> Boolean) {
        val end = System.nanoTime() + LIMIT_NS
        while (!holds()) {
            if (System.nanoTime() > end) fail("not in time: $what; drawn: ${tags().map { t -> text(t)?.let { "$t=$it" } ?: t }}")
            Thread.sleep(3)
            scene.frames(1)
        }
        scene.frames(3)
    }

    /** [node] was asked [call] [times], no less and no more; the count is in the message. */
    fun untilAsked(node: GroupNode, call: String, times: Int) {
        val end = System.nanoTime() + LIMIT_NS
        while (node.asked(call) < times && System.nanoTime() < end) { Thread.sleep(3); scene.frames(1) }
        scene.frames(3)
        val asked = node.asked(call)
        if (asked != times) fail("$call was asked $asked times, not $times; the node was asked: ${node.log.map { it.call }}")
    }

    /** [holds] in every frame of the next [ms]: what must stay, or must not come. */
    fun stays(what: String, ms: Long = 250, holds: () -> Boolean) {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end) {
            scene.frames(1)
            assertTrue(holds(), "$what; drawn: ${tags()}")
            Thread.sleep(3)
        }
    }

    /** Until the page asks [node] nothing more: every read it makes by itself has been answered and drawn. */
    fun settled(node: GroupNode) {
        var asked = -1
        var quiet = 0
        until("the page is done asking") {
            quiet = if (node.idle && node.log.size == asked) quiet + 1 else 0
            asked = node.log.size
            quiet >= 12
        }
    }

    fun press(tag: String) {
        until("$tag takes a press") { pressable(tag) }
        assertTrue(TestAutomation.triggerClick(tag), "$tag takes no press")
        scene.frames(3)
    }

    /** A press on [tag] that [node] answers before the page is drawn again: nothing in between is ever seen. */
    fun pressAnsweredAtOnce(tag: String, node: GroupNode) {
        until("$tag takes a press") { pressable(tag) }
        val before = node.log.size
        assertTrue(TestAutomation.triggerClick(tag), "$tag takes no press")
        val end = System.nanoTime() + LIMIT_NS
        var quiet = 0
        while (quiet < 40) {
            if (System.nanoTime() > end) fail("the node is not done answering")
            quiet = if (node.idle && node.log.size > before) quiet + 1 else 0
            Thread.sleep(3)
        }
        scene.frames(3)
    }

    /** Down to the end of the page. */
    fun scrollDown() {
        TestAutomationState.requestScroll("page", "down", 100_000)
        until("the page is scrolled") { TestAutomationState.scrollRequests.value == null }
    }

    /** [text] in the field [tag], and on only once the field has taken it: a press right behind it sends what was typed. */
    fun type(tag: String, text: String) {
        until("a field $tag") { TestAutomation.hasInputSink(tag) }
        TestAutomation.requestTextInput(tag, text, clearFirst = true)
        until("$tag takes what is typed") { TestAutomation.textInputRequests.value == null }
    }

    /** The sheet [prefix] with what its three facts say, in order. */
    fun facts(prefix: String): List<String> {
        until("the sheet $prefix") { drawn("sheet_$prefix") }
        return (1..3).map { words("${prefix}_fact_$it").last() }
    }

    /** What the three facts are said to be, in order. */
    fun labels(prefix: String): List<String> {
        until("the sheet $prefix") { drawn("sheet_$prefix") }
        return (1..3).map { words("${prefix}_fact_$it").first() }
    }

    fun confirm(prefix: String) = press("btn_${prefix}_confirm")

    /** The line [tag] comes to say the sentence of [key]; it can say less for as long as something is still being read. */
    fun says(tag: String, key: String, params: Map<String, String> = emptyMap()) {
        val sentence = english(key, params)
        until("$tag says \"$sentence\"") { sentence in words(tag) }
    }

    /** How often [key]'s sentence stands on the page. */
    fun times(key: String): Int = words().count { it == english(key) }

    fun state(tag: String, word: String) = until("$tag is $word") { text(tag) == word }

    override fun close() = scene.close()

    companion object {
        /** Far more than any of it takes: a busy machine is no failure. */
        private const val LIMIT_NS = 20_000_000_000L
        fun english(key: String, params: Map<String, String> = emptyMap()): String = SetupCase.english(key, params)
        fun assertFacts(expected: List<String>, page: PageOnNode, prefix: String) = assertEquals(expected, page.facts(prefix), "the facts of $prefix")
    }
}
