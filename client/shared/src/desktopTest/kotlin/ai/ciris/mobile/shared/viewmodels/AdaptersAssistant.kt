package ai.ciris.mobile.shared.viewmodels

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.ConcurrentHashMap

/** An AI assistant's adapters, its connectors and the setup of one adapter, answered as version 3.1.1 does, on a [StubbedDevice]. */
internal class AdaptersAssistant : AutoCloseable {
    /** A step of the setup, as an adapter's manifest has it. [fields] is JSON. */
    data class Step(val type: String, val required: Boolean = false, val fields: String = "[]", val multiple: Boolean = false) {
        val asked: List<JsonObject> get() = Json.parseToJsonElement(fields).jsonArray.map { it.jsonObject }
    }

    val device = StubbedDevice()

    /** What a call is answered in place of what the AI assistant does, by its [name]. */
    val instead: MutableMap<String, Pair<Int, String>> = ConcurrentHashMap()

    /** Calls that are done, and whose answer is lost on the way. */
    val lost: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** The adapters that run, by id: the type, "_" and a number. */
    @Volatile var running = listOf("api_1", "discord_2")
    @Volatile var connectors = listOf("c1")

    /** What an open row is told, but for the adapter's id. */
    @Volatile var facts = """"services_registered":["tool"],"tools":[],"metrics":null"""

    @Volatile var steps = emptyList<Step>()
    @Volatile var at = 0
    @Volatile var status = "active"
    @Volatile var collected: Map<String, JsonElement> = emptyMap()
    @Volatile var found = """[{"id":"ha","label":"Home","metadata":{"url":"http://ha.local:8123"}}]"""
    @Volatile var options = """[{"id":"a","label":"Lights"},{"id":"b","label":"Doors","description":"Front and back"}]"""

    /** The code of a device sign-in was typed. */
    @Volatile var codeTyped = false

    init {
        device.says = { sent ->
            val name = name(sent)
            val own = instead[name]
            if (own == NO_ANSWER) null else (own ?: does(name, sent)).takeUnless { name in lost }
        }
    }

    fun sent(name: String): List<StubbedDevice.Sent> = device.sent { name(it) == name }

    /** The names of the calls that change something, in their order. */
    fun writes(): List<String> = device.sent { it.method != "GET" }.map { name(it) }

    /** What each step that was sent holds, in their order. */
    fun stepsSent(): List<JsonObject> = sent("step").map { Json.parseToJsonElement(it.body).jsonObject.getValue("step_data").jsonObject }

    /** The person signed in in the browser: the provider's page called the AI assistant back. */
    fun signsIn() {
        at++
    }

    /** [presses] with no answer in between, however quick this AI assistant is. */
    fun beforeAnAnswer(presses: () -> Unit) {
        device.keeps = { true }
        try {
            presses()
        } finally {
            device.keeps = { false }
        }
    }

    override fun close() = device.close()

    private fun name(sent: StubbedDevice.Sent): String {
        val parts = sent.path.split('/')
        return when (val last = parts.last()) {
            "adapters" -> "list"
            "loadable" -> "types"
            "start", "step", "complete", "reload" -> last
            "connectors" -> "connectors"
            "test" -> "connector_test"
            else -> when {
                "connectors" in parts -> "connector_remove"
                "configure" in parts -> "status"
                sent.method == "DELETE" -> "remove"
                sent.method == "POST" -> "load"
                else -> "detail"
            }
        }
    }

    private fun does(name: String, sent: StubbedDevice.Sent): Pair<Int, String> {
        val id = sent.path.split('/').let { if (name == "reload" || name == "connector_test") it[it.size - 2] else it.last() }
        return when (name) {
            "list" -> data("""{"adapters":[${running.joinToString(",") { adapter(it) }}],"total_count":${running.size},"running_count":${running.size}}""")
            "detail" -> if (id in running) data(adapter(id, ",$facts")) else 404 to """{"detail":"Adapter '$id' not found"}"""
            "reload" -> done(id)
            "remove" -> { running = running - id; done(id) }
            "types" -> data(TYPES)
            "load" -> { running = running + "${id}_9"; done("${id}_9") }
            "start" -> {
                val from = sent.query?.substringAfter("start_step_id=", "")
                at = steps.indexOfFirst { it.type == from }.coerceAtLeast(0)
                status = "active"
                collected = emptyMap()
                data(session())
            }
            "status" -> data(session())
            "step" -> step(Json.parseToJsonElement(sent.body).jsonObject.getValue("step_data").jsonObject)
            "complete" -> {
                status = "completed"
                running = running + "home_assistant_5"
                data("""{"success":true,"adapter_type":"home_assistant","message":"Configuration completed","persisted":true}""")
            }
            "connectors" -> data("""{"connectors":[${connectors.joinToString(",") { """{"connector_id":"$it","connector_type":"sql","connector_name":"Orders"}""" }}],"total":${connectors.size}}""")
            "connector_test" -> data("""{"connector_id":"$id","success":true,"message":"SQL connection test successful","latency_ms":3.0,"tested_at":"2026-12-24T07:00:00Z"}""")
            else -> { connectors = connectors - id; data("""{"connector_id":"$id"}""") }
        }
    }

