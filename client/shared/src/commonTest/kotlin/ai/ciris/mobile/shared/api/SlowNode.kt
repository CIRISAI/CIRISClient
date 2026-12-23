package ai.ciris.mobile.shared.api

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope

/**
 * A node that answers slowly, on virtual time, and counts what is open (CIRISClient#647). It holds one room and the
 * [people]; what an answer says is what was true when the request ARRIVED, however late the answer leaves, which is
 * the worst a real node may do.
 */
class SlowNode(scope: TestScope, var answersAfterMs: Long) {
    data class Asked(val atMs: Long, val method: String, val path: String, val bearer: String?)

    val people = mutableListOf("k-sam", "k-ann")
    val messages = mutableListOf("m-1")
    var failsWith: Int? = null
    /** The one path that is slow; every other answers in 100 ms. Null: every read is slow. */
    var slowOnly: String? = null
    /** The files of [ROOM], and those a moderator's notice holds. */
    val files = mutableListOf("f-1")
    val heldFiles = mutableSetOf<String>()
    /** The requests to a person this node keeps: who, and the stage it is at. A try starts it over, a cancel ends it. */
    val kept = mutableMapOf<String, String>()
    /** Who owns this device: nobody until it is claimed, nobody again after Start over. */
    var owner: String? = null
    /** A chat that never came to anything; the node lists it until it is left. */
    var unfinished: String? = null

    val asked = mutableListOf<Asked>()
    /** Requests the client let go of before they were answered. */
    val dropped = mutableListOf<Asked>()
    /** The most requests for one path that were ever open at once. */
    val worst = mutableMapOf<String, Int>()
    private val open = mutableMapOf<String, Int>()

    fun gets(path: String) = asked.filter { it.method == "GET" && it.path == path }
    fun openNow(path: String) = open["GET $path"] ?: 0

    val node = FakeSessionNode(StandardTestDispatcher(scope.testScheduler)) { hit ->
        val key = "${hit.method} ${hit.path}"
        val ask = Asked(scope.testScheduler.currentTime, hit.method, hit.path, hit.bearer)
        asked += ask
        open[key] = (open[key] ?: 0) + 1
        worst[key] = maxOf(worst[key] ?: 0, open.getValue(key))
        var answered = false
        try {
            val status = failsWith
            val reply = if (status != null && hit.method == "GET") FakeSessionNode.Reply(status, """{"error":"contacts.store_unavailable","detail":"busy"}""") else answer(hit)
            // A write is quick: what is slow is reading.
            delay(if (hit.method == "GET" && (slowOnly == null || slowOnly == hit.path)) answersAfterMs else 100)
            answered = true
            reply
        } finally {
            open[key] = open.getValue(key) - 1
            if (!answered) dropped += ask
        }
    }

    private fun answer(hit: FakeSessionNode.Hit): FakeSessionNode.Reply = FakeSessionNode.Reply(200, when {
        hit.path == KEPT -> kept.entries.joinToString(",", "{\"requests\":[", "],\"total\":${kept.size}}") { (who, stage) ->
            """{"request_id":"req-$who","key_id":"$who","direction":"out","stage":"$stage"}"""
        }
        hit.path.startsWith("$KEPT/") -> hit.path.removePrefix("$KEPT/req-").removeSuffix("/try").let { if (hit.method == "DELETE") kept.remove(it) else kept[it] = "preparing"; "{}" }
        hit.path == FILES && hit.method == "POST" -> { files += "f-${files.size + 1}"; """{"attestation_id":"${files.last()}"}""" }
        hit.path == FILES -> """{"community_id":"$ROOM","files":[${files.joinToString {
            """{"attestation_id":"$it","community_id":"$ROOM","name":"$it.txt"${if (it in heldFiles) ",\"unopened_reason\":\"withheld_by_moderation\"" else ""}}"""
        }}]}"""
        hit.path.endsWith("/flag") -> { heldFiles += itemOf(hit.path); "{}" }
        hit.path.endsWith("/reveal") -> { heldFiles -= itemOf(hit.path); "{}" }
        hit.method == "DELETE" && hit.path.startsWith("/v1/files/") -> { files -= hit.path.substringAfterLast('/'); "{}" }
        hit.path == "/v1/setup/claim-remote" -> { owner = "me"; "{}" }
        hit.path == "/v1/system/data/reset-account" -> { owner = null; "{}" }
        hit.path == OWNED -> """{"owner":${owner?.let { "\"$it\"" }},"nodes":[]}"""
        hit.path.endsWith("/leave") -> { unfinished = null; "{}" }
        hit.method == "DELETE" -> hit.path.substringAfterLast('/').let { people.remove(it); """{"key_id":"$it","contact":false,"withdrawn":[]}""" }
        hit.method == "POST" && hit.path.endsWith("/messages") -> { messages += "m-${messages.size + 1}"; """{"attestation_id":"${messages.last()}"}""" }
        hit.method == "PUT" -> "{}"
        hit.path == "/v1/contacts" -> """{"contacts":[${people.joinToString { """{"key_id":"$it"}""" }}],"total":${people.size}}"""
        hit.path == "/v1/communities" -> """{"communities":[${listOfNotNull(ROOM_JSON, unfinished?.let { """{"community_id":"$it","unfinished_chat":true}""" }).joinToString()}],"total":1}"""
        hit.path == "/v1/communities/$ROOM" -> ROOM_JSON
        hit.path.endsWith("/messages") -> """{"messages":[${messages.joinToString { """{"attestation_id":"$it","body":"hello"}""" }}],"total":${messages.size}}"""
        hit.path == "/v1/notes" -> """{"room":"chat:room:v1:self","notes":[]}"""
        else -> "{}"
    })

    /** The item of `…/items/{id}/flag` and `…/items/{id}/reveal`. */
    private fun itemOf(path: String) = path.substringBeforeLast('/').substringAfterLast('/')

    fun client(token: String? = "session-a") = CIRISApiClient(node.url, token, node.engine)

    companion object {
        const val ROOM = "room-1"
        const val FILES = "/v1/chat/$ROOM/files"
        const val OWNED = "/v1/setup/owned-nodes"
        const val KEPT = "/v1/contacts/connect-requests"
        private const val ROOM_JSON = """{"community_id":"$ROOM","name":"Allotment","member_count":3}"""
    }
}
