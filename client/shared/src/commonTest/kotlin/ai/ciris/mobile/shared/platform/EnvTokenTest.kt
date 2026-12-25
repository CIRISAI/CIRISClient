package ai.ciris.mobile.shared.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The sign-in token goes only beside an address of CIRIS's own. The old rule asked the whole file: with CIRIS as the second
 * provider the token was written over the person's own key, and went to their provider with the next question.
 */
class EnvTokenTest {
    /** `$` and a digit: a replacement that is read as a pattern breaks on it. Failures name lines, never it. */
    private val token = "head.\$1pay\${2}load.sig"
    private val billing = TokenHandshake.GOOGLE_TOKEN_VAR
    private val ours = "https://llm01.ciris-services-1.ai/v1"
    private val oursToo = "https://llm01.ciris-services-eu-1.com/v1"
    private val theirs = "https://api.groq.com/openai/v1"

    private fun env(main: String, second: String?, q: String = "\"") = listOfNotNull(
        "# OPENAI_API_KEY=${q}an-old-one$q",
        "CIRIS_OPENAI_API_KEY=${q}another-name$q",
        "OPENAI_API_KEY=${q}main-key$q",
        "OPENAI_API_BASE=$q$main$q",
        "OPENAI_API_KEY_BACKUP=${q}kept$q",
        second?.let { "CIRIS_OPENAI_API_KEY_2=${q}second-key$q" },
        second?.let { "CIRIS_OPENAI_API_BASE_2=$q$it$q" },
        "$billing=${q}old$q",
        "OTHER=1",
    ).joinToString("\n")

    /** The names of the lines the token is in; everything else has to be as it was. */
    private fun tokenLines(before: String, also: List<String> = emptyList()): List<String> {
        val after = envWithSignInToken(before, token, billing, also).split('\n')
        val old = before.split('\n')
        val changed = after.filterIndexed { i, line -> line != old.getOrNull(i) }.filter { it.isNotEmpty() }
        assertTrue(changed.all { it.endsWith("=\"$token\"") }, "a line changed that holds no token, or the token is not whole")
        assertTrue(old.indices.all { after[it].substringBefore('=') == old[it].substringBefore('=') }, "a line moved")
        return changed.map { it.substringBefore('=') }
    }

    @Test
    fun eachKeyIsDecidedByItsOwnAddressHoweverItIsWritten() {
        for (q in listOf("\"", "'", "")) {
            assertEquals(listOf("CIRIS_OPENAI_API_KEY_2", billing), tokenLines(env(theirs, ours, q)), "their own first, CIRIS second, quote=[$q]")
            assertEquals(listOf("OPENAI_API_KEY", billing), tokenLines(env(ours, theirs, q)), "CIRIS first, their own second, quote=[$q]")
            assertEquals(listOf("OPENAI_API_KEY", "CIRIS_OPENAI_API_KEY_2", billing), tokenLines(env(ours, oursToo, q)), "both CIRIS's, quote=[$q]")
            assertEquals(listOf(billing), tokenLines(env(theirs, "https://openrouter.ai/api/v1", q)), "neither, quote=[$q]")
            assertEquals(listOf("OPENAI_API_KEY", billing), tokenLines(env(ours, null, q)), "CIRIS alone, quote=[$q]")
        }
    }

    /** A mention of CIRIS elsewhere in the file, or inside somebody else's address, is no address of CIRIS's. */
    @Test
    fun aTokenNeverStandsBesideAnAddressThatIsNotCirissOwn() {
        val someoneElses = listOf(
            "", "https://api.openai.com/v1", "https://example.com/llm01.ciris-services-1.ai/v1", "https://example.com/?to=$ours",
            "https://llm01.ciris-services-1.ai.example.com/v1", "https://llm01.ciris-services-1.ai@example.com/v1",
            "https://notllm01.ciris-services-1.ai/v1", "http://llm01.ciris-services-1.ai/v1", "https://example.com#$ours",
        )
        for (address in someoneElses) {
            assertEquals(listOf("CIRIS_OPENAI_API_KEY_2", billing), tokenLines(env(address, ours)), "main: $address")
            assertEquals(listOf("OPENAI_API_KEY", billing), tokenLines(env(ours, address)), "second: $address")
        }
        assertEquals(listOf(billing), tokenLines("OPENAI_API_KEY=k\n# OPENAI_API_BASE=\"$ours\"\n$billing=old"), "a comment sets nothing")
        assertEquals(listOf(billing), tokenLines("OPENAI_API_KEY=k\n$billing=old"), "without an address the key is OpenAI's")
        assertEquals(listOf(billing), tokenLines("OPENAI_API_BASE=$ours\nOPENAI_API_KEY=k\nOPENAI_API_BASE=$theirs\n$billing=old"), "the last line counts")
    }

    @Test
    fun theBillingLineIsAddedOnceAndTheOtherNameOnlyWhereItStands() {
        val bare = "OPENAI_API_KEY=k\nCIRIS_BILLING_APPLE_ID_TOKEN_OLD=x"
        val once = envWithSignInToken(bare, token, TokenHandshake.APPLE_TOKEN_VAR, listOf(billing))
        assertTrue(once.startsWith("$bare\n"))
        assertEquals(1, once.lines().count { it.startsWith("${TokenHandshake.APPLE_TOKEN_VAR}=") })
        assertFalse(once.lines().any { it.startsWith("$billing=") }, "not added where it wasn't")
        assertEquals(once, envWithSignInToken(once, token, TokenHandshake.APPLE_TOKEN_VAR, listOf(billing)), "a second time changes nothing")
        assertEquals(listOf(billing), tokenLines("$billing=old", also = listOf(billing)))
        assertEquals(token, TokenHandshake.billingTokenIn(once))
    }

    @Test
    fun aTokenThatWouldBreakItsLineIsRefusedAndNotRepeated() {
        for (bad in listOf("", "secret\"\nX=1", "secret one")) {
            val said = runCatching { envWithSignInToken("A=1", bad, billing) }.exceptionOrNull()
            assertTrue(said != null && "secret" !in said.message.orEmpty())
        }
    }
}
