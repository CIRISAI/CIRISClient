package ai.ciris.mobile.shared.models

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/** CSD-020: what a step of the adapters wizard sends, when it can be sent, and what in it is a secret. */
class AdapterFormTest {
    private fun field(name: String, type: String = "string", required: Boolean = false, filledIn: String? = null, sensitive: Boolean = false) =
        ConfigFieldData(name, name, type, required, filledIn, null, sensitive = sensitive)

    private fun step(vararg fields: ConfigFieldData, required: Boolean = false) = ConfigStepData("s", "input", "Step", null, required, fields.toList())

    private fun condition(json: String) = fieldCondition(Json.parseToJsonElement(json))

    /** Every value went as text, and the AI assistant takes the text "false" for a consent that was given. */
    @Test
    fun everyValueGoesInItsOwnKindAndABlankOneNotAtAll() {
        val step = step(
            field("host"), field("port", "integer", filledIn = "5432"), field("rate", "number"), field("day", "integer"),
            field("consent", "boolean", filledIn = "True"), field("tls", "boolean", filledIn = "True"), field("note"),
        )
        assertEquals(
            Json.parseToJsonElement("""{"host":"db","port":5432,"rate":0.5,"day":"Monday","consent":false,"tls":true}"""),
            formValues(step, mapOf("host" to "db", "rate" to " 0.5 ", "day" to "Monday", "consent" to "false", "note" to "  ")),
        )
    }

    @Test
    fun aFormGoesWhenItsRequiredFieldsAreFilled() {
        val step = step(field("host", required = true), field("consent", "boolean", required = true), field("note"))
        for ((typed, ready) in listOf(
            emptyMap<String, String>() to false,
            mapOf("host" to "db") to false,
            mapOf("host" to " ", "consent" to "true") to false,
            mapOf("host" to "db", "consent" to "false") to false,
            mapOf("host" to "db", "consent" to "true") to true,
        )) assertEquals(ready, formReady(step, typed), "$typed")
        assertEquals(true, formReady(step(field("host", required = true, filledIn = "db")), emptyMap()), "what the adapter filled in counts")
        assertEquals(false to true, step(field("a"), field("b"), required = true).let { formReady(it, emptyMap()) to formReady(it, mapOf("b" to "x")) })
        assertEquals(true to true, formReady(step(field("a")), emptyMap()) to formReady(step(required = true), emptyMap()))
    }

    /** `multiple: false` is sent for a step that says nothing as well: SQL's database is one, Home Assistant's features are several. */
    @Test
    fun oneOptionIsTakenOnlyWhereTheStepSaysSo() {
        fun select(multiple: Boolean, vararg fields: String) =
            ConfigStepData("s", "select", "Step", null, true, fields.map { field(it) }, multiple).takesOne
        assertEquals(listOf(true, false, false, false, false), listOf(select(false, "dialect"), select(false), select(false, "a", "b"), select(true, "buses"), select(true)))
    }

    /** The three forms the AI assistant has for a condition. What this app can't judge hides nothing. */
    @Test
    fun whatAFieldDependsOnIsReadInItsThreeForms() {
        assertEquals(FieldCondition("transport", listOf("sse", "http")), condition("""{"field":"transport","values":["sse","http"]}"""))
        assertEquals(FieldCondition("tls", listOf("true")), condition("""{"field":"tls","equals":true}"""))
        assertEquals(FieldCondition("port", listOf("0"), except = true), condition("""{"field":"port","not_equals":0}"""))
        for (unknown in listOf("""{"field":"port","above":5}""", """{"values":["a"]}""", """["port"]""", "null")) assertEquals(null, condition(unknown), unknown)
        assertEquals(null, fieldCondition(null))
    }

