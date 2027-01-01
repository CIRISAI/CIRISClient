package ai.ciris.mobile.shared.models.capability

/**
 * WHAT THIS NODE CAN ACTUALLY DO, as the node declares it.
 *
 * The client is shipping UI ahead of the API: the CIRISPortal surfaces land here
 * while CIRISRegistry is still folding into CIRISServer, so on any node released
 * today most of them cannot be served. A screen that calls an endpoint the node
 * does not have is a broken screen; a screen that hides itself for the wrong
 * reason is worse, because the operator cannot tell a missing feature from a
 * missing permission.
 *
 * THREE STATES, NOT TWO. This is the same lesson as [ai.ciris.mobile.shared.models.ModeProbe]:
 * "I could not ask" is not "the answer is no". A node that declares nothing is
 * UNDECLARED, and the UI says the node has not told us — it does not silently
 * hide, and it does not optimistically show.
 *
 * NOT A SECURITY BOUNDARY, and nothing here may be load-bearing for
 * authorization. CIRISServer's TRUST_ROOT_CAPABILITY_GATE.md §5 puts it exactly:
 * "the server enforces the reality whether or not the client showed it (the
 * warning informs; the gate binds)." This is the informing half. If the client
 * is wrong in the permissive direction the server still refuses; if it is wrong
 * in the restrictive direction the operator sees a feature marked unavailable
 * that would have worked, which is why UNDECLARED is not the same as ABSENT.
 *
 * The declaration itself is CIRISServer#499.
 */
enum class CapabilityState {
    /** The node declared it holds this capability. Render the feature. */
    PRESENT,

    /** The node declared its capabilities and this was not among them. */
    ABSENT,

    /**
     * The node's declaration was READ, and carried no capability list — it
     * predates CIRISServer#499. Every node released today is here.
     *
     * Distinct from [ABSENT]: reading it as "the feature does not exist" would
     * hide surfaces a newer node will serve.
     */
    UNDECLARED,

    /**
     * THE NODE ANSWERED "I DO NOT KNOW". It emitted `capabilities: null` —
     * CIRISServer#499's shape for "could not read its own key record".
     *
     * The server draws this distinction deliberately and says why: "'no
     * capabilities' and 'could not determine' must not collapse into one
     * answer, or a client renders a transient directory error as a node with no
     * authority" (`src/conformance.rs`). My first parser matched only the array
     * form, so an explicit `null` read identically to a missing key and the UI
     * told a CURRENT node's operator that their node predates the declaration.
     *
     * Distinct from [UNREACHABLE], which is OUR side failing to ask, and from
     * [UNDECLARED], which is an older node that never had the field. Three
     * different remedies: retry or look at the node, check the network, upgrade.
     */
    UNDETERMINED,

    /**
     * WE COULD NOT ASK. The node was unreachable, slow, or answered something
     * unreadable.
     *
     * A separate state because the first version of this probe mapped transport
     * failure onto [UNDECLARED], and the UI then told the operator their node
     * predates capability declarations and should be upgraded — a FALSE VERSION
     * DIAGNOSIS from a dropped connection (Codex, PR #20). That is the
     * could-not-ask-versus-answered conflation this whole model exists to
     * prevent, committed inside the model's own probe.
     *
     * `LookupResult.Unavailable` keeps the same distinction one layer down, and
     * `ModeProbe.undetermined` keeps it for the node-vs-agent gate. Three
     * places, one rule: silence is not an answer.
     */
    UNREACHABLE;

    /** Only a positive declaration earns the full UI. */
    val isUsable: Boolean get() = this == PRESENT
}

/**
 * Capability ids the client asks about.
 *
 * Strings rather than an enum on the wire: the node is the authority on what it
 * confers, and a client that could not represent an unknown capability would
 * have to drop it. These constants are the ones this UI gates on.
 */
