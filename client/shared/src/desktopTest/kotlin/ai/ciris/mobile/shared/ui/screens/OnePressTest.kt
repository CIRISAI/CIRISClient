package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.AnnounceDecisionCard
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A row that is a button is one button. Where it had a second press inside the first, or a tick box with a press of its own,
 * a keyboard stopped twice on it, the second time with nothing to show for it, and a screen reader read two controls.
 */
class OnePressTest {
    /** What the keyboard stands on, press of Tab by press of Tab. */
    private fun stops(count: Int, content: @Composable () -> Unit): List<String?> =
        WordScene(390, 1600) { FirstRunKit.Themed(content = content) }.use { page ->
            page.frames()
            List(count) { page.key(Key.Tab); page.focused() }
        }

    @Test
    fun aKeyboardStopsOnceOnEachControlOfAnAdapter() {
        val rows = listOf("api_1", "mcp_2", "home_3").map { AdapterItem(it, "Name of $it", "API", "running", isHealthy = true) }
        val stops = stops(9) {
            AdaptersScreen(
                adapters = rows, isLoading = false, expandedAdapterIds = emptySet(), adapterDetails = emptyMap(), onReloadAdapter = {}, onAskRemove = {}, onRemoveAdapter = {},
                onToggleExpanded = {}, onEditConfig = {}, onAddAdapter = {}, onRefresh = {},
            )
        }
        assertEquals<List<String?>>(rows.flatMap { row -> listOf("expand", "reload", "remove").map { "btn_adapters_$it.${row.id}" } }, stops)
    }

    @Test
    fun aKeyboardStopsOnceOnARowWithATickBox() {
        val stops = stops(3) {
            Column {
                AnnounceDecisionCard(announce = true, onAnnounceChange = {}, traceOptIn = false, onTraceOptInChange = {})
                TextButton(onClick = {}, modifier = Modifier.testableWithHandler("btn_after") {}) { Text("after") }
            }
        }
        assertEquals<List<String?>>(listOf("toggle_announce_ownership", "toggle_trace_opt_in", "btn_after"), stops)
    }

    /**
     * Every page: no modifier has two presses, no surface with a press has a second one in its modifier, and no box, switch or
     * radio button in a row that is pressed has one of its own.
     */
    @Test
    fun noRowOfTheAppIsPressedTwice() {
        val twice = mutableListOf<String>()
        for (file in File("src/commonMain/kotlin").walkTopDown().filter { it.extension == "kt" }) {
            val text = file.readText()
            fun line(at: Int) = "${file.name}:${text.substring(0, at).count { it == '\n' } + 1}"
            for (press in PRESS.findAll(text)) {
                var at = text.skipCall(press.range.last + 1)
                while (true) {
                    val next = NEXT.matchAt(text, at) ?: break
                    if (next.groupValues[1] in PRESSES) twice += "${line(press.range.first)} is ${press.groupValues[1]} and ${next.groupValues[1]}"
                    at = text.skipCall(next.range.last + 1)
                }
            }
            for (surface in Regex("""(?<![\w.])(Surface|Card|ElevatedCard|OutlinedCard)\(""").findAll(text)) {
                val said = text.substring(surface.range.last + 1, text.skipBlock(surface.range.last + 1))
                if (Regex("""\bonClick\s*=""") in said && PRESS in said) twice += "${line(surface.range.first)} is a ${surface.groupValues[1]} with a press, and has one in its modifier"
            }
            for (container in Regex("""(?<![\w.])[A-Z]\w+\(""").findAll(text)) {
                val end = text.skipBlock(container.range.last + 1)
                val content = Regex("""[ \t]*\{""").matchAt(text, end) ?: continue
                if (PRESS.find(text.substring(container.range.last, end)) == null) continue
                val inside = text.substring(content.range.last + 1, text.skipBlock(content.range.last + 1))
                for (box in Regex("""(?<![\w.])(Switch|Checkbox|RadioButton|TriStateCheckbox)\(""").findAll(inside)) {
                    val said = inside.substring(box.range.last + 1, inside.skipBlock(box.range.last + 1))
                    val own = Regex("""\b(onCheckedChange|onClick)\s*=\s*(\w*)""").find(said)
                    if (own != null && own.groupValues[2] != "null") twice += "${line(container.range.first)} holds a ${box.groupValues[1]} with a press of its own"
                }
            }
        }
        assertEquals(emptyList(), twice)
    }

    /** The end of a call whose arguments, or whose lambda, start at [from]: after both of them where it has both. */
    private fun String.skipCall(from: Int): Int {
        val end = skipBlock(from + 1)
        if (this[from] != '(') return end
        val lambda = Regex("""[ \t]*\{""").matchAt(this, end) ?: return end
        return skipBlock(lambda.range.last + 1)
    }

    /** What follows the bracket that closes the block [from] is in; words in quotes and comments are none of it. */
    private fun String.skipBlock(from: Int): Int {
        var at = from
        var depth = 1
        var quoted = false
        while (depth > 0 && at < length) {
            val c = this[at]
            when {
                quoted -> if (c == '\\') at++ else if (c == '"') quoted = false
                c == '"' -> quoted = true
                startsWith("//", at) -> at = indexOf('\n', at).takeIf { it >= 0 } ?: length
                c in "({[" -> depth++
                c in ")}]" -> depth--
            }
            at++
        }
        return at
    }

    private companion object {
        val PRESSES = setOf("clickable", "testableClickable", "combinedClickable", "testableCombinedClickable", "selectable", "toggleable")
        val PRESS = Regex("""\.\s*(${PRESSES.joinToString("|")})\s*(?=[({])""")
        val NEXT = Regex("""(?:\s|//[^\n]*\n)*\.\s*(\w+)\s*(?=[({])""")
    }
}
