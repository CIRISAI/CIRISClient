package ai.ciris.mobile.shared.models

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/** CSD-020: what a step of the adapters wizard sends, when it can be sent, and what in it is a secret. */
class AdapterFormTest {
    private fun field(name: String, type: String = "string", required: Boolean = false, filledIn: String? = null, sensitive: Boolean = false) =
        ConfigFieldData(name, name, type, required, filledIn, null, sensitive = sensitive)

    private fun step(vararg fields: ConfigFieldData, required: Boolean = false) = ConfigStepData("s", "input", "Step", null, required, fields.toList())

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