object Capability {
    /** Registry: look an agent build up by hash — registered, deprecated, revoked. */
    const val REGISTRY_LOOKUP = "registry:lookup"

    /** The two verbs a canonical node holds that registry work rides on. */
    const val INFRA_ATTEST = "infra:attest"
    const val INFRA_SERVE = "infra:serve"

    /**
     * Calls in rooms (CSD-134): a FEATURE, read from the conformance document's
     * `features` (CIRISServer 0.5.246), never from `capabilities`. Check it with
     * [NodeCapabilities.hasFeature].
     */
    const val CHAT_CALL = "chat:call"

    /**
     * Ringing and the opener's alert (CIRISServer 0.5.255): `alert` on the join,
     * `GET /v1/calls/events`, `GET /v1/calls/ringing` and decline. A FEATURE, as
     * [CHAT_CALL]. Without it the client offers no alert and holds no ring stream,
     * so it never promises a ring the node will not send.
     */
    const val CHAT_CALL_RING = "chat:call:ring"

    /**
     * Each device of a person rings and joins a call by itself, and `leg_down` carries
     * `member_linked` (the call protocol after CIRISServer 0.7.1, as the Server team stated
     * it from their code; not yet run against this client). A FEATURE, as [CHAT_CALL]. A
     * node without it behaves as 0.7.1 does, where a person's second device joining a call
     * is not something the node promises (CIRISServer#1019). The client reads this and
     * never a version string.
     */
    const val CHAT_CALL_DEVICES = "chat:call:devices"

    /**
     * The node forwards every route it does not serve to a folded AI assistant, streamed,
     * WebSockets included (CIRISServer 0.7.4; CIRISServer#1041). A FEATURE, as [CHAT_CALL]. The
     * app sends every route to the node, so on an install with an AI assistant a node without it
     * is refused ([ai.ciris.mobile.shared.platform.NodeRoutes.gate], which refuses a node without an
     * `edition` on every install); a node-only install needs no feature.
     */
    const val NODE_FORWARDS_AGENT_ROUTES = "node:forwards-agent-routes"

    /**
     * The node's Reset and Wipe also remove the AI assistant's files in its home: `.env` (the AI provider key and the
     * choices), `logs/`, and on Wipe `secrets/` and `owner_last_confirmed.json` (CIRISServer 0.7.6). A FEATURE, as
     * [CHAT_CALL], listed by every node that does it, with or without an AI assistant. Without it those stay, and the
     * Data screen says so before the act (CSD-039).
     */
    const val NODE_RESET_CLEARS_ASSISTANT_FILES = "node:reset-clears-assistant-files"

    /**
     * Start over and Erase everything (the node's reset and wipe) each sign the end of the owner's ownership of this
     * device before anything is cleared (CIRISServer 0.7.7). A FEATURE, as [CHAT_CALL]. With it the confirm's third
     * fact says so; without it nothing is signed, and the fact says that (CSD-039 section 1.1).
     */
    const val NODE_RESET_ENDS_OWNERSHIP = "node:reset-ends-ownership"

    /**
     * The node keeps a request to reach a person and carries on after the screen, the app or the device closes
     * (from CIRISServer 0.7.7; CIRISClient#646). A FEATURE, as [CHAT_CALL]. With it the app says
     * `connect_request: true` on the add and on the open, and reads where each stands. Without it nothing changes.
     */
    const val CONTACTS_CONNECT_REQUEST = "contacts:connect-request"

    /**
     * Removing a contact ends it: the node signs the withdrawals as this person, so the contact goes on all their devices,
     * and the other person's devices are told (from CIRISServer 0.7.7). A FEATURE, as [CHAT_CALL]. Without it a removal
     * takes the contact off that device's own list, with nothing signed and nothing sent. The confirm reads this before the act.
     */
    const val CONTACTS_REMOVE_ENDS_CONTACT = "contacts:remove-ends-contact"

