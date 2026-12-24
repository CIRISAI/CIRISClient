package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.setup.ReadableScene
import ai.ciris.mobile.shared.ui.screens.setup.SetupCase
import ai.ciris.mobile.shared.viewmodels.GroupNode
import androidx.compose.runtime.Composable
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * A page drawn in English over a node on a real socket, tall enough that none of it is out of view: read, pressed and
 * typed into by its tags. What the node answers on another thread is waited for, never slept for.
 */
internal class PageOnNode(content: @Composable () -> Unit) : AutoCloseable {
    private val scene = ReadableScene(420, 6000) { FirstRunKit.Themed(content = content) }

    fun tags(): List<String> = FirstRunKit.registered.keys.toList().sorted()
    fun drawn(tag: String): Boolean = tag in FirstRunKit.registered
    /** What a state's root, or a line, says of itself. */
    fun text(tag: String): String? = FirstRunKit.registered[tag]?.text
    /** Every text drawn inside [tag], or on the whole page. */
    fun words(tag: String? = null): List<String> = scene.words(tag)
    /** What a state's block says, title first; the label every failure wears ("Something went wrong") left out. */
    fun said(tag: String): List<String> = words(tag).filterNot { it == english("mobile.state_error").uppercase() }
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

    fun type(tag: String, text: String) {
        until("a field $tag") { TestAutomation.hasInputSink(tag) }
        TestAutomation.requestTextInput(tag, text, clearFirst = true)
        scene.frames(6)
    }

    /** The sheet [prefix] with what its three facts say, in order. */
    fun facts(prefix: String): List<String> {
        until("the sheet $prefix") { drawn("sheet_$prefix") }
        return (1..3).map { words("${prefix}_fact_$it").last() }
    }

    fun confirm(prefix: String) = press("btn_${prefix}_confirm")

    /** The line [tag] says the sentence of [key]. */
    fun says(tag: String, key: String, params: Map<String, String> = emptyMap()) {
        until("$tag says something") { words(tag).isNotEmpty() }
        assertTrue(english(key, params) in words(tag), "$tag says ${words(tag)}")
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
