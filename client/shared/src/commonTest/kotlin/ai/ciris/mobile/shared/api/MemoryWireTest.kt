package ai.ciris.mobile.shared.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A memory and a list of memories as the device sent them (CSD-027), with nothing filled in. */
class MemoryWireTest {
    private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    /** The page drew the time of the last change as the time it was made, and a confidence of 1.0 nobody had given. */
    @Test
    fun aMemoryTellsWhatWasSentAndNothingElse() {
        val bare = memoryNodeOf(json("""{"id":"m-1","type":"concept","scope":"local","attributes":{"content":"a note"},"updated_at":"2026-12-24T10:00:00Z"}"""))
        assertEquals("a note", bare.contentPreview)
        assertEquals("content: a note", bare.attributesJson)
        assertEquals("2026-12-24T10:00:00Z", bare.updatedAt)
        assertNull(bare.createdAt, "when it was changed is not when it was made")

        val told = memoryNodeOf(json(
            """{"id":"m-2","type":"concept","scope":"local","updated_at":null,"attributes":
               {"created_at":"2026-12-01T08:00:00+00:00","content":"a note","description":null,"confidence":0.5,"api_ref":"not for a page"}}"""
        ))
        assertEquals("content: a note\nconfidence: 0.5", told.attributesJson)
        assertEquals("2026-12-01T08:00:00Z", told.createdAt)
        assertNull(told.updatedAt)
    }

    /** CIRISClient#627: a device that left memories out says so, and one that says nothing is not guessed for. */
    @Test
    fun aListIsCutOnlyWhereTheDeviceSaysSo() {
        fun answer(rows: Int, truncated: String) = memoryListOf(json(
            """{"memories":[${(1..rows).joinToString(",") { """{"id":"m$it","type":"concept","scope":"local","attributes":{}}""" }}]$truncated}"""
        ))
        assertTrue(answer(2, ""","truncated":true""").cut)
        assertFalse(answer(2, ""","truncated":false""").cut)
        assertFalse(answer(2, "").cut)
        assertFalse(answer(2, ""","truncated":null""").cut)

        // Each scope is cut by itself, so only the newest of them all are a list without a hole.
        assertEquals(MEMORIES_DRAWN, answer(MEMORIES_DRAWN + 5, ""","truncated":true""").memories.size)
        assertEquals("m1", answer(MEMORIES_DRAWN + 5, ""","truncated":true""").memories.first().id)
        assertEquals(MEMORIES_DRAWN + 5, answer(MEMORIES_DRAWN + 5, "").memories.size, "a whole list is drawn whole")
    }
}