    /**
     * `POST /v1/chat {"create": false}` says whether there is a chat with a person, and signs, sends and stores nothing
     * (from CIRISServer 0.7.8). A FEATURE, as [CHAT_CALL]. Never sent to a node without it: such a node does not
     * read the member, and would found the chat and invite. There the lists answer ([ai.ciris.mobile.shared.api.findInLists]).
     */
    const val CHAT_FIND = "chat:find"

    /**
     * A block that stops a person: `{"trust": "blocked", "refuse": true}` (from CIRISServer 0.7.9; CIRISClient#512, CSD-152).
     * A FEATURE, as [CHAT_CALL]. Without it `blocked` is a mark on this device, and the app says no more of it.
     */
    const val PEER_BLOCK = "peer:block"
    /** The device keeps notification settings and says what each ring, message and request does here (CSD-155). */
    const val SELF_NOTIFICATIONS = "self:notifications"

    /**
     * However many ask to be a contact (CSD-109 section 2.3): `GET /v1/contacts/requests?limit=` with the true numbers,
     * `POST` and `DELETE /v1/contacts/requests/ignore-all`, and `GET` and `PUT /v1/contacts/requests/settings`, always
     * together. A FEATURE, as [CHAT_CALL]. Without it the page reads the device's whole list and answers one at a time.
     */
    const val CONTACTS_REQUESTS_PAGED = "contacts:requests_paged"

    /**
     * The owner's own sign-ins: the list of them, removing one, and ending the others (CSD-154), always together. The one place this
     * word stands: it was agreed on 2026-12-26, before a server had it.
     */
    const val AUTH_OWN_SIGN_INS = "auth:own-sign-ins"

    /** The owner can end everybody's sign-ins to this device (from CIRISServer 0.7.10; CSD-154), and that alone. */
    const val AUTH_END_ALL_SESSIONS = "auth:end-all-sessions"

    /**
     * A moderator's flag holds a message back for its room, and each member can choose to see it (from CIRISServer 0.7.9;
     * CIRISClient#512, CSD-153). A FEATURE, as [CHAT_CALL]. It covers no report by a member, no appeal and none of `/v1/admin`.
     */
    const val ROOM_MODERATION = "room:moderation"
}

/**
 * A node's declared capabilities, or the absence of a declaration.
 *
 * @param declared null when the node said nothing — see [CapabilityState.UNDECLARED].
 */
data class NodeCapabilities(
    val declared: Set<String>?,
    /** True when the declaration could not be READ at all — see [CapabilityState.UNREACHABLE]. */
    val unreachable: Boolean = false,
    /** True when the node emitted `capabilities: null` — see [CapabilityState.UNDETERMINED]. */
    val undetermined: Boolean = false,
    /** The routes the node serves (`features`); null when it lists none, which every node before 0.5.246 is. */
    val features: Set<String>? = null,
    /** Which mesh the node is on, from the same document; see [NodeEdition]. */
    val edition: NodeEdition = NodeEdition.UNKNOWN,
) {
    /** A served route, present only when the node says so: no list, or an unknown node, is no. */
    fun hasFeature(id: String): Boolean = !unreachable && features?.contains(id) == true


    fun state(id: String): CapabilityState = when {
        unreachable -> CapabilityState.UNREACHABLE
        undetermined -> CapabilityState.UNDETERMINED
        declared == null -> CapabilityState.UNDECLARED
        id in declared -> CapabilityState.PRESENT
        else -> CapabilityState.ABSENT
    }

    fun has(id: String): Boolean = state(id).isUsable

    companion object {
        /** Read the document; it carried no capability list. Every node today. */
        val UNDECLARED = NodeCapabilities(null)

        /** Could not read the document. NOT the same as the node being old. */
        val UNREACHABLE = NodeCapabilities(null, unreachable = true)

        /** The node said `null`: it could not determine its own. Its answer, not ours. */
        val UNDETERMINED = NodeCapabilities(null, undetermined = true)
    }
}
