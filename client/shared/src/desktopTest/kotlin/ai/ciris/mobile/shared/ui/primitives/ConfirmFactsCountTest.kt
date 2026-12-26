package ai.ciris.mobile.shared.ui.primitives

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * **EVERY CONFIRM NAMES THREE FACTS, IN EVERY BRANCH**, held here and no longer where the person presses. The sheet used
 * to throw on any other number: accepting an invitation nobody proved, removing a contact on every node since 0.6, and
 * choosing to see an item whose class has no word each had a branch with two.
 *
 * This reads the source of every `ConfirmSheet(` and proves the count of its `facts`: a `listOf(…)` of three, an
 * `if`/`else` or a `when` whose every arm is one, or a function in the same file whose body is one. Anything else
 * (`listOfNotNull`, `+`, `buildList`, a list handed in) is not provable, and fails: write the arms out.
 */
class ConfirmFactsCountTest {

    /** The sheets that may name two, each with why. Every other confirm keeps three. */
    private val mayNameTwo = mapOf(
        "StopSheet.kt" to "Stop everything: what is asked and what stays",
        "OneDevice.kt" to "a switch to another device: what it ends, only where it ends something, and what happens next",
        "ResetSheets.kt" to "the answer to a start over or an erase, after it was sent",
    )

    @Test
    fun everyConfirmNamesThreeFactsInEveryBranch() {
        val roots = listOf("commonMain", "desktopMain", "androidMain", "iosMain", "wasmJsMain").map { File("src/$it") }.filter { it.exists() }
        val wrong = mutableListOf<String>()
        var calls = 0
        for (file in roots.flatMap { r -> r.walkTopDown().filter { it.extension == "kt" }.toList() }) {
            val raw = file.readText()
            if ("ConfirmSheet(" !in raw) continue
            val found = FactCounts(raw).callers()
            calls += found.size
            for (c in found) {
                val allowed = if (file.name in mayNameTwo && c.allowTwo) setOf(2, 3) else setOf(3)
                if (c.counts == null || !allowed.containsAll(c.counts)) wrong += "${file.name}:${c.line} names ${c.counts ?: "a number that is not provable"}"
            }
        }
        assertTrue(calls >= 45, "the scan found only $calls confirms: it has gone blind")
        assertEquals(emptyList(), wrong)
    }

    @Test
    fun theScanSeesTheMistakesItWasWrittenFor() {
        fun counts(facts: String, more: String = "") = FactCounts("fun a() { ConfirmSheet(title = t(\"a (\"), facts = $facts, x = 1) }\n$more").callers().single().counts
        val f = "ConfirmFact(a(\"b, )\"), c)"
        assertEquals(setOf(3), counts("listOf($f, $f, $f)"))
        assertEquals(setOf(3), counts("listOf(from, $f, /* why, not */ $f,)"))
        // The three faults of 2026-12-23.
        assertEquals(setOf(2, 3), counts("if (ask.accept) listOf($f, $f) else listOf($f, $f, $f)"))
        assertEquals(setOf(2, 3), counts("if (!w(v.e())) {\n // two\n listOf($f, $f)\n } else listOf($f, $f, $f)"))
        assertEquals(null, counts("listOfNotNull(w(m)?.let { $f }, $f, $f)"))
        // What else is read, and what is not.
        assertEquals(setOf(2, 3), counts("when { a.isEmpty() -> listOf($f, $f)\n else -> listOf($f, $f, $f) }"))
        assertEquals(setOf(3), counts("overFacts(who = 1)", "private fun overFacts(who: Int): List<ConfirmFact> = listOf($f, $f, $f)"))
        assertEquals(setOf(2), counts("two()", "@Composable\nfun two(): List<ConfirmFact> = listOf($f, $f)"))
        assertEquals(null, counts("facts"))
        assertEquals(null, counts("listOf(*all)"))
        assertEquals(null, counts("listOf($f, $f) + more"))
        assertEquals(null, counts("if (a) listOf($f, $f, $f) else handed"))
    }
}

/** How many facts each `ConfirmSheet(` of one source file can be given. Text in, no compiler: see [ConfirmFactsCountTest]. */
private class FactCounts(raw: String) {
    class Caller(val line: Int, val counts: Set<Int>?, val allowTwo: Boolean)

    private val s = blank(raw)

    fun callers(): List<Caller> = Regex("""\bConfirmSheet\(""").findAll(s)
        .filterNot { Regex("""fun\s+$""").containsMatchIn(s.substring(0, it.range.first)) }
        .map { m ->
            val end = close(m.range.last)
            val args = split(m.range.last + 1, end)
            fun named(name: String) = args.firstNotNullOfOrNull { a -> Regex("""^\s*$name\s*=(?!=)""").find(a)?.let { a.substring(it.range.last + 1).trim() } }
            Caller(s.substring(0, m.range.first).count { it == '\n' } + 1, named("facts")?.let { counts(it, 0) }, named("allowTwoFacts") == "true")
        }.toList()

