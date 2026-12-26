package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.models.capability.Capability
import ai.ciris.mobile.shared.models.capability.NodeCapabilities
import ai.ciris.mobile.shared.models.capability.NodeEdition

/**
 * ONE BASE: THE NODE'S READ API, FOR EVERY ROUTE (CIRISServer#1041; the owner's decision of
 * 2026-12-19).
 *
 * The app talks to the node and to nothing else. From CIRISServer 0.7.4 the node forwards every
 * route it does not serve itself to a folded AI assistant, streamed, WebSockets included, so the
 * assistant's own routes (its conversation, conditions, emergency stop and resume, setup, models)
 * reach it through the node too. Nothing is sent to the assistant's port, sign-in included.
 *
 * Why this exists: CIRISAgent's launcher (3.0.12 `desktop_launcher.py desktop_app_env`) sets both
 * `CIRIS_API_URL` and `CIRIS_NODE_URL` to the assistant's :8080. The app sent node routes there,
 * through the assistant's proxy, and the ring stream (SSE) never came through it: every RingWatcher
 * line on Windows and Linux desktops read
 * `ring stream dropped: Socket timeout … url=http://127.0.0.1:8080/v1/calls/events`.
 *
 * The rule, with no I/O: an address on the assistant's port ([ASSISTANT_PORT]) names the
 * assistant, whose node is on the same host at the read API's port ([NODE_READ_PORT]), so that
 * node is the base. Any other address is a node, and is the base as given. Every way a base enters
 * the client goes through [baseFor]: its constructor, `updateBaseUrl`, and `setLocalNodeUrl`.
 *
 * The launcher's long-term setting is `CIRIS_NODE_URL=http://127.0.0.1:4243`; `CIRIS_API_URL` is no
 * longer read for routes.
 */
object NodeRoutes {
    /** The AI assistant's API port (CIRISAgent). An address on it names the assistant. */
    const val ASSISTANT_PORT = 8080

    /** The node's read API port beside an assistant (CIRISAgent `NODE_FOLD_PORT`). */
    const val NODE_READ_PORT = 4243

    /** Tests move the two ports onto ones they can bind; nothing else does. */
    internal var assistantPort: Int = ASSISTANT_PORT
    internal var nodePort: Int = NODE_READ_PORT

    /**
     * The routes the app sends, held against the client by `NodeRoutesTableTest`: every one of them
     * reaches the node's base, the assistant's included, and none reaches the assistant's port.
     */
    val TABLE: List<String> = listOf(
        // The node's own: what the ruling names first.
        "/v1/calls/events",
        "/v1/calls/ringing",
        "/v1/chat/{room}/call",
        "/v1/chat/{room}/call/decline",
        "/v1/chat/{room}/messages",
        "/v1/contacts",
        "/v1/communities",
        "/v1/files/{id}",
        "/v1/self/oauth-link",
        // The node's own setup, about the node's owner: the assistant's route of this name is not
        // reached through the node (CIRISServer 0.7.5 `src/proxy.rs:351`). Whether the assistant is
        // set up is read from the folded health (`brainUnconfiguredFrom`, CIRISClient#605).
        "/v1/setup/status",
        // Sign-in: the node's, never through the assistant.
        "/v1/auth/oauth/providers",
        // The assistant's own, forwarded by the node (0.7.4).
        "/v1/agent/conditions",
        "/v1/system/llm/status",
        // The trust read with an assistant: its merged answer, which the node passes through (CIRISAgent 3.1). The
        // node's own `/v1/system/verify-status` answers for the node alone and cannot be forwarded (a loop).
        "/v1/agent/verify-status",
        // The AI assistant's own settings, which the node passes on (CIRISAgent 3.1). The node serves `/v1/config`
        // itself: this device's settings (CSD-023), never the assistant's. `CIRISApiClient.configPath` decides.
        "/v1/agent/config",
        "/v1/agent/config/{key}",
    )

    /** The base every route goes to for an address the app was given. See the type's doc. */
    fun baseFor(given: String): String {
        val trimmed = given.trim().trimEnd('/')
        val (scheme, host, port) = parts(trimmed) ?: return trimmed
        if (port != assistantPort) return trimmed
        return "$scheme://$host:$nodePort"
    }

    /**
     * The base for a desktop started with [env]: `CIRIS_NODE_URL`, else the node's default, as the node.
     * `CIRIS_API_URL` is not read for routes; the launcher keeps setting it for older clients.
     */
    fun baseFromEnv(env: (String) -> String?): String =
        baseFor(env("CIRIS_NODE_URL") ?: "http://127.0.0.1:$NODE_READ_PORT")

    /** True when [given] names the AI assistant: an install with one, whatever the node says. */
    fun namesAssistant(given: String): Boolean = parts(given.trim().trimEnd('/'))?.third == assistantPort

    /** scheme, host (an IPv6 literal keeps its brackets) and explicit port; null when there is no port. */
    private fun parts(url: String): Triple<String, String, Int>? {
        if (!url.contains("://")) return null
        val scheme = url.substringBefore("://")
        val authority = url.substringAfter("://").substringBefore('/')
        val (host, portText) = if (authority.startsWith("[")) {
            val close = authority.indexOf(']')
            if (close < 0) return null
            authority.substring(0, close + 1) to authority.substring(close + 1).removePrefix(":")
        } else {
            authority.substringBefore(':') to authority.substringAfter(':', "")
        }
        val port = portText.toIntOrNull() ?: return null
        return Triple(scheme, host, port)
    }

    /** What the app may do with the node it has. */
    enum class Gate {
        /** Go on: a node of the 0.6 line or later that, where there is an AI assistant, forwards its routes. */
        OPEN,
        /** Refuse: a node of the 0.5 line, or one beside an AI assistant that does not forward its routes. */
        NODE_TOO_OLD,
        /** An install with an AI assistant whose node's declaration could not be read: decide nothing yet. */
        NOT_READ,
    }

    /**
     * What the app needs of a node, read from `GET /v1/federation/conformance` and never from a version string: the
     * member `edition`, which every node since 0.6 sends ([servesOldEdition]), and on an install with an AI assistant
     * also [Capability.NODE_FORWARDS_AGENT_ROUTES] in `features`. A node-only install needs no feature. A node that
     * was not read is never refused.
     */
    fun gate(assistantInstalled: Boolean, caps: NodeCapabilities): Gate = when {
        servesOldEdition(caps) -> Gate.NODE_TOO_OLD
        !assistantInstalled -> Gate.OPEN
        caps.unreachable -> Gate.NOT_READ
        caps.hasFeature(Capability.NODE_FORWARDS_AGENT_ROUTES) -> Gate.OPEN
        else -> Gate.NODE_TOO_OLD
    }

    /**
     * A node of the 0.5 line, by its own answer: one without `edition`. "Not read yet", "could not be read" and a number
     * this app does not know are [NodeEdition.UNKNOWN], and not old. Asked of a device before the app is moved to it, too.
     */
    fun servesOldEdition(caps: NodeCapabilities): Boolean = caps.edition == NodeEdition.EDITION_1

    /** Why [gate] refuses, for the log. */
    fun refusal(caps: NodeCapabilities): String =
        if (servesOldEdition(caps)) "names no `edition`, so it is a node of the 0.5 line"
        else "does not name ${Capability.NODE_FORWARDS_AGENT_ROUTES} on an install with an AI assistant"
}
