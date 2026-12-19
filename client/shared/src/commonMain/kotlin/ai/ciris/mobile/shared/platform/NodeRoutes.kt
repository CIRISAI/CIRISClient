package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.models.ROLE_AGENT
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Which process serves a route: the node's read API, or the AI assistant (the agent). */
enum class Backend { NODE, AGENT }

/**
 * WHERE NODE ROUTES GO. ONE PLACE (CIRISServer#1041, the owner's ruling of 2026-12-19).
 *
 * The AI assistant has nothing to do with anything but its own matters. Calls, chat, rooms,
 * contacts, files, the call socket and the ring stream are the NODE's, and go to the node's
 * read API whatever the mode; only the assistant's conversation, conditions, emergency
 * stop/resume, setup and models go to the assistant.
 *
 * Why this exists: CIRISAgent's launcher (`desktop_launcher.py desktop_app_env`, 3.0.12) sets
 * BOTH `CIRIS_API_URL` and `CIRIS_NODE_URL` to the assistant's :8080, so the app's node base
 * was the assistant, and every node route went through its proxy to the node on :4243. The
 * ring stream (SSE) never came through that proxy: on Windows and Linux desktops every
 * RingWatcher line read `ring stream dropped: Socket timeout … url=http://127.0.0.1:8080/v1/calls/events`.
 *
 * The rule, with I/O injected so it is testable:
 *  - the address the app was given for the node answers `/v1/system/health` with
 *    `role: agent` (a node, even one with an assistant folded over it, keeps its own
 *    `fabric-node`), so it is the assistant's listener;
 *  - the assistant's own node is on the same host on [NODE_READ_PORT] (CIRISAgent's
 *    `node_proxy.py` forwards to exactly that port);
 *  - that node answers as a node.
 * Then node routes go to that node. Anything else changes nothing: a node is a node, an
 * address that does not answer yet is asked again, and an assistant whose node does not answer
 * on its host (an assistant on another machine, say) keeps its proxy rather than losing the
 * routes altogether.
 *
 * Long term the launcher names the node itself (`CIRIS_NODE_URL=http://127.0.0.1:4243`,
 * `CIRIS_API_URL=http://127.0.0.1:8080`); then the given address is already a node and this
 * does nothing.
 */
object NodeRoutes {
    /** The folded node's read API port on an assistant's host (CIRISAgent `NODE_FOLD_PORT`). */
    const val NODE_READ_PORT = 4243

    /**
     * Route prefixes by backend, held against the client by `NodeRoutesTableTest`: a route
     * under a NODE prefix built on the client's own base (the assistant, on an install with
     * one) fails that test. Longest prefix wins. A path under no prefix here is not judged.
     */
    val TABLE: List<Pair<String, Backend>> = listOf(
        // The node's: what the ruling names, and the node's own surface beside it.
        "/v1/calls" to Backend.NODE,
        "/v1/chat" to Backend.NODE,
        "/v1/communities" to Backend.NODE,
        "/v1/contacts" to Backend.NODE,
        "/v1/files" to Backend.NODE,
        "/v1/drive" to Backend.NODE,
        "/v1/families" to Backend.NODE,
        "/v1/federation" to Backend.NODE,
        "/v1/self" to Backend.NODE,
        "/v1/accord" to Backend.NODE,
        "/v1/identity" to Backend.NODE,
        "/v1/setup/owned-nodes" to Backend.NODE,
        "/v1/setup/claim-remote" to Backend.NODE,
        "/v1/setup/root" to Backend.NODE,
        // The assistant's: its conversation, conditions, emergency stop/resume, setup and models.
        "/v1/agent" to Backend.AGENT,
        "/v1/emergency" to Backend.AGENT,
        "/v1/setup" to Backend.AGENT,
        "/v1/system/llm" to Backend.AGENT,
        "/v1/memory" to Backend.AGENT,
        "/v1/telemetry" to Backend.AGENT,
        "/v1/my-data" to Backend.AGENT,
        "/v1/scheduler" to Backend.AGENT,
        "/v1/wa" to Backend.AGENT,
    )

    /** The backend [path] belongs to by [TABLE], or null when the table does not say. */
    fun backendOf(path: String): Backend? {
        val p = path.substringBefore('?')
        return TABLE
            .filter { (prefix, _) -> p == prefix || p.startsWith("$prefix/") }
            .maxByOrNull { it.first.length }
            ?.second
    }

