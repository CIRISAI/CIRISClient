package ai.ciris.mobile.shared.viewmodels

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * A node on a real socket with one group on it, in the words of the released server (0.7.8, `src/communities.rs` and
 * `src/membership_invites.rs`); with [edition] 1, a 0.5 node's. A test changes any answer while a page is open, holds it
 * back ([Says.until]) or lets the line break ([Says.cut]).
 */
internal class GroupNode(edition: Int = 2) : AutoCloseable {
    class Asked(val call: String, val body: String)

    class Says(
        val status: Int = 200,
        val body: String = "",
        /** Seconds of its `Retry-After`. */
        val retryAfter: Int? = null,
        /** The request arrived and no answer comes. */
        val cut: Boolean = false,
        /** The answer goes out once this is counted down. */
        val until: CountDownLatch? = null,
        /** What is different on the node by the time the answer goes out. */
        val then: () -> Unit = {},
    )

    val log: MutableList<Asked> = CopyOnWriteArrayList()
    private val open = AtomicInteger()

    /** Nothing is being answered right now. */
    val idle: Boolean get() = open.get() == 0
    private val answers = ConcurrentHashMap<String, Says>()
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "group-node").apply { isDaemon = true } }
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = pool
        createContext("/") { x -> runCatching { serve(x) } }
        start()
    }
    val url = "http://127.0.0.1:${server.address.port}"

    init {
        this["GET /v1/federation/conformance"] = Says(body = if (edition == 2) """{"edition":2}""" else "{}")
        this[CONTACTS] = Says(body = contacts("bo" to "Bo", "cy" to "Cy"))
        this[GROUP] = Says(body = group())
        this[ROOMS] = Says(body = rooms(group()))
        this[INVITES] = Says(body = """{"community_id":"$ID","invites":[]}""")
        this[INBOX] = Says(body = inbox())
        this[NOTES] = Says(body = notes())
        this[OWNER] = Says(body = """{"owner":"ada","nodes":[]}""")
        if (edition == 2) this[HELD] = Says(body = held()) else this[SEATS] = Says(body = """{"decisions":[]}""")
    }

    /** What the node says to [call] (`GET /v1/communities`, the query left out) from now on. */
    operator fun set(call: String, says: Says) { answers[call] = says }

    fun asked(call: String): Int = log.count { it.call == call }
    fun sent(call: String): List<String> = log.filter { it.call == call }.map { it.body }

    /** Every call that is no read, in order. */
    val writes: List<String> get() = log.map { it.call }.filter { !it.startsWith("GET ") }

    private fun serve(x: HttpExchange) {
        val body = x.requestBody.readBytes().decodeToString()
        val call = "${x.requestMethod} ${x.requestURI.path}"
        // Looked up as it is asked: an answer held back stays the one the node had then.
        val says = answers[call] ?: Says(404)
        open.incrementAndGet()
        log += Asked(call, body)
        try {
            says.until?.await(60, TimeUnit.SECONDS)
            says.then()
            if (says.cut) { x.close(); return }
            val bytes = says.body.toByteArray()
            x.responseHeaders.add("Content-Type", "application/json")
            says.retryAfter?.let { x.responseHeaders.add("Retry-After", it.toString()) }
            x.sendResponseHeaders(says.status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            if (bytes.isEmpty()) x.close() else x.responseBody.use { it.write(bytes) }
        } finally {
            open.decrementAndGet()
        }
    }

    override fun close() {
        server.stop(0)
        pool.shutdownNow()
    }

    companion object {
        /** A group's id: the hex of its record. */
        const val ID = "a1b2c3d4e5f60718"
        const val GROUP = "GET /v1/communities/$ID"
        const val ROOMS = "GET /v1/communities"
        const val CONTACTS = "GET /v1/contacts"
        const val INVITES = "GET /v1/communities/$ID/invites"
        /** The changes the node holds until enough members have signed (0.6 and later). */
        const val HELD = "GET /v1/chat/$ID/pending"
        /** The seats this person may decide (0.5). */
        const val SEATS = "GET /v1/self/decisions"
        const val INBOX = "GET /v1/self/invites"
        const val NOTES = "GET /v1/notes"
        /** Whose device this is. */
        const val OWNER = "GET /v1/setup/owned-nodes"
        const val FOUND = "POST /v1/communities"
        const val INVITE = "POST /v1/communities/$ID/invites"
        const val ADD = "POST /v1/communities/$ID/members"
        const val LEAVE = "POST /v1/communities/$ID/leave"
        fun remove(key: String) = "DELETE /v1/communities/$ID/members/$key"

        /** One member as the node lists them: their key in the room and, where it knows, the person behind it. */
        fun member(key: String, person: String? = null, name: String? = null, role: String = "member", me: Boolean = false, joined: String? = null) =
            """{"key_id":"$key","role":"$role","joined_at":${joined.json()},"is_me":$me${person?.let { ""","person":"$it","display_name":${name.json()}""" }.orEmpty()}}"""

        val ME = member("room-me", "ada", "Ada", role = "founder", me = true)
        val BO = member("room-bo", "bo", "Bo")
        /** Somebody whose person this device doesn't know. */
        val SOMEONE = member("room-someone-7f3a")

        /** `room_json`: the reader is `room-me`; [needs] is how many must sign a removal, null where none can be decided. */
        fun group(vararg members: String = arrayOf(ME, BO, SOMEONE), id: String = ID, name: String = "Allotment", needs: Int? = 2, tier: String = "community") =
            """{"community_id":"$id","name":"$name","display_name":"$name","label":null,"kind":"room","is_pair_room":false,"chat_with":null,
            "chat_ids":null,"state":null,"unfinished_chat":false,"tier":"$tier","cohort_scope":"community","private":true,
            "consensus_protocol":"majority","founded_at":"2026-12-01T10:00:00Z","member_count":${members.size},"max_people":null,
            "my_key_id":"room-me","my_role":"founder","members":[${members.joinToString(",")}],"roles":{},
            "duty_holders":{"moderate":["room-me"]},"removal":{"voices_needed":${needs ?: "null"},"floor":2,"counted_over":${members.size - 1}},"call":null}"""

        /** A 0.5 node's group: keys are persons, joined when they were seated, under the rule [rule]. */
        fun olderGroup(vararg members: String, rule: String = "founder_only", moderators: String = """"moderators":[]""") =
            """{"community_id":"$ID","name":"Allotment","kind":"room","tier":"community","consensus_protocol":"$rule",
            "founded_at":"2026-12-01T10:00:00Z","member_count":${members.size},"my_role":"founder","members":[${members.joinToString(",")}],$moderators}"""

        fun rooms(vararg groups: String) = """{"communities":[${groups.joinToString(",")}],"total":${groups.size}}"""
        fun contacts(vararg people: Pair<String, String>) =
            """{"contacts":[${people.joinToString(",") { (key, name) -> """{"key_id":"$key","contact":true,"display_name":"$name"}""" }}],"total":${people.size}}"""

        /** The changes the node holds: rows made by [heldRow]. */
        fun held(vararg rows: String) = """{"community_id":"$ID","pending":[${rows.joinToString(",")}],"waiting_on_you":${rows.size}}"""
        fun heldRow(row: String, leaf: String, member: String?, voices: List<String>, voiced: Boolean = false, mayVoice: Boolean = true) =
            """{"row":"$row","leaf":"$leaf","member":${member.json()},"voices":[${voices.joinToString(",") { "\"$it\"" }}],"voiced":$voiced,"may_voice":$mayVoice}"""

        /** The person's notes, and the rooms that hold them. */
        fun notes(vararg rooms: String) = """{"self_rooms":[${rooms.joinToString(",") { "\"$it\"" }}],"notes":[],"total":0}"""

        fun inbox(vararg invites: String) = """{"invitee_key_id":"ada","invites":[${invites.joinToString(",")}],"contact_requests":[]}"""

        /**
         * One invitation as 0.7.8 writes it for a private group, the kind this app founds: the key that invited is the inviter's in
         * that group and nobody's own. With [private] false it is a public group's, whose key is Bo's; with null a 0.5 node's
         * row, which doesn't say.
         */
        fun invitation(
            id: String, group: String, private: Boolean? = true, proven: Boolean? = true, claims: String? = null, expires: String? = "2026-12-31T10:00:00Z",
        ) =
            """{"proposal_id":"$id","group_kind":"community","group_id":"$id","group_name":"$group","is_pair_room":false,"chat_with":null,
            "claims_to_be":${claims.json()},"inviter_proven":$proven,"superseded":false${private?.let { ""","private":$it""" }.orEmpty()},"role":null,
            "proposer_key_id":"${if (private == true) "key-in-$id" else "bo"}","proposed_at":"2026-12-24T10:00:00Z","expires_at":${expires.json()}}"""

        /** A no with its reason id, as `refuse` writes one: [said] in `error`, for whoever looks into it. */
        fun no(status: Int, id: String, said: String = id, retryAfter: Int? = null) =
            Says(status, """{"error":"$said","reason_id":"$id"}""", retryAfter)

        /** The one no a leave is ever answered with: nothing of the group is held here for the person. */
        val NOT_IN_IT = no(404, "community.not_found", "no room $ID that you are a member of on this node")

        /** This device's session is not the owner's: what each read and write of an invitation is refused with. */
        val NOT_THE_OWNER = no(403, "auth.owner_gate.not_owner", "not the owner")

        /** What a leave came to: `left`; `left_here` where the others can't be told yet; `own_notes`, where nobody is left. */
        fun left(state: String = "left") =
            """{"community_id":"$ID","op":"leave","state":"$state","attestation_id":${if (state == "left") "\"aa\"" else "null"},"everywhere":${state != "left_here"},
            "message":"","waiting_on":${if (state == "left_here") "\"no route\"" else "null"}}"""
        val LEFT = left()
        fun removed(key: String) = """{"community_id":"$ID","op":"remove","key_id":"$key","attestation_id":"bb"}"""
        fun invited(key: String) =
            """{"state":"invited","proposal_id":"p-$key","group_kind":"community","group_id":"$ID","invitee_key_id":"$key","role":null,"expires_at":"2026-12-25T10:00:00Z"}"""

        private fun String?.json() = this?.let { "\"$it\"" } ?: "null"
    }
}