    private fun data(json: String) = 200 to """{"data":$json}"""
    private fun done(id: String) = data("""{"success":true,"adapter_id":"$id","message":"done"}""")
    private fun adapter(id: String, more: String = "") = """{"adapter_id":"$id","adapter_type":"${id.substringBeforeLast('_')}","is_running":true$more}"""

    private fun session(): String {
        val step = steps.getOrNull(at)?.let { """{"step_id":"${it.type}","step_type":"${it.type}","title":"${it.type}","required":${it.required},"multiple":${it.multiple},"fields":${it.fields}}""" }
        return """{"session_id":"s1","adapter_type":"home_assistant","status":"$status","current_step_index":$at,"total_steps":${steps.size},"current_step":$step,"collected_config":${JsonObject(collected)}}"""
    }

    private fun answer(success: Boolean, more: String) = data("""{"step_id":"x","success":$success,$more}""")

    private fun forward(gives: Map<String, JsonElement> = emptyMap(), says: String = "{}"): Pair<Int, String> {
        collected = collected + gives
        at++
        return answer(true, """"data":$says,"next_step_index":$at""")
    }

    private fun step(sent: JsonObject): Pair<Int, String> {
        val step = steps.getOrNull(at) ?: return answer(false, """"error":"No more steps"""")
        fun given(name: String) = (sent[name] as? JsonPrimitive)?.contentOrNull
        return when (step.type) {
            "discovery" -> (given("selected_url") ?: given("manual_url"))?.let { forward(mapOf("base_url" to JsonPrimitive(it))) }
                ?: answer(true, """"data":{"discovered_items":$found}""")
            // A choice is kept under the step's own name, and in the field the step names.
            "select" -> given("selection")?.let { chosen -> forward((listOf(step.type) + step.asked.map { it.getValue("name").jsonPrimitive.content }).associateWith { JsonPrimitive(chosen) }) }
                ?: answer(true, """"data":{"options":$options}""")
            "oauth" -> answer(true, """"data":{"oauth_url":"https://sign-in.test/?state=s"},"awaiting_callback":true""")
            "device_auth" -> when {
                given("poll") == "true" -> if (codeTyped) forward(says = """{"status":"complete"}""") else answer(true, """"data":{"status":"pending"}""")
                given("portal_url") == null -> answer(false, """"error":"No portal_url provided"""")
                else -> answer(true, """"data":{"verification_uri":"https://portal.test/device","user_code":"WXYZ-1234","expires_in":900,"interval":1}""")
            }
            else -> {
                val wanted = step.asked.filter { (it["required"] as? JsonPrimitive)?.content == "true" }
                val missing = wanted.map { it.getValue("name").jsonPrimitive.content }.filter { given(it) in setOf(null, "", "false", "0") }
                if (missing.isEmpty()) forward(sent) else answer(false, """"error":"Missing required fields: $missing"""")
            }
        }
    }

    companion object {
        /** The connection ends without an answer, and nothing was done. */
        val NO_ANSWER = 0 to ""

        /** An act, or a `complete`, that says itself that it was not done. */
        fun didNot(message: String) = 200 to """{"data":{"success":false,"adapter_id":"x","adapter_type":"x","message":"$message"}}"""

        /** A step that was not taken. */
        fun notTaken(error: String) = 200 to """{"data":{"step_id":"x","success":false,"error":"$error"}}"""

        private const val TYPES = """{"adapters":[
            {"adapter_type":"home_assistant","name":"Home Assistant","description":"Your home","requires_configuration":true,"step_count":3,"missing_dependencies":[]},
            {"adapter_type":"weather","name":"Weather","description":"The weather","requires_configuration":false,"missing_dependencies":[]},
            {"adapter_type":"radio","name":"Radio","description":"A radio","requires_configuration":false,"missing_dependencies":["rtl_sdr"]}],"total_count":3}"""
    }
}