    /** An address and a port were asked, and sent, for a server that has neither. */
    @Test
    fun aFieldThatItsSwitchMakesPointlessIsNotAskedNotMissedAndNotSent() {
        val port = field("port", "integer", required = true, filledIn = "3000").copy(askedWhile = FieldCondition("transport", listOf("sse", "http")))
        val path = field("path").copy(askedWhile = FieldCondition("tls", listOf("false"), except = true))
        val step = step(field("tls", "boolean"), port, path)
        fun asked(typed: Map<String, String>, collected: Map<String, String>) = step.asked(typed, collected).map { it.name }
        assertEquals(listOf("tls"), asked(emptyMap(), mapOf("transport" to "stdio")))
        assertEquals(listOf("tls", "port", "path"), asked(mapOf("tls" to "true"), mapOf("transport" to "sse")))
        assertEquals(listOf("tls", "port"), asked(emptyMap(), emptyMap()), "nothing says how the server is reached")

        val typed = mapOf("port" to " ", "path" to "/x", "tls" to "true")
        assertEquals(false to true, formReady(step, typed, mapOf("transport" to "http")) to formReady(step, typed, mapOf("transport" to "stdio")))
        assertEquals(Json.parseToJsonElement("""{"tls":true,"path":"/x"}"""), formValues(step, typed, mapOf("transport" to "stdio")))
        assertEquals(Json.parseToJsonElement("""{"tls":false,"port":3000}"""), formValues(step, mapOf("path" to "/x"), mapOf("transport" to "sse")))
    }

    /** The moment a consent was given is the adapter's to write, and could be typed over. */
    @Test
    fun aFieldThatIsOnlyShownIsNeverSentAsTyped() {
        val step = step(field("given", "boolean"), field("at", required = true).copy(readOnly = true), field("by", filledIn = "you").copy(readOnly = true))
        val typed = mapOf("given" to "true", "at" to "1999-01-01", "by" to "me")
        assertEquals(listOf("true", "", "you"), step.fields.map { it.shown(typed) })
        assertEquals(true, formReady(step, typed), "nobody can fill it in")
        assertEquals(true, formReady(step(field("at").copy(readOnly = true), required = true), emptyMap()), "nor is the person held up by a step of such fields alone")
        assertEquals(Json.parseToJsonElement("""{"given":true,"by":"you"}"""), formValues(step, typed))
    }

    @Test
    fun aChoiceGoesInTheOrderItIsOffered() {
        val options = listOf("a", "b", "c").map { SelectOptionData(it, it, null) }
        assertEquals("a,c", selectionOf(options, setOf("c", "a", "gone"), required = true))
        assertEquals("skip" to "", selectionOf(options, emptySet(), required = false) to selectionOf(options, emptySet(), required = true))
        assertEquals("skip", selectionOf(emptyList(), emptySet(), required = false))
    }

    @Test
    fun aSecretIsOneByItsTypeByItsNameOrBecauseTheAdapterSaysSo() {
        val secret = listOf(field("gate", "password"), field("api_key"), field("bot_token", "textarea"), field("gate", sensitive = true), field("passphrase", "url"))
        val plain = listOf(field("host"), field("path"), field("keyboard"), field("max_tokens", "integer"), field("use_token", "boolean"), field("token_kind", "select"))
        assertEquals(secret.map { true } + plain.map { false }, (secret + plain).map { it.isSecret })
    }

    /** An adapter's own error can repeat the address it was given, with the password in it. */
    @Test
    fun anAdaptersOwnWordsAreShownWithoutTheSecretsThatWereSent() {
        val sent = mapOf("host" to "db", "password" to "p@ss word", "gate_code" to "4711", "api_key" to "", "port" to "5432")
        assertEquals(
            "db:5432 refused postgres://u:****@db (****), code ****",
            withoutSecrets("db:5432 refused postgres://u:p%40ss%20word@db (p@ss word), code 4711", sent, secretFields = setOf("gate_code")),
        )
        assertEquals("pw ****", withoutSecrets("pw abcd", mapOf("password" to "ab", "token" to "abcd"), emptySet()), "the longer one first")
    }
}
