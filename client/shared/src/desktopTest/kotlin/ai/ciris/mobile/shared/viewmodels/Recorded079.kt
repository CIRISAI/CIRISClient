package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.concurrent.CopyOnWriteArrayList

/**
 * What servers of 0.7.9 really answered, recorded by `testing/realnode/block_and_flag.py` on 2026-12-24 from the wheel of
 * de213a88 (`resources/recorded/`; ids, keys and names replaced). "me" founded Garden, where Ann and Bob are; Ann was
 * blocked and unblocked, and her message flagged. A test that needs another answer changes a member of one of these.
 */
internal object Recorded079 {
    const val ANN = "urn:ietf:params:oauth:ckt:sha-256:ann"
    const val BOB = "urn:ietf:params:oauth:ckt:sha-256:bob"
    /** Their keys in Garden: a private group has keys of its own. */
    const val MY_KEY = "urn:ietf:params:oauth:ckt:sha-256:garden-me"
    const val ANNS_KEY = "urn:ietf:params:oauth:ckt:sha-256:garden-ann"
    const val BOBS_KEY = "urn:ietf:params:oauth:ckt:sha-256:garden-bob"
    const val GARDEN = "group-garden"

    private val json = Json { ignoreUnknownKeys = true }
    private val answers = json.parseToJsonElement(
        Recorded079::class.java.getResource("/recorded/server-0.7.9-de213a88.json")!!.readText(),
    ).jsonObject.getValue("answers").jsonObject

    operator fun get(name: String): JsonObject = answers.getValue(name).jsonObject
    fun <T> of(name: String, what: KSerializer<T>): T = json.decodeFromJsonElement(what, get(name))
    fun <T> firstOf(name: String, list: String, what: KSerializer<T>): T = json.decodeFromJsonElement(what, get(name).getValue(list).jsonArray.first())
    fun JsonObject.with(vararg members: Pair<String, JsonElement>) = JsonObject(this + members)
}

/**
 * A server that says what the recorded one said about Ann, blocked or not. Without [hasList] it has no `GET /v1/self/blocked`,
 * as a server before 0.7.9: then each person is asked about by themselves.
 */
internal class RecordedServer079(@Volatile var annIsRefused: Boolean = false, private val hasList: Boolean = true) : AutoCloseable {
    val calls = CopyOnWriteArrayList<String>()
    /** Every read of who is blocked fails, as a store that can't be read does. */
    @Volatile var readsFail = false
    /** Says this for the list of the blocked instead of what was recorded. */
    @Volatile var listSays: JsonObject? = null
    private val before = CIRISApiClient.LOCAL_NODE_URL
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            val body = ex.requestBody.use { it.readBytes() }.decodeToString()
            val path = URLDecoder.decode(ex.requestURI.rawPath, "UTF-8")
            val call = "${ex.requestMethod} $path"
            calls += call
            val said = answer(call, body)
            val status = if (said != null) 200 else if (readsFail && ("peers/" in call || hasList && "self/blocked" in call)) 503 else 404
            val bytes = (said?.toString() ?: "").toByteArray()
            ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) }
            ex.close()
        }
        start()
    }
    val url = "http://127.0.0.1:${server.address.port}"
    init { CIRISApiClient.setLocalNodeUrl(url) }
    val client = CIRISApiClient(url, "tok")

    private fun answer(call: String, body: String): JsonObject? = when {
        call == "PUT /v1/federation/peers/${Recorded079.ANN}/trust" -> {
            annIsRefused = "\"refuse\"" in body
            Recorded079[if (annIsRefused) "block" else "unblock"]
        }
        !call.startsWith("GET ") -> null
        call == "GET /v1/self/blocked" && hasList && !readsFail -> listSays ?: Recorded079[if (annIsRefused) "blocked-one" else "blocked-after"]
        call == "GET /v1/federation/peers/${Recorded079.ANN}" && !readsFail -> Recorded079[if (annIsRefused) "peer-blocked" else "peer-before"]
        call == "GET /v1/federation/peers/${Recorded079.BOB}" && !readsFail -> JsonObject(
            mapOf("peer" to with(Recorded079) { this["peer-before"].getValue("peer").jsonObject.with("key_id" to JsonPrimitive(BOB)) }),
        )
        // The list as it was WHILE Ann was blocked: it names nobody as refused, because it holds no person.
        call == "GET /v1/federation/peers" -> Recorded079["peers-while-blocked"]
        call == "GET /v1/communities" -> Recorded079["communities"]
        call == "GET /v1/communities/${Recorded079.GARDEN}" -> Recorded079["group"]
        call == "GET /v1/chat/${Recorded079.GARDEN}/messages" -> Recorded079["messages-while-blocked"]
        call == "GET /v1/chat/${Recorded079.GARDEN}/flags" -> Recorded079["flags"]
        call == "GET /v1/self/invites" -> Recorded079["self-invites"]
        else -> null
    }

    override fun close() { CIRISApiClient.setLocalNodeUrl(before); server.stop(0) }
}