    /** Every number [e] can come to, or null when that is not provable. */
    private fun counts(e: String, depth: Int): Set<Int>? {
        if (depth > 4) return null
        val t = e.trim()
        val sub = FactText(t)
        if (t.startsWith("{") && sub.close(0) == t.length - 1) return counts(t.substring(1, t.length - 1), depth)
        if (t.startsWith("listOf(") && sub.close(6) == t.length - 1) {
            val items = sub.split(7, t.length - 1)
            return if (items.any { it.trim().startsWith("*") }) null else setOf(items.size)
        }
        if (Regex("""^if\s*\(""").containsMatchIn(t)) {
            val then = sub.close(t.indexOf('(')) + 1
            val at = sub.top("else", then) ?: return null
            return both(counts(t.substring(then, at), depth), counts(t.substring(at + 4), depth))
        }
        if (Regex("""^when\b""").containsMatchIn(t)) {
            val open = t.indexOf('{')
            if (open < 0 || sub.close(open) != t.length - 1) return null
            val body = FactText(t.substring(open + 1, t.length - 1))
            val arms = body.arms() ?: return null
            return arms.map { counts(it, depth) }.reduceOrNull(::both)
        }
        // A function of this file whose body is the list itself.
        val call = Regex("""^(\w+)\(""").find(t)?.takeIf { sub.close(it.range.last) == t.length - 1 } ?: return null
        val def = Regex("""\bfun\s+${call.groupValues[1]}\(""").find(s) ?: return null
        val after = close(def.range.last) + 1
        val eq = Regex("""^\s*:\s*List<ConfirmFact>\s*=""").find(s.substring(after)) ?: return null
        return counts(FactText(s.substring(after + eq.range.last + 1).trimStart()).expression(), depth + 1)
    }

    private fun both(a: Set<Int>?, b: Set<Int>?): Set<Int>? = if (a == null || b == null) null else a + b

    private fun close(i: Int) = FactText(s).close(i)
    private fun split(i: Int, j: Int) = FactText(s).split(i, j)

    private class FactText(val s: String) {
        /** Where the bracket at [i] closes. */
        fun close(i: Int): Int {
            var d = 0
            for (k in i until s.length) { if (s[k] in "([{") d++; if (s[k] in ")]}") { d--; if (d == 0) return k } }
            return -1
        }
        fun split(i: Int, j: Int): List<String> {
            val out = mutableListOf<String>(); var d = 0; var a = i
            for (k in i until j) { if (s[k] in "([{") d++; if (s[k] in ")]}") d--; if (s[k] == ',' && d == 0) { out += s.substring(a, k); a = k + 1 } }
            out += s.substring(a, j)
            return out.filter { it.isNotBlank() }
        }
        /** The word [w] outside every bracket, from [from]. */
        fun top(w: String, from: Int): Int? {
            var d = 0
            for (k in from until s.length) { if (s[k] in "([{") d++; if (s[k] in ")]}") d--; if (d == 0 && Regex("""\b$w\b""").matchesAt(s, k)) return k }
            return null
        }
        /** The right-hand sides of a `when`'s arms. */
        fun arms(): List<String>? {
            val starts = mutableListOf<Int>(); var d = 0
            for (k in s.indices) { if (s[k] in "([{") d++; if (s[k] in ")]}") d--; if (d == 0 && s.startsWith("->", k)) starts += k }
            if (starts.isEmpty()) return null
            return starts.map { FactText(s.substring(it + 2).trimStart()).expression() }
        }
        /** One call or one block, from the start: up to where its bracket closes. */
        fun expression(): String {
            val open = s.indexOfFirst { it in "([{" }
            return if (open < 0) s else s.substring(0, close(open) + 1)
        }
    }

    private companion object {
        /** Comments and the insides of strings blanked, so a bracket or a comma in words is not one in code. */
        fun blank(raw: String): String {
            val o = StringBuilder(raw)
            fun wipe(a: Int, b: Int) { for (k in a until b) if (o[k] != '\n') o[k] = ' ' }
            fun string(at: Int): Int {
                if (raw.startsWith("\"\"\"", at)) {
                    var j = raw.indexOf("\"\"\"", at + 3) + 3
                    while (j < raw.length && raw[j] == '"') j++
                    return j
                }
                var j = at + 1
                while (raw[j] != '"') {
                    if (raw[j] == '\\') j += 2
                    else if (raw.startsWith("\${", j)) {
                        var d = 0
                        do {
                            if (raw[j] == '"') { j = string(j); continue }
                            if (raw[j] == '{') d++
                            if (raw[j] == '}') d--
                            j++
                        } while (d > 0)
                    } else j++
                }
                return j + 1
            }
            val char = Regex("""'(\\u....|\\.|[^\\])'""")
            var i = 0
            while (i < raw.length) {
                i = when {
                    raw.startsWith("//", i) -> (raw.indexOf('\n', i).takeIf { it >= 0 } ?: raw.length).also { wipe(i, it) }
                    raw.startsWith("/*", i) -> (raw.indexOf("*/", i) + 2).also { wipe(i, it) }
                    raw[i] == '"' -> string(i).also { wipe(i + 1, it - 1) }
                    raw[i] == '\'' && char.matchesAt(raw, i) -> (i + char.matchAt(raw, i)!!.value.length).also { wipe(i, it) }
                    else -> i + 1
                }
            }
            return o.toString()
        }
    }
}
