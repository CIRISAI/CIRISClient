package ai.ciris.mobile.shared.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * CSD-023: a list or a dict value survives the text editor. The edit text is
 * the value's JSON, and the edit is written back as the same JSON type — never
 * as a string that happens to look like one (the node reads its values typed).
 */
class ConfigCompositeEditTest {

    private val list = Json.parseToJsonElement("""["a","b"]""") as JsonArray
    private val dict = Json.parseToJsonElement("""{"x":1,"y":true}""") as JsonObject

    private fun written(text: String, previous: JsonElement?) = (configEdit(text, previous) as ConfigEdit.Fits).value

    @Test
    fun anUnchangedListRoundTripsAsAList() {
        val written = written(configEditText(list), list)
        assertEquals(list, written, "saving an unchanged list must not stringify it")
        assertTrue(written is JsonArray)
    }

    @Test
    fun anUnchangedObjectRoundTripsAsAnObject() {
        val written = written(configEditText(dict), dict)
        assertEquals(dict, written)
        assertTrue(written is JsonObject)
    }

    @Test
    fun anEditedListIsParsedAsAList() {
        assertEquals(Json.parseToJsonElement("""["a","b","c"]"""), written("""["a", "b", "c"]""", list))
    }

    @Test
    fun aCompositeEditThatIsNotItsTypeIsNotSent() {
        for ((text, previous) in listOf("a, b, c" to list, "[a, b]" to list, "" to list, """{"x":1}""" to list, """["x"]""" to dict, "{x:1}" to dict)) {
            assertEquals(ConfigEdit.Wants(ConfigForm.LIST_OR_GROUP), configEdit(text, previous), "$text for $previous")
        }
    }

    @Test
    fun aValueKeepsTheTypeItHad() {
        assertEquals(JsonPrimitive(true), written(" TRUE ", JsonPrimitive(false)))
        assertEquals(JsonPrimitive(7L), written("7", JsonPrimitive(3)))
        assertEquals(JsonPrimitive(-7.5), written("-7.5", JsonPrimitive(0.5)))
        assertEquals(JsonPrimitive("seven"), written("seven", JsonPrimitive("six")))
        assertEquals(JsonPrimitive("7"), written("7", JsonPrimitive("6")), "a text stays a text")
        assertEquals("7", configEditText(JsonPrimitive(7)))
    }

    /** Such a text went out as text, and the device no longer found the number or the switch it reads there. */
    @Test
    fun aTextThatIsNotOfTheValuesTypeIsNotSent() {
        for (text in listOf("yes", "1", "")) assertEquals(ConfigEdit.Wants(ConfigForm.TRUE_OR_FALSE), configEdit(text, JsonPrimitive(true)), text)
        for (text in listOf("seven", "7.5", "7 Hz", "")) assertEquals(ConfigEdit.Wants(ConfigForm.WHOLE_NUMBER), configEdit(text, JsonPrimitive(3)), text)
        for (text in listOf("half", "NaN", "Infinity", "0,5", "")) assertEquals(ConfigEdit.Wants(ConfigForm.NUMBER), configEdit(text, JsonPrimitive(0.5)), text)
    }

    @Test
    fun aValueThatIsNothingIsADashAndNoWord() {
        assertEquals("—" to "", configDisplay(JsonNull) to configEditText(JsonNull))
    }
}