    /** What was decided: the assistant's address, and its node. Null while nothing has moved. */
    data class Routed(val assistant: String, val node: String)

    private val _routed = MutableStateFlow<Routed?>(null)
    val routed: StateFlow<Routed?> = _routed.asStateFlow()

    /**
     * Where node routes go for a client given [base]: the assistant's node when [base] is the
     * assistant this decided about, else [base] itself (a node, a switched-to node elsewhere).
     */
    fun nodeFor(base: String): String {
        val r = _routed.value ?: return base
        return if (sameAddress(base, r.assistant)) r.node else base
    }

    /** The assistant at [assistantUrl]'s own node: same scheme and host, [NODE_READ_PORT]. */
    fun foldedNodeOf(assistantUrl: String): String {
        val trimmed = assistantUrl.trim().trimEnd('/')
        val scheme = trimmed.substringBefore("://", "http")
        val rest = trimmed.substringAfter("://")
        val authority = rest.substringBefore('/')
        val host = if (authority.startsWith("[")) {
            authority.substringBefore(']') + "]"
        } else {
            authority.substringBefore(':')
        }
        return "$scheme://$host:$NODE_READ_PORT"
    }

    /** Two spellings of one address: case, a trailing slash, and `localhost` against `127.0.0.1`. */
    fun sameAddress(a: String, b: String): Boolean = normal(a) == normal(b)

    private fun normal(u: String): String =
        u.trim().trimEnd('/').lowercase().replace("://localhost", "://127.0.0.1")

    /** What [resolve] found. */
    enum class Outcome {
        /** The given address did not answer: nothing learnt, ask again. */
        UNDECIDED,
        /** The given address is a node: node routes already go there. */
        IS_NODE,
        /** The given address is the assistant and its node does not answer (yet): ask again. */
        NODE_SILENT,
        /** The given address is the assistant; node routes now go to its node. */
        ROUTED,
    }

    /**
     * The rule, with no I/O in it. [givenRole] is `data.role` from the given address's
     * `/v1/system/health` (null: no answer); [nodeRole] the same from its host's
     * [NODE_READ_PORT] (null: no answer, or not asked).
     */
    fun decide(givenRole: String?, givenAnswered: Boolean, nodeAnswered: Boolean, nodeRole: String?): Outcome = when {
        !givenAnswered -> Outcome.UNDECIDED
        givenRole != ROLE_AGENT -> Outcome.IS_NODE
        !nodeAnswered || nodeRole == ROLE_AGENT -> Outcome.NODE_SILENT
        else -> Outcome.ROUTED
    }

    /**
     * Ask, decide, and on [Outcome.ROUTED] move node routes for [given] to its assistant's node,
     * including the client's local node ([ai.ciris.mobile.shared.api.CIRISApiClient.LOCAL_NODE_URL])
     * when that named the assistant. [health] returns `data.role` (which may be null) for an
     * address that answered, and throws for one that did not.
     */
    suspend fun resolve(
        given: String,
        health: suspend (String) -> String?,
        foldedOf: (String) -> String = ::foldedNodeOf,
    ): Outcome {
        val givenRead = runCatching { health(given) }
        val givenRole = givenRead.getOrNull()
        val node = foldedOf(given)
        val nodeRead = if (givenRead.isSuccess && givenRole == ROLE_AGENT) runCatching { health(node) } else null
        val outcome = decide(
            givenRole = givenRole,
            givenAnswered = givenRead.isSuccess,
            nodeAnswered = nodeRead?.isSuccess == true,
            nodeRole = nodeRead?.getOrNull(),
        )
        if (outcome == Outcome.ROUTED) route(given, node)
        return outcome
    }

    /** Send node routes for the assistant at [assistant] to [node]. */
    fun route(assistant: String, node: String) {
        val a = assistant.trim().trimEnd('/')
        val n = node.trim().trimEnd('/')
        if (_routed.value == Routed(a, n)) return
        PlatformLogger.i(TAG, "node routes for the assistant at $a go to its node at $n (CIRISServer#1041)")
        _routed.value = Routed(a, n)
        val api = ai.ciris.mobile.shared.api.CIRISApiClient
        if (sameAddress(api.LOCAL_NODE_URL, a)) {
            api.setLocalNodeUrl(n, explicit = api.localNodeUrlIsExplicit)
        }
    }

    /** Forget what was decided. Tests only. */
    fun reset() {
        _routed.value = null
    }

    private const val TAG = "NodeRoutes"
}
