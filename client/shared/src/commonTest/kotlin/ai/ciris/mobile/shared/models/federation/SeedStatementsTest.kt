package ai.ciris.mobile.shared.models.federation

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** A seed since the 0.6 server is the signed statements of a genesis, and nothing else of the file is sent (CSD-105). */
@OptIn(ExperimentalEncodingApi::class)
class SeedStatementsTest {
    private fun seed(raw: String): JsonObject = Json.parseToJsonElement(raw).jsonObject
    private fun hex(root: String, typ: String? = "ceg-genesis-bundle/2") = GenesisVoice.hex(GenesisVoice.of(root, typ))
    private fun root(vararg statements: String) = seedStatements(seed("""{"statements":[${statements.joinToString { "\"$it\"" }}]}"""))?.root

    @Test
    fun theRootIsTheOneItsVoicesName() {
        val row = hex("humanity-accord", typ = null)
        assertEquals("humanity-accord", root(row, hex("humanity-accord"), hex("humanity-accord")), "a row it names is no voice")
        assertNull(root(row), "a file of rows is no genesis")
        assertNull(root(hex("humanity-accord"), hex("another-accord")), "two roots are not one")
        assertNull(root(hex("")), "a voice without a root's name")

        // The shortest voice there is, as typed by the runs of the card's cases and of its draft flow.
        assertEquals("mesh-test", root("d28457a110746365672d67656e657369732d62756e646c652f32a05819a16d66616d696c795f6b65795f6964696d6573682d7465737440"))

        val old = Base64.encode(GenesisVoice.of("humanity-accord"))
        assertEquals("humanity-accord", seedStatements(seed("""{"statements_base64":["$old"]}"""))?.root, "the form of 0.6")
    }

    /** What a person pastes can be anything: no file may stop the page, and none is given a name it doesn't hold. */
    @Test
    fun brokenStatementsNameNoRoot() {
        val whole = GenesisVoice.of("humanity-accord")
        for (cut in whole.indices) assertNull(root(GenesisVoice.hex(whole.copyOf(cut))), "cut at $cut")
        assertNull(root("zz", "abc", "", "00"))
        assertNull(root(GenesisVoice.hex(ByteArray(4000) { 0x81.toByte() })), "lists in lists, without an end")
        assertNull(root(GenesisVoice.hex(GenesisVoice.head(4, 0x7FFFFFFF) + GenesisVoice.head(4, 1))), "a list longer than its file")
        assertNull(root(GenesisVoice.hex(GenesisVoice.head(2, -1L ushr 1))), "bytes beyond every length")
        assertNull(root(GenesisVoice.hex(byteArrayOf(0x9F.toByte(), 0xFF.toByte()))), "a list that names no length")
    }

    @Test
    fun aFileWithoutStatementsIsNoSeed() {
        assertNull(seedStatements(seed("""{"version":3,"family_key_id":"humanity-accord","attestations":[]}""")))
        assertNull(seedStatements(seed("""{"statements":[]}""")))
        assertNull(seedStatements(seed("""{"statements":"d284"}""")))
        assertNull(seedStatements(seed("""{"statements":["d284",7]}""")), "one that is no text would be left out without a word")
        assertNotNull(seedStatements(seed("""{"statements":["d284"]}""")))
    }

    @Test
    fun theStatementsAreSentAsTheyCameAndTheOldFormWhole() {
        val served = seed("""{"statements":["d284","A1"],"served_by":"n"}""")
        assertEquals("""{"statements":["d284","A1"]}""", trustRootImportBody(served, " ").toString())
        val both = seed("""{"statements_base64":["0oQ="],"statements":["d284"]}""")
        assertEquals(seed("""{"statements":["d284"],"statements_base64":["0oQ="]}"""), trustRootImportBody(both, null))
        // What a 0.5 node reads: the bundle, and where it came from.
        val old = seed("""{"version":3,"family_key_id":"humanity-accord"}""")
        assertEquals(seed("""{"bundle":{"version":3,"family_key_id":"humanity-accord"},"allegiance_from":"http://a"}"""), trustRootImportBody(old, " http://a "))
    }
}
