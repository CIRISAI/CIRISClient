package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.platform.answerForLog
import ai.ciris.mobile.shared.models.federation.withServedName
import ai.ciris.mobile.shared.models.federation.memberNames
import io.ktor.client.plugins.timeout
import io.ktor.utils.io.readUTF8Line
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.request.prepareGet
import ai.ciris.mobile.shared.models.drive.DriveListing
import ai.ciris.mobile.shared.models.drive.FileCustody
import ai.ciris.mobile.shared.models.drive.FileCustodyV62
import ai.ciris.mobile.shared.models.drive.FileWrite
import ai.ciris.mobile.shared.models.drive.FileWritten
import ai.ciris.mobile.shared.models.drive.MediaPolicy
import ai.ciris.mobile.shared.models.drive.NoteListing
import ai.ciris.mobile.shared.models.drive.NoteWrite
import ai.ciris.mobile.shared.models.drive.OpenedFile
import io.ktor.http.encodeURLParameter
import io.ktor.http.encodeURLPathPart
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.close
import io.ktor.websocket.readBytes
import io.ktor.websocket.readText
import kotlinx.coroutines.launch
import ai.ciris.mobile.shared.models.federation.FederationConsentScopes

import ai.ciris.mobile.shared.models.*
import ai.ciris.mobile.shared.models.safety.AgeBand
import ai.ciris.mobile.shared.models.safety.AgeStatusResponse
import ai.ciris.mobile.shared.models.safety.AssuranceLevel
import ai.ciris.mobile.shared.models.safety.ModerationDuty
import ai.ciris.mobile.shared.models.safety.ModerationPayload
import ai.ciris.mobile.shared.models.safety.ModerationRequest
import ai.ciris.mobile.shared.models.safety.ModerationResponse
import ai.ciris.mobile.shared.models.safety.NamedModeratorResponse
import ai.ciris.mobile.shared.models.safety.SafetyStatusResponse
import ai.ciris.mobile.shared.models.safety.SetAgeRequest
import ai.ciris.mobile.shared.models.safety.SetAgeResponse
import ai.ciris.mobile.shared.models.safety.WatchlistClass
import ai.ciris.mobile.shared.models.safety.WatchlistListResponse
import ai.ciris.mobile.shared.models.safety.WatchlistMode
import ai.ciris.mobile.shared.models.safety.WatchlistRequest
import ai.ciris.mobile.shared.models.safety.WatchlistResponse
import ai.ciris.mobile.shared.models.federation.EdgePeerReachability
import ai.ciris.mobile.shared.models.federation.EdgeReachabilityEntry
import ai.ciris.mobile.shared.models.federation.FederationContentRequest
import ai.ciris.mobile.shared.models.federation.FederationContentResponse
import ai.ciris.mobile.shared.models.federation.FederationPeerAppearanceUpdateRequest
import ai.ciris.mobile.shared.models.federation.FederationPeerTrustUpdateRequest
import ai.ciris.mobile.shared.models.federation.FederationIdentity
import ai.ciris.mobile.shared.models.federation.FederationIdentityResponse
import ai.ciris.mobile.shared.models.federation.FederationMetricsResponse
import ai.ciris.mobile.shared.models.federation.MintIdentityRequest
import ai.ciris.mobile.shared.models.federation.MintedIdentity
import ai.ciris.mobile.shared.models.federation.OwnedNodesDto
import ai.ciris.mobile.shared.models.federation.FederationPeerDetailResponse
import ai.ciris.mobile.shared.models.federation.FederationPeerListResponse
import ai.ciris.mobile.shared.models.federation.FederationPeerSASResponse
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.NodeCodeAddRequest
import ai.ciris.mobile.shared.models.federation.NodeCodeAddResponse
import ai.ciris.mobile.shared.models.federation.NodeCodeShareResponse
import ai.ciris.mobile.shared.models.federation.PeerAppearance
import ai.ciris.mobile.shared.models.federation.PeerTrustAnswer
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.models.federation.PeeringRequest
import ai.ciris.mobile.shared.models.federation.PeeringResponse
import ai.ciris.mobile.shared.models.federation.SelfLoginRequest
import ai.ciris.mobile.shared.models.federation.SelfLoginResponse
import ai.ciris.mobile.shared.models.federation.ClaimRemoteRequest
import ai.ciris.mobile.shared.models.federation.ClaimRemoteResponse
import ai.ciris.mobile.shared.models.federation.SignedKeyRecord
import ai.ciris.mobile.shared.models.federation.AddContactResponse
import ai.ciris.mobile.shared.models.federation.ContactListResponse
import ai.ciris.mobile.shared.models.federation.REFUSAL_GRANT_NOT_OWNER_AUTHORED
import ai.ciris.mobile.shared.models.federation.RemoveContactResponse
import ai.ciris.mobile.shared.models.federation.RevokeGrantResponse
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.ChatTranscript
import ai.ciris.mobile.shared.models.chat.SendChatMessageResult
import ai.ciris.mobile.shared.models.chat.ChatMessageHistory
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.viewmodels.AgentTemplateInfo
import ai.ciris.mobile.shared.viewmodels.CheckDetail
import ai.ciris.mobile.shared.viewmodels.ConfigItemData
import ai.ciris.mobile.shared.viewmodels.DiscoveredLlmServer
import ai.ciris.mobile.shared.viewmodels.LlmValidationResult
import ai.ciris.mobile.shared.viewmodels.StartLocalServerResult
import ai.ciris.mobile.shared.viewmodels.ModelInfo
import ai.ciris.mobile.shared.viewmodels.SetupCompletionResult
import ai.ciris.mobile.shared.viewmodels.StateTransitionResult
import ai.ciris.mobile.shared.viewmodels.VerifyStatusResponse
import ai.ciris.api.apis.*
import ai.ciris.api.models.DocumentPayload
import ai.ciris.api.models.ImagePayload
import ai.ciris.api.models.InteractRequest as SdkInteractRequest
import ai.ciris.api.models.LoginRequest as SdkLoginRequest
import ai.ciris.api.models.ShutdownRequest as SdkShutdownRequest
import ai.ciris.api.models.NativeTokenRequest as SdkNativeTokenRequest
import ai.ciris.api.models.StateTransitionRequest as SdkStateTransitionRequest
import ai.ciris.api.models.ConfigUpdate as SdkConfigUpdate
import ai.ciris.api.models.ConfigValue
import ai.ciris.api.models.AdapterActionRequest
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.plugins.logging.*
import io.ktor.client.plugins.onUpload
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.datetime.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.put

/**
 * Result of loading an adapter directly.
 */
data class AdapterLoadResult(
    val success: Boolean,
    val adapterId: String?,
    val message: String?,
    /** What the AI assistant answered when it said no; null when it did it, or when nothing readable came back ([noAnswer]). */
    val refusal: AnsweredError? = null,
    /** Nothing readable came back: whether the adapter was loaded is NOT known. */
    val noAnswer: Boolean = false,
)

/**
 * Result of a CC 4.5.13 reverse-quorum moderation PROPOSAL (the
 * open-labeling / report→`scores` path — anyone MAY propose).
 *
 * Both fields are best-effort: the server route is not yet implemented
 * (see [CIRISApiClient.proposeModeration]) so [contributionId] /
 * [windowClosesAt] may be null even on a 2xx. The 48-hour window is the
 * constitutional default — the UI states it regardless of whether the
 * server echoes a concrete close time.
 */
data class ModerationProposalResult(
    val contributionId: String? = null,
    val windowClosesAt: String? = null,
)

/**
 * LLM configuration data for display in settings
 */
data class LlmConfigData(
    val provider: String,
    val baseUrl: String?,
    val model: String,
    val apiKeySet: Boolean,
    val isCirisProxy: Boolean,
    val backupBaseUrl: String?,
    val backupModel: String?,
    val backupApiKeySet: Boolean,
    /** False when the address is CIRIS's and the AI assistant did not say whether hosted AI is on: [isCirisProxy] is then a guess. */
    val proxyKnown: Boolean = true,
)

/**
 * Extract the actual display value from a ConfigValue union type.
 * ConfigValue has multiple nullable fields (stringValue, intValue, etc.)
 * but only one will be non-null at a time.
 */
private fun ConfigValue.toDisplayString(): String {
    // Use local variables to enable smart cast (cross-module properties can't smart cast)
    val strVal = stringValue
    val intVal = intValue
    val floatVal = floatValue
    val boolVal = boolValue
    val listVal = listValue
    val dictVal = dictValue

    return when {
        strVal != null -> strVal
        intVal != null -> intVal.toString()
        floatVal != null -> floatVal.toString()
        boolVal != null -> boolVal.toString()
        listVal != null -> listVal.joinToString(", ") { it.toString() }
        dictVal != null -> dictVal.entries.joinToString(", ") { "${it.key}: ${it.value}" }
        else -> "(empty)"
    }
}

/**
 * Unified API client for CIRIS backend using the generated OpenAPI SDK.
 * This client wraps the generated API classes and provides a clean interface.
 *
 * All methods include comprehensive error logging for debugging.
 */
class CIRISApiClient internal constructor(
    baseUrl: String,
    accessToken: String?,
    /**
     * The HTTP engine every request of this client uses; null is the platform
     * default. Tests pass an in-process fake agent so the pollers run against
     * it on virtual time (AgentRateBudgetTest). Internal, and on an internal
     * constructor: a ktor type in the public signature made every caller
     * outside :shared need ktor on its classpath (androidApp's MainActivity
     * stopped compiling, gate run 39764738615).
     */
    internal val engine: io.ktor.client.engine.HttpClientEngine?,
) : CIRISApiClientProtocol {

    constructor(
        // Default to the local ciris-server node read API (node base :4242 → API :4243).
        baseUrl: String = "http://127.0.0.1:4243",
        accessToken: String? = null,
    ) : this(baseUrl, accessToken, null)

    /**
     * The session every request of this client carries, read when the request is sent. A host builds the
     * client before anyone has signed in and passes a stand-in for "none yet" ([sessionOrNone]); that is no
     * session, and nothing is sent for it.
     */
    private var accessToken: String? = sessionOrNone(accessToken)

    /**
     * Where a 401 is judged against the session this client holds NOW (CIRISClient#455): a read that crossed a
     * renewal carries the session the node has just revoked, and is sent again once with the one that replaced
     * it. Session swaps run inside [ai.ciris.mobile.shared.auth.SessionGate.settling]. And where a session that
     * has ended is replaced from the remember token while the app runs (CIRISClient#443), once the app has set
     * the gate's `recovery`. Declared first: the generated APIs below build their HttpClient, with
     * [SessionRetry] on it, while this class is constructed.
     */
    val sessionGate = ai.ciris.mobile.shared.auth.SessionGate().also { it.sessionIs(this.accessToken) }

    /** The list reads that are open, shared by whoever asks for the same list meanwhile (CIRISClient#647). */
    internal val openReads = OpenReads()

    /** [SessionRetry] for this client: its gate, and the node its sessions come from. [OpenReadsWrites] and [sendBodiesOnce] go with it. */
    private fun HttpClientConfig<*>.installSessionRetry() {
        sendBodiesOnce()
        install(OpenReadsWrites) { reads = openReads }
        install(SessionRetry) {
            gate = sessionGate
            node = { this@CIRISApiClient.baseUrl }
        }
    }

    /**
     * EVERY HttpClient this class makes comes from here (and the generated
     * APIs get the same plugins through [httpClientConfig]), so every request
     * passes [AgentRateLimit]: the one place agent-bound traffic is paced
     * against the agent's 60/min limiter, and where a 429 on any route pauses
     * the background pollers of every call site at once ([AgentRateGovernor]),
     * and [AppVisibilityGate]: past the background grace no request leaves
     * until the app is visible again, except during a call.
     * And [SessionRetry], outside both, so a request sent again is paced again.
     * The caller's [block] (its HttpTimeout among them) goes INSIDE both: Send interceptors
     * run in the order they are installed, so a timeout installed first counted the time a
     * request was held before it was sent, and a capacity read held 24 s behind the user's
     * reserve timed out at 20 s without reaching the agent (CIRISClient#499). A request's
     * timeout starts when it is sent.
     */
    private fun agentHttpClient(block: HttpClientConfig<*>.() -> Unit = {}): io.ktor.client.HttpClient {
        val withLimit: HttpClientConfig<*>.() -> Unit = {
            installSessionRetry(); install(AppVisibilityGate); install(AgentRateLimit); block()
        }
        return engine?.let { io.ktor.client.HttpClient(it, withLimit) } ?: io.ktor.client.HttpClient(withLimit)
    }

    /** For a request the AI assistant passes on to a provider. With no limit named, the engine's own ends it: 10 s on Android, 15 s on a computer. */
    private fun HttpClientConfig<*>.outlastTheProvider() = install(HttpTimeout) {
        requestTimeoutMillis = PROVIDER_CHECK_TIMEOUT_MS
        socketTimeoutMillis = PROVIDER_CHECK_TIMEOUT_MS
    }

    /**
     * Current effective base URL - can be updated dynamically.
     * Note: Some generated API methods may still use the original URL until
     * a new CIRISApiClient instance is created.
     */
    // ONE BASE, THE NODE (CIRISServer#1041): an address on the AI assistant's port becomes its node.
    var baseUrl: String = ai.ciris.mobile.shared.platform.NodeRoutes.baseFor(baseUrl)
        private set

    // ─── The node-vs-agent gate (see CIRISApiClientProtocol.setClientMode) ────
    // Held here so EVERY poller that shares this client benefits from one gate.
    // null = not probed yet (treated as agent — existing behavior unchanged).
    private var clientMode: ai.ciris.mobile.shared.models.ClientMode? = null

    /** The assistant answered 404 at [AGENT_VERIFY_STATUS_PATH] (before CIRISAgent 3.1): read the node's own until the mode or the address changes. */
    private var agentVerifyStatusAbsent = false

    /** The assistant has no [AGENT_CONFIG_PATH] (before CIRISAgent 3.1): its settings are read at [DEVICE_CONFIG_PATH] until the mode or the address changes. */
    private var agentConfigAbsent = false

    override fun setClientMode(mode: ai.ciris.mobile.shared.models.ClientMode) {
        if (clientMode != mode) {
            agentVerifyStatusAbsent = false
            agentConfigAbsent = false
        }
        clientMode = mode
        logInfo("setClientMode", "API client gate set to $mode")
    }

    override fun isNodeMode(): Boolean = clientMode?.isNode == true

    /** False until the mode is probed: whether there is an AI assistant here is then not known, and not "yes". */
    fun isModeKnown(): Boolean = clientMode != null

    /**
     * Short-circuit guard for AGENT-only cognitive endpoints. Returns true (and
     * logs a single quiet debug line) when the client is running against a bare
     * NODE that does not serve [method]'s endpoint — the caller then returns an
     * empty/default value instead of issuing the HTTP call that would 404/405.
     */
    private fun nodeSkip(method: String): Boolean {
        if (clientMode?.isNode == true) {
            logDebug(method, "[GATE] NODE mode — skipping agent-only endpoint")
            return true
        }
        return false
    }

    /**
     * Update the base URL for API calls.
     * This updates the URL used for direct HTTP calls and recreates all SDK API instances.
     */
    fun updateBaseUrl(newUrl: String) {
        val method = "updateBaseUrl"
        val base = ai.ciris.mobile.shared.platform.NodeRoutes.baseFor(newUrl)
        logInfo(method, "Updating baseUrl from $baseUrl to $base (given $newUrl)")
        if (base != baseUrl) {
            agentVerifyStatusAbsent = false
            agentConfigAbsent = false
            openReads.boundary()
        }
        baseUrl = base
        // Recreate all SDK API instances with the new URL
        recreateApiInstances()
    }

    /**
     * Recreate all SDK API instances with the current baseUrl.
     * Called after updateBaseUrl() to ensure all API objects use the new URL.
     */
    private fun recreateApiInstances() {
        val method = "recreateApiInstances"
        logInfo(method, "Recreating SDK API instances with baseUrl=$baseUrl")

        agentApi = AgentApi(
            baseUrl = baseUrl,
            httpClientEngine = engine,
            httpClientConfig = httpClientConfig,
            jsonSerializer = jsonConfig
        )
        authApi = AuthenticationApi(
            baseUrl = baseUrl,
            httpClientEngine = engine,
            httpClientConfig = httpClientConfig,
            jsonSerializer = jsonConfig
        )
        setupApi = SetupApi(
            baseUrl = baseUrl,
            httpClientEngine = engine,
            httpClientConfig = httpClientConfig,
            jsonSerializer = jsonConfig
        )
        systemApi = SystemApi(
            baseUrl = baseUrl,
            httpClientEngine = engine,
            httpClientConfig = httpClientConfig,
            jsonSerializer = jsonConfig
        )
        telemetryApi = TelemetryApi(
            baseUrl = baseUrl,
            httpClientEngine = engine,
            httpClientConfig = httpClientConfig,
            jsonSerializer = jsonConfig
        )
        billingApi = BillingApi(
            baseUrl = baseUrl,
            httpClientEngine = engine,
            httpClientConfig = httpClientConfig,
            jsonSerializer = jsonConfig
        )
        wiseAuthorityApi = WiseAuthorityApi(
            baseUrl = baseUrl,
            httpClientEngine = engine,
            httpClientConfig = httpClientConfig,
            jsonSerializer = jsonConfig
        )
        consentApi = ConsentApi(
            baseUrl = baseUrl,
            httpClientEngine = engine,
            httpClientConfig = httpClientConfig,
            jsonSerializer = jsonConfig
        )
        auditApi = AuditApi(
            baseUrl = baseUrl,
            httpClientEngine = engine,
            httpClientConfig = httpClientConfig,
            jsonSerializer = jsonConfig
        )
        memoryApi = MemoryApi(
            baseUrl = baseUrl,
            httpClientEngine = engine,
            httpClientConfig = httpClientConfig,
            jsonSerializer = jsonConfig
        )
        usersApi = UsersApi(
            baseUrl = baseUrl,
            httpClientEngine = engine,
            httpClientConfig = httpClientConfig,
            jsonSerializer = jsonConfig
        )
        ticketsApi = TicketsApi(
            baseUrl = baseUrl,
            httpClientEngine = engine,
            httpClientConfig = httpClientConfig,
            jsonSerializer = jsonConfig
        )

        logInfo(method, "All SDK API instances recreated successfully")
    }

    /**
     * Get current access token (for SSE client)
     */
    fun getAccessToken(): String? = accessToken

    /**
     * The session to send with a request to where this client points now, or null: [accessToken], unless the person
     * moved the client to another node by hand ([keepSessionWithCurrentNode]), where it is not sent. For a stream
     * that sends a session itself (the reasoning stream, the federation event stream).
     */
    fun sessionToSend(): String? = accessToken?.takeIf { sessionMayGoTo(baseUrl) }

    /**
     * The node this client's session belongs to, once the person has moved the client to another node by hand
     * (Server Connection's Connect, the node switcher), or null. A session is the node's that issued it: carried on,
     * the first read after Connect (health, every five seconds on Server Connection) handed it to a typed, possibly
     * mistyped, address (CSD-084, the review of 2026-12-21). Pinned, it is kept, not sent elsewhere, and sent again
     * once the client is back on its node; whether such a move should END the session is the card's open question 2,
     * the client lead's. A start's own moves between this machine's addresses pin nothing. A new session is the
     * current node's ([setAccessToken]) and clears the pin.
     */
    private var sessionPinnedTo: String? = null

    /** Keep the session with the node the client points to now, before the person moves it to another node. */
    fun keepSessionWithCurrentNode() {
        if (accessToken != null && sessionPinnedTo == null) sessionPinnedTo = ai.ciris.mobile.shared.platform.nodeKeyOf(baseUrl)
    }

    /** Whether the held session may be sent to [url]: always, unless it is pinned to another node. */
    internal fun sessionMayGoTo(url: String): Boolean =
        sessionPinnedTo.let { it == null || it == ai.ciris.mobile.shared.platform.nodeKeyOf(url) }

    companion object {
        /** The trust read with an AI assistant: its merged answer, passed through by the node (CIRISAgent 3.1). */
        const val AGENT_VERIFY_STATUS_PATH = "/v1/agent/verify-status"

        /** The node's own trust read: node-only, and the fallback for an assistant before 3.1. */
        const val SYSTEM_VERIFY_STATUS_PATH = "/v1/system/verify-status"

        /** This device's own settings (the node's, CSD-023), and the fallback for an assistant before 3.1. */
        const val DEVICE_CONFIG_PATH = "/v1/config"

        /** The AI assistant's own settings, which the node passes on (CIRISAgent 3.1; the node serves [DEVICE_CONFIG_PATH] itself). */
        const val AGENT_CONFIG_PATH = "/v1/agent/config"

        private const val TAG = "CIRISApiClient"

        /** What the Android hosts pass as the session before anyone has signed in. */
        const val NO_SESSION_YET = "pending"

        /**
         * [token] when it is a session, null when it stands for none: blank (iOS and the browser pass `""`) or
         * [NO_SESSION_YET]. A phone's node logged `rejected bearer token (family=unrecognized)` one second into
         * every launch (CIRISClient#476): the stand-in, sent as `Bearer pending` by the launch's first reads.
         */
        internal fun sessionOrNone(token: String?): String? =
            token?.takeUnless { it.isBlank() || it == NO_SESSION_YET }

        /** The address a local node uses when nobody has said otherwise. */
        const val DEFAULT_LOCAL_NODE_URL = "http://127.0.0.1:4243"

        /**
         * Base URL of THIS device's **local node** — the ciris-server the app
         * runs in-process (ServerManager.serverUrl). All federation crypto
         * (JCS canonicalization + hybrid signing) happens INSIDE that node's
         * substrate; the app only drives it over plain localhost HTTP. The app
         * holds NO federation keys and signs NO federation artifacts in Kotlin.
         *
         * RESOLVED, NOT CONSTANT (CIRISClient#26).
         *
         * That reasoning is right and unchanged. What was wrong was making it a
         * compile-time constant: WHICH node runs in-process is exactly the thing
         * a constant cannot know, and the app is already told — `Main.kt`
         * resolves `CIRIS_NODE_URL ?: CIRIS_API_URL ?: <default>` at startup,
         * and Android's node answers on :8080, not :4243.
         *
         * The consequence was not cosmetic. A desktop client attached to a node
         * on :4343 sent all twelve of its ordinary calls there and then minted
         * the owner's federation identity on :4243 — a different node the
         * operator had never attached to. Keys were created on the wrong
         * substrate while every other call was correct.
         *
         * Set once by the platform entry point via [setLocalNodeUrl]. Every one
         * of the ~30 call sites that names this reads the resolved value, so the
         * fix did not depend on finding all of them.
         */
        // kotlin.concurrent.Volatile, not kotlin.jvm.Volatile: this is
        // commonMain and the JVM one does not exist on Kotlin/Native. The
        // desktop build compiled it happily; ios-kotlin caught it, which is
        // the job doing exactly what it was added for.
        @kotlin.concurrent.Volatile
        var LOCAL_NODE_URL: String = DEFAULT_LOCAL_NODE_URL
            private set

        /**
         * Was [LOCAL_NODE_URL] set by the operator, rather than defaulted?
         *
         * An operator who names a node — `CIRIS_NODE_URL`, or a CLI flag — has
         * said where it is, including its port. Nothing derived afterwards may
         * overrule that (CIRISClient#52).
         */
        @kotlin.concurrent.Volatile
        var localNodeUrlIsExplicit: Boolean = false
            private set

        /**
         * Declare which local node this app actually drives. Call once, early,
         * from the platform entry point — before any federation call site runs.
         *
         * @param explicit the operator named this address (env var or CLI flag),
         *   so a later inference must not overwrite it. See [setInferredLocalNodeUrl].
         */
        fun setLocalNodeUrl(url: String, explicit: Boolean = false) {
            val trimmed = ai.ciris.mobile.shared.platform.NodeRoutes.baseFor(url)
            require(trimmed.isNotEmpty()) { "local node url must not be blank" }
            if (trimmed != LOCAL_NODE_URL) {
                PlatformLogger.i(TAG, "[setLocalNodeUrl] local node is $trimmed (was $LOCAL_NODE_URL)")
            }
            LOCAL_NODE_URL = trimmed
            // ASSIGNED, NOT LATCHED. Each declaration states its own
            // authority; a latch would make the flag depend on call order and
            // could never be cleared, which is also what made it untestable.
            // The hand-off cannot clear it by accident — it goes through
            // [setInferredLocalNodeUrl], which returns before reaching here.
            localNodeUrlIsExplicit = explicit
        }

        /**
         * `GET /v1/self/contact-code` with its `nodes` query: null leaves it
         * absent (every announced device); anything else goes through encoded.
         */
        fun contactCodeUrl(nodeUrl: String, nodes: String?): String {
            val base = "${nodeUrl.trimEnd('/')}/v1/self/contact-code"
            return if (nodes == null) base else "$base?nodes=${nodes.encodeURLParameter()}"
        }

        /**
         * Move the local node to an address we INFERRED — the run-without-AI
         * hand-off deciding the node is now the backend.
         *
         * A CUSTOM PORT SURVIVES THIS. The hand-off resolves the node from
         * `NODE_ONLY_ENDPOINT`, whose port is the 4243 default, so calling
         * [setLocalNodeUrl] from there would silently move an operator who runs
         * on :9999 back onto :4243 the moment setup completed — replacing one
         * address the client cannot reach with another. An operator's answer
         * outranks our inference; if they named it, we leave it alone.
         */
        fun setInferredLocalNodeUrl(url: String) {
            if (localNodeUrlIsExplicit) {
                PlatformLogger.i(
                    TAG,
                    "[setLocalNodeUrl] keeping the operator's $LOCAL_NODE_URL; not moving to inferred $url " +
                        "unless it stops answering",
                )
                handOffUrl = url.trim().trimEnd('/')
                return
            }
            handOffUrl = null
            setLocalNodeUrl(url)
        }

        /**
         * Where a run-without-AI hand-off says the node now is, when the
         * operator had pinned a different address and we therefore did not
         * move. Null when there was no such hand-off, or once it was followed.
         */
        @kotlin.concurrent.Volatile
        var handOffUrl: String? = null
            private set

        /**
         * WHERE THE LOCAL BACKEND IS NOW — the rule, with no I/O in it.
         *
         * An operator's pinned address outranks our inference while it is
         * serving: that is what keeps a node on a custom port where the
         * operator put it (#52). But a pin can name the AGENT — the QA launcher
         * sets `CIRIS_NODE_URL` to the agent's :8080 — and a run-without-AI
         * hand-off shuts that process down on purpose. Then the pin names a
         * port nothing will ever answer on again, and every wait that polls it
         * waits forever: macOS held "Restarting your node…" for minutes
         * (CIRISClient#66); Windows declared a healthy node dead and revived it
         * in a loop while the runtime itself had already attached to :4243
         * (CIRISClient#67).
         *
         * So the pin wins while it answers, and yields only to evidence — the
         * pinned address silent AND the hand-off's address serving. Both silent
         * changes nothing: nothing has been learnt.
         */
        fun localNodeAfterHandOff(
            pinned: String,
            handOff: String?,
            pinnedAnswers: Boolean,
            handOffAnswers: Boolean,
        ): String = when {
            handOff == null || handOff == pinned -> pinned
            pinnedAnswers -> pinned
            handOffAnswers -> handOff
            else -> pinned
        }

        /**
         * Apply [localNodeAfterHandOff] with real probes, and return the address
         * every wait should poll now. Cheap when there was no hand-off: no probe
         * at all. Callers that decide "is the backend up" call this instead of
         * reading [LOCAL_NODE_URL], so the supervisor, the post-setup hold and
         * the runtime cannot disagree about where the backend is.
         */
        suspend fun reconcileLocalNode(answers: suspend (String) -> Boolean): String {
            val handOff = handOffUrl ?: return LOCAL_NODE_URL
            val pinned = LOCAL_NODE_URL
            val pinnedAnswers = answers(pinned)
            val chosen = localNodeAfterHandOff(
                pinned = pinned,
                handOff = handOff,
                pinnedAnswers = pinnedAnswers,
                handOffAnswers = !pinnedAnswers && answers(handOff),
            )
            if (chosen != pinned) {
                PlatformLogger.i(
                    TAG,
                    "[setLocalNodeUrl] $pinned stopped answering after the run-without-AI hand-off " +
                        "and $chosen is serving — following the node",
                )
                setLocalNodeUrl(chosen, explicit = false)
                handOffUrl = null
            }
            return chosen
        }

        // Mask token for logging (show first 8 and last 4 chars)
        private fun maskToken(token: String?): String {
            if (token == null) return "null"
            // The length only: any part of a token in a log that can be downloaded is a part given away.
            return "<${token.length} chars>"
        }
    }

    private fun logDebug(method: String, message: String) {
        PlatformLogger.d(TAG, "[$method] $message")
    }

    private fun logInfo(method: String, message: String) {
        PlatformLogger.i(TAG, "[$method] $message")
    }

    private fun logWarn(method: String, message: String) {
        PlatformLogger.w(TAG, "[$method] $message")
    }

    private fun logError(method: String, message: String) {
        PlatformLogger.e(TAG, "[$method] $message")
    }

    /**
     * Parse the checks map from the verify-status response.
     */
    private fun parseChecks(checksObj: JsonObject?): Map<String, CheckDetail>? {
        if (checksObj == null) return null
        return checksObj.mapValues { (_, value) ->
            val obj = value as? JsonObject
            CheckDetail(
                ok = (obj?.get("ok") as? JsonPrimitive)?.content?.toBoolean() ?: false,
                label = (obj?.get("label") as? JsonPrimitive)?.content ?: "",
                level = (obj?.get("level") as? JsonPrimitive)?.content?.toIntOrNull() ?: 0,
                filesChecked = (obj?.get("files_checked") as? JsonPrimitive)?.content?.toIntOrNull(),
                filesPassed = (obj?.get("files_passed") as? JsonPrimitive)?.content?.toIntOrNull(),
                filesFailed = (obj?.get("files_failed") as? JsonPrimitive)?.content?.toIntOrNull(),
                failureReason = (obj?.get("failure_reason") as? JsonPrimitive)?.content
            )
        }
    }

    private fun logException(method: String, e: Exception, context: String = "") {
        val contextStr = if (context.isNotEmpty()) " | Context: $context" else ""
        PlatformLogger.e(TAG, "[$method] Exception: ${e::class.simpleName}: ${e.message}$contextStr", e)
    }

    private val jsonConfig = Json {
        ignoreUnknownKeys = true
        isLenient = true
        // A null where a member has a default is read as that default. Server
        // 0.6.7 sends `"chat_community_id": null` on a contact with no chat yet,
        // and one such row made the whole contacts list unreadable ("No answer
        // came back for your contacts", Mac + iPhone, 2026-12-09).
        coerceInputValues = true
        prettyPrint = true
    }

    private val httpClientConfig: (HttpClientConfig<*>) -> Unit = {
        it.installSessionRetry()
        it.install(AppVisibilityGate)
        it.install(AgentRateLimit)
        it.install(ContentNegotiation) {
            json(jsonConfig)
        }
        it.install(Logging) {
            logger = Logger.DEFAULT
            level = LogLevel.NONE // Use PlatformLogger for targeted logging instead
        }
        it.install(HttpTimeout) {
            requestTimeoutMillis = 30000
            connectTimeoutMillis = 10000
            socketTimeoutMillis = 30000
        }
        it.install(InteractOutlastsTheAgent)
    }

    // Generated API instances (var to allow recreation when baseUrl changes)
    private var agentApi = AgentApi(
        baseUrl = this.baseUrl,
        httpClientEngine = engine,
        httpClientConfig = httpClientConfig,
        jsonSerializer = jsonConfig
    )

    private var authApi = AuthenticationApi(
        baseUrl = this.baseUrl,
        httpClientEngine = engine,
        httpClientConfig = httpClientConfig,
        jsonSerializer = jsonConfig
    )

    private var setupApi = SetupApi(
        baseUrl = this.baseUrl,
        httpClientEngine = engine,
        httpClientConfig = httpClientConfig,
        jsonSerializer = jsonConfig
    )

    private var systemApi = SystemApi(
        baseUrl = this.baseUrl,
        httpClientEngine = engine,
        httpClientConfig = httpClientConfig,
        jsonSerializer = jsonConfig
    )

    private var telemetryApi = TelemetryApi(
        baseUrl = this.baseUrl,
        httpClientEngine = engine,
        httpClientConfig = httpClientConfig,
        jsonSerializer = jsonConfig
    )

    private var billingApi = BillingApi(
        baseUrl = this.baseUrl,
        httpClientEngine = engine,
        httpClientConfig = httpClientConfig,
        jsonSerializer = jsonConfig
    )

    private var wiseAuthorityApi = WiseAuthorityApi(
        baseUrl = this.baseUrl,
        httpClientEngine = engine,
        httpClientConfig = httpClientConfig,
        jsonSerializer = jsonConfig
    )

    private var consentApi = ConsentApi(
        baseUrl = this.baseUrl,
        httpClientEngine = engine,
        httpClientConfig = httpClientConfig,
        jsonSerializer = jsonConfig
    )

    private var auditApi = AuditApi(
        baseUrl = this.baseUrl,
        httpClientEngine = engine,
        httpClientConfig = httpClientConfig,
        jsonSerializer = jsonConfig
    )

    private var memoryApi = MemoryApi(
        baseUrl = this.baseUrl,
        httpClientEngine = engine,
        httpClientConfig = httpClientConfig,
        jsonSerializer = jsonConfig
    )

    private var usersApi = UsersApi(
        baseUrl = this.baseUrl,
        httpClientEngine = engine,
        httpClientConfig = httpClientConfig,
        jsonSerializer = jsonConfig
    )

    private var ticketsApi = TicketsApi(
        baseUrl = this.baseUrl,
        httpClientEngine = engine,
        httpClientConfig = httpClientConfig,
        jsonSerializer = jsonConfig
    )

    init {
        logInfo("init", "CIRISApiClient initialized with baseUrl=$baseUrl")
    }

    override fun setAccessToken(token: String) {
        val method = "setAccessToken"
        logInfo(method, "Setting access token: ${maskToken(token)}, length=${token.length}")
        if (token != accessToken) openReads.boundary()
        accessToken = token
        sessionPinnedTo = null
        sessionGate.sessionIs(token)
        // Set bearer token on all API instances
        try {
            agentApi.setBearerToken(token)
            authApi.setBearerToken(token)
            setupApi.setBearerToken(token)
            systemApi.setBearerToken(token)
            telemetryApi.setBearerToken(token)
            billingApi.setBearerToken(token)
            wiseAuthorityApi.setBearerToken(token)
            consentApi.setBearerToken(token)
            auditApi.setBearerToken(token)
            memoryApi.setBearerToken(token)
            usersApi.setBearerToken(token)
            ticketsApi.setBearerToken(token)
            logInfo(method, "Bearer token set on all API instances (13 APIs)")
        } catch (e: Exception) {
            logException(method, e, "Failed to set bearer token on API instances")
        }
    }

    /**
     * Clear the in-memory access token. Call during logout to stop
     * background polling from using the revoked token.
     */
    fun clearAccessToken() {
        val method = "clearAccessToken"
        logInfo(method, "Clearing in-memory access token")
        openReads.boundary()
        accessToken = null
        sessionPinnedTo = null
        sessionGate.sessionIs(null)
    }

    /**
     * Log current token state for debugging auth issues.
     * Call this when troubleshooting 401 errors.
     */
    override fun logTokenState() {
        val method = "logTokenState"
        logInfo(method, "=== TOKEN STATE DEBUG ===")
        logInfo(method, "accessToken present: ${accessToken != null}")
        logInfo(method, "accessToken preview: ${maskToken(accessToken)}")
        logInfo(method, "accessToken length: ${accessToken?.length ?: 0}")
        logInfo(method, "authHeader() returns: ${if (authHeader() != null) "Bearer <token>" else "null"}")
        logInfo(method, "=========================")
    }

    /**
     * What an answer that is not a success is thrown as: the text callers have matched so far, and the answer itself
     * beside it, so a page can say why it was refused ([AnsweredError], [refusedBecause]).
     */
    private suspend fun answered(response: io.ktor.client.statement.HttpResponse, message: String): AnsweredError = AnsweredError.of(
        message, response.status.value, runCatching { response.bodyAsText() }.getOrDefault(""),
        carriedSession = response.request.headers[HttpHeaders.Authorization] != null,
        retryAfterSeconds = NodeRefusal.retryAfterSeconds(response.headers["Retry-After"]),
    )

    private suspend fun answered(response: ai.ciris.api.infrastructure.HttpResponse<*>, message: String): AnsweredError =
        answered(response.response, message)

    /** [answered] for a decision: the AI assistant nests its reason id and its words deeper than the node ([agentRefusal]). */
    private suspend fun decisionAnswered(response: io.ktor.client.statement.HttpResponse, message: String): AnsweredError {
        val raw = runCatching { response.bodyAsText() }.getOrDefault("")
        val status = response.status.value
        return AnsweredError(message, agentRefusal(status, raw), heldKindOf(status, raw),
            carriedSession = response.request.headers[HttpHeaders.Authorization] != null)
    }

    private fun authHeader(): String? {
        if (accessToken != null && !sessionMayGoTo(baseUrl)) {
            logDebug("authHeader", "Session kept with the node that issued it; not sent to $baseUrl")
            return null
        }
        val header = accessToken?.let { "Bearer $it" }
        logDebug("authHeader", "Auth header present: ${header != null}, token: ${maskToken(accessToken)}")
        return header
    }

    // Chat / Interact
    override suspend fun sendMessage(
        message: String,
        channelId: String,
        images: List<ImagePayload>?,
        documents: List<DocumentPayload>?
    ): InteractResponse {
        val method = "sendMessage"
        logInfo(method, "Sending a message of ${message.length} characters to channel=$channelId, images=${images?.size ?: 0}, docs=${documents?.size ?: 0}")
        logDebug(method, "Auth token present: ${accessToken != null}, token: ${maskToken(accessToken)}")

        // A person pressed Send: never queued behind the background polls.
        return asAgentUser { try {
            val request = SdkInteractRequest(
                message = message,
                images = images,
                documents = documents
            )
            logDebug(method, "Created SdkInteractRequest with ${images?.size ?: 0} images, ${documents?.size ?: 0} documents")

            val authHeaderValue = authHeader()
            logDebug(method, "Calling agentApi.interactV1AgentInteractPost with auth=${authHeaderValue != null}")

            val response = agentApi.interactV1AgentInteractPost(request, authHeaderValue)
            logDebug(method, "Response received: status=${response.status}, success=${response.success}")

            if (!response.success) {
                // A SHED 503 (agent 2.15+, CIRISClient#173) is a named,
                // retryable state, not an error: the message was refused
                // before any task existed. Any other 503 stays an error.
                if (response.status == 503) {
                    val raw = response.response
                    AgentShed.fromResponse(503, raw.headers["Retry-After"], runCatching { raw.bodyAsText() }.getOrNull())?.let { shed ->
                        logWarn(method, "Agent is shedding new work (RESOURCE_SHED ${shed.resources}); retry after ${shed.retryAfterSeconds}s")
                        throw shed
                    }
                }
                // The agent's RATE LIMITER (gate run 39755201812): refused in
                // middleware before the handler, so not admitted — the caller
                // shows "busy, retrying" and resends the same request.
                if (response.status == 429) {
                    val seconds = AgentRateGovernor.retryAfterSeconds(response.response.headers["Retry-After"]).toInt()
                    logWarn(method, "429 from the agent's rate limiter; retry after ${seconds}s")
                    throw AgentRateLimitedException(seconds)
                }
                if (response.status == 423) {
                    val detail = runCatching {
                        Json.parseToJsonElement(response.response.bodyAsText()).jsonObject["detail"]?.jsonObject
                    }.getOrNull()
                    fun said(key: String) = (detail?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
                    throw ai.ciris.mobile.shared.api.AgentHeldException(said("kind"), said("held_task_id"))
                }
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            // Read the raw body: the generated model has no `attachments`, and
            // the per-file verdicts are the point (CIRISClient#217).
            val parsed = InteractWire.parseInteract(response.response.bodyAsText())
            val refused = parsed.attachments.count { it.refused }
            logInfo(method, "Message sent successfully: messageId=${parsed.message_id} outcome=${parsed.outcome} " +
                "attachments=${parsed.attachments.size} refused=$refused")
            parsed
        } catch (e: AgentShedException) {
            throw e
        } catch (e: Exception) {
            logException(method, e, "message=${message.length} characters, channelId=$channelId, hasToken=${accessToken != null}")
            throw e
        } }
    }

    /**
     * `GET /v1/agent/attachments/policy` (same auth as interact): the limits
     * `/interact` applies to attached files (CIRISClient#217). A bare 404 is an
     * agent older than the route — [AttachmentPolicyRead.AgentTooOld], and the
     * caller falls back to the client's constants; it never blocks attaching.
     *
     * AN AGENT OLDER THAN THE ROUTE IS NOT ASKED FOR IT. On every agent through
     * 2.16.2 an absent `/v1/agent/…` path does not answer 404: the agent's
     * catch-all forwards it to the node on :4243, the node's BrainAdapter
     * proxies `/v1/agent` back onto :8080, and the request laps until the
     * caller's rate-limit bucket is empty and a 429 breaks the loop (gate run
     * 39820724677: Remaining 47 → 0 in 1.5 s on one GET; CIRISAgent
     * fix/node-proxy-loop). So the agent's version is read first from
     * `/v1/system/health`, which its limiter never charges, and an agent below
     * [ATTACHMENT_POLICY_SINCE] is answered locally.
     */
    suspend fun getAttachmentPolicy(): AttachmentPolicyRead {
        val method = "getAttachmentPolicy"
        val client = agentHttpClient {
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 10000
                connectTimeoutMillis = 5000
            }
        }
        agentVersionOrNull(client)?.let { v ->
            if (compareVersions(v, ATTACHMENT_POLICY_SINCE) < 0) {
                logInfo(method, "agent $v predates the attachment policy route ($ATTACHMENT_POLICY_SINCE); not asking it — using the client's limits")
                client.close()
                return AttachmentPolicyRead.AgentTooOld
            }
        }
        return try {
            // A 429 IS "WAIT", NOT "UNAVAILABLE" (release gate 39706713027).
            // The agent's limiter keys on the caller (`auth_127.0.0.1`), and
            // chat opening fires this read beside status, history, health, SSE,
            // and trust; on linux-ai and windows-ai every policy read
            // landed in that burst and was answered 429 retry_after=1. Waiting
            // it out is what the agent asked for. Bounded, so a limiter that
            // never relents ends as Failed, which the next paperclip tap re-reads.
            //
            // AND THE WAIT IS THE SHARED ONE (gate run 39755201812): the old
            // fixed 1 s retries landed while the pollers kept the bucket empty,
            // and all three were refused again. Now the 429 also pauses every
            // background poller ([AgentRateGovernor]), the read is USER traffic
            // (never queued behind them), and it waits the longer of what this
            // 429 asked and the pause already in force.
            val governor = AgentRateGovernor.forBaseUrl(baseUrl)
            var attempt = 0
            val read = suspend {
                asAgentUser {
                    client.get("$baseUrl/v1/agent/attachments/policy") {
                        authHeader()?.let { header("Authorization", it) }
                    }
                }
            }
            var response = read()
            var raw = response.bodyAsText()
            while (response.status.value == 429 && attempt < POLICY_RATE_LIMIT_RETRIES) {
                attempt++
                val pausedMs = governor?.pauseRemainingMs() ?: 0L
                val waitMs = maxOf(retryAfterMs(response.headers["Retry-After"], raw), pausedMs.coerceAtMost(POLICY_RETRY_AFTER_CAP_MS))
                logWarn(method, "429 from the agent's rate limiter; retry $attempt/$POLICY_RATE_LIMIT_RETRIES in ${waitMs}ms (background paused)")
                kotlinx.coroutines.delay(waitMs)
                response = read()
                raw = response.bodyAsText()
            }
            when {
                response.status.value == 404 -> {
                    logWarn(method, "404 — the agent predates the attachment policy route; using the client's limits")
                    AttachmentPolicyRead.AgentTooOld
                }
                response.status.value == 429 ->
                    AttachmentPolicyRead.Failed("HTTP 429 after ${attempt + 1} attempts (rate limited)")
                !response.status.isSuccess() -> AttachmentPolicyRead.Failed("HTTP ${response.status.value}")
                else -> InteractWire.parsePolicy(raw)?.let { AttachmentPolicyRead.Live(it) }
                    ?: AttachmentPolicyRead.Failed("no policy in the body")
            }
        } catch (e: Exception) {
            logWarn(method, "policy read failed: ${e::class.simpleName}: ${e.message}")
            AttachmentPolicyRead.Failed(e.message ?: e::class.simpleName.orEmpty())
        } finally {
            client.close()
        }
    }

    /** Retries of the policy read after a 429: three reads in all, ~2 s on the agent's retry_after=1. */
    private val POLICY_RATE_LIMIT_RETRIES = 2

    /** The first agent release that serves `GET /v1/agent/attachments/policy` (CIRISAgent#1302). */
    internal val ATTACHMENT_POLICY_SINCE = "2.16.3"

    /**
     * The AGENT's version from its `/v1/system/health` (exempt from its rate
     * limiter), or null when it cannot be read or is not an agent's: a node
     * answers the same path with its own 0.x version, and ciris-agent releases
     * are 2.x, so anything below 2.0 is not taken as an agent version.
     */
    /**
     * The agent's `install` block from its health (CIRISAgent 2.24), sent signed in so the
     * executable and the upgrade command come too. Null from a node, an older agent, or on failure.
     */
    suspend fun installInfo(): ai.ciris.mobile.shared.models.InstallInfo? {
        val client = federationHttpClient()
        return try {
            val response = client.get("$baseUrl/v1/system/health") { authHeader()?.let { header("Authorization", it) } }
            if (response.status.value !in 200..299) null
            else (Json.parseToJsonElement(response.bodyAsText()) as? JsonObject)?.let {
                ai.ciris.mobile.shared.models.InstallInfo.fromHealth(it)
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        } finally {
            client.close()
        }
    }

    /**
     * `prior_mesh` from the NODE's `GET /v1/setup/status` (server 0.6, clean mesh;
     * CSD-088 §2.3). [baseUrl] must be the node's address. Null on any failure, or
     * when the member is absent (a 0.5.x node, or a new install): no notice.
     */
    suspend fun priorMesh(): ai.ciris.mobile.shared.models.PriorMesh? {
        val client = federationHttpClient()
        return try {
            val response = client.get("$baseUrl/v1/setup/status")
            if (response.status.value !in 200..299) null
            else (Json.parseToJsonElement(response.bodyAsText()) as? JsonObject)?.let {
                ai.ciris.mobile.shared.models.PriorMesh.fromSetupStatus(it)
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        } finally {
            client.close()
        }
    }

    /**
     * `GET {nodeUrl}/v1/setup/options` (CSD-088 §3.1): what the PRIVACY step can offer. Open before
     * the claim; the owner session after. Null on no answer, a non-2xx, or a body that is not an
     * object: the step draws a failed read with Try again (0.5 is retired: there is no too-old state).
     */
    suspend fun setupOptionsRead(
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.SetupOptions? {
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/setup/options") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            if (response.status.value !in 200..299) null
            else ai.ciris.mobile.shared.models.SetupOptions.fromBody(Json.parseToJsonElement(response.bodyAsText()))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        } finally {
            client.close()
        }
    }

    /**
     * `POST {nodeUrl}/v1/setup/options {announce, shaping, relay, anonymous}` (CSD-088 §3.1). Loopback
     * only before the claim, the owner session after. A refusal carries `{reason_id, field, text}` and
     * keeps nothing; a plain-text 403, a 5xx or a body that is not JSON is [SetupOptionsWrite.NoAnswer].
     */
    suspend fun setupOptionsWrite(
        body: ai.ciris.mobile.shared.models.SetupOptionsBody,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.SetupOptionsWrite {
        val client = federationHttpClient()
        return try {
            val response = client.post("$nodeUrl/v1/setup/options") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(body.toJson().toString())
            }
            val raw = response.bodyAsText()
            val status = response.status.value
            val obj = try { Json.parseToJsonElement(raw) as? JsonObject } catch (e: Exception) { null }
            fun str(k: String) = (obj?.get(k) as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
            if (status in 200..299) {
                if (obj == null) ai.ciris.mobile.shared.models.SetupOptionsWrite.NoAnswer
                else ai.ciris.mobile.shared.models.SetupOptionsWrite.Kept(str("effective"))
            } else if (status in 400..499 && obj != null && str("reason_id") != null) {
                ai.ciris.mobile.shared.models.SetupOptionsWrite.Refused(
                    status = status,
                    reasonId = str("reason_id"),
                    field = str("field"),
                    text = str("text"),
                    relaysPerLayer = (obj["relays_per_layer"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                        .mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { p -> !p.isString }?.content?.toLongOrNull() },
                )
            } else if (status == 503 && obj != null && str("reason_id") != null) {
                // `setup_options_store_unavailable`: the node answered and kept nothing, so it is a refusal.
                ai.ciris.mobile.shared.models.SetupOptionsWrite.Refused(status, str("reason_id"), str("field"), str("text"), emptyList())
            } else {
                ai.ciris.mobile.shared.models.SetupOptionsWrite.NoAnswer
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            ai.ciris.mobile.shared.models.SetupOptionsWrite.NoAnswer
        } finally {
            client.close()
        }
    }

    private suspend fun agentVersionOrNull(client: io.ktor.client.HttpClient): String? = try {
        val response = client.get("$baseUrl/v1/system/health")
        if (response.status.value !in 200..299) null else {
            val root = Json.parseToJsonElement(response.bodyAsText()).jsonObject
            val data = root["data"]?.jsonObject ?: root
            data["version"]?.jsonPrimitive?.contentOrNull?.takeIf { compareVersions(it, "2.0.0") >= 0 }
        }
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        null
    }
    private val POLICY_RETRY_AFTER_CAP_MS = 5_000L

    /**
     * How long a 429 asked us to wait: the `Retry-After` header (seconds), else
     * the agent's body `retry_after`, else one second; clamped to
     * [1s, POLICY_RETRY_AFTER_CAP_MS] so a hostile or confused value cannot
     * stall chat opening.
     */
    private fun retryAfterMs(header: String?, body: String): Long {
        val seconds = header?.trim()?.toLongOrNull()
            ?: runCatching {
                Json.parseToJsonElement(body).jsonObject["retry_after"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()?.toLong()
            }.getOrNull()
            ?: 1L
        return (seconds * 1000L).coerceIn(1_000L, POLICY_RETRY_AFTER_CAP_MS)
    }

    override suspend fun getMessages(limit: Int): List<ChatMessage> {
        val method = "getMessages"
        // AGENT-only: GET /v1/agent/history is 404 on a bare node (no brain).
        if (nodeSkip(method)) return emptyList()
        val authHeaderValue = authHeader()
        logDebug(method, "Fetching messages: limit=$limit, hasAuthHeader=${authHeaderValue != null}, " +
                "tokenPresent=${accessToken != null}, tokenPreview=${maskToken(accessToken)}")

        return try {
            val response = agentApi.getHistoryV1AgentHistoryGet(limit, null, authHeaderValue)
            logDebug(method, "Response: status=${response.status}")

            // Every answer that is not a success, before the body is parsed: what the agent said travels with it.
            if (!response.success) throw answered(response, "API error: HTTP ${response.status}")

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")
            val messages = data.messages.map { msg ->
                ChatMessage(
                    id = msg.id,
                    text = msg.content,
                    type = when (msg.messageType) {
                        ai.ciris.api.models.ConversationMessage.MessageType.USER -> MessageType.USER
                        ai.ciris.api.models.ConversationMessage.MessageType.AGENT -> MessageType.AGENT
                        ai.ciris.api.models.ConversationMessage.MessageType.SYSTEM -> MessageType.SYSTEM
                        ai.ciris.api.models.ConversationMessage.MessageType.ERROR -> MessageType.ERROR
                        null -> if (msg.isAgent) MessageType.AGENT else MessageType.USER
                    },
                    timestamp = msg.timestamp,
                    reasoning = null
                )
            }
            logDebug(method, "Fetched ${messages.size} messages")
            messages
        } catch (e: Exception) {
            logException(method, e, "limit=$limit, is401=${(e as? AnsweredError)?.status == 401}, tokenPresent=${accessToken != null}, tokenPreview=${maskToken(accessToken)}")
            throw e
        }
    }

    /**
     * Does anything answer HTTP at [url]? ANY status counts, including 4xx and
     * 5xx: a first-run agent or a node mid-shutdown is still a live process
     * holding its files. A timeout counts too: a stopped loopback process
     * refuses the connection at once, so a probe that runs out of time reached
     * a live one (Codex, CIRISClient#316). Only a failed connection reads as gone.
     */
    suspend fun answersAt(url: String): Boolean {
        val client = agentHttpClient {
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 2_000
                connectTimeoutMillis = 1_000
            }
        }
        return try {
            client.get("$url/v1/system/health")
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            // The caller's own bound ran out (stopAttachedBackend's 30 s): that
            // says nothing about the backend, so it must not read as "gone"
            // (Codex, CIRISClient#316).
            throw e
        } catch (e: Exception) {
            ai.ciris.mobile.shared.platform.probeFailureMeansAlive(e)
        } finally {
            client.close()
        }
    }

    /**
     * Ask the backend at [url] to stop, via its localhost-only
     * `POST /v1/system/local-shutdown`. Reset on desktop calls this for an
     * ATTACHED local backend before deleting its home (stopAttachedBackend).
     *
     * Returns the HTTP status, or null when the connection failed, which is
     * expected: the server may die before it answers. The agent answers 409 or
     * 503 for "retry later", and a bare node without the route answers 404.
     */
    suspend fun postLocalShutdown(url: String = baseUrl): Int? {
        val method = "postLocalShutdown"
        logInfo(method, "Sending local-shutdown request to $url/v1/system/local-shutdown")
        val client = agentHttpClient {
            install(io.ktor.client.plugins.contentnegotiation.ContentNegotiation) { json(jsonConfig) }
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 3000
                connectTimeoutMillis = 2000
            }
        }
        return try {
            val status = client.post("$url/v1/system/local-shutdown") {
                authHeader()?.let { header("Authorization", it) }
            }.status.value
            logInfo(method, "local-shutdown at $url answered $status")
            status
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Expected — server dies before responding
            logInfo(method, "Server shutdown (expected error): ${e.message}")
            null
        } finally {
            client.close()
        }
    }

    // ─── OAuth linking (CIRISServer#432 / #448) ──────────────────────────────
    //
    // POST /v1/self/oauth-link. The node has served this route all along and
    // NOTHING called it — the generated `UsersApi.linkOauthAccount…` targets
    // `/v1/users/{id}/oauth-links`, which comes from the AGENT's spec and which
    // this node does not route. Two halves, each pointing at a counterpart that
    // did not exist.
    //
    // It takes an EMAIL, not a provider subject id. That distinction is the
    // whole reason the surface was unusable before: nobody can look up their own
    // Google `sub`, so a form asking for one is a form nobody can complete. An
    // address is the handle a person actually has. The node records it as a
    // provisioning slot and binds the verified pair on the next sign-in.
    /**
     * Pre-provision an OAuth sign-in for [email] on this node.
     *
     * Omit [waId] to target the node's owner — the case a person linking their
     * own account is in. Requires an owner session.
     *
     * Returns `true` when the node accepted the provisioning. The link itself
     * completes on the NEXT sign-in with that provider, which is why the node
     * answers `linked: false` here and says so in its `note`.
     */
    suspend fun preprovisionOAuthEmail(
        email: String,
        provider: String = "google",
        waId: String? = null,
    ): Boolean {
        val method = "preprovisionOAuthEmail"
        // Per-call client, matching every other hand-rolled route in this file
        // (`getAgentMode`, `postLocalShutdown`): there is no class-level
        // `httpClient` here, only `httpClientConfig`. My first version assumed
        // one and CI's Kotlin compile was the first thing to say otherwise.
        val client = agentHttpClient {
            install(io.ktor.client.plugins.contentnegotiation.ContentNegotiation) { json(jsonConfig) }
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 10000
                connectTimeoutMillis = 5000
            }
        }
        return try {
            val body = buildJsonObject {
                put("provider", provider)
                put("email", email)
                waId?.let { put("wa_id", it) }
            }
            val r = client.post("$baseUrl/v1/self/oauth-link") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            if (r.status.value in 200..299) {
                logInfo(method, "pre-provisioned $provider sign-in for an address on ${waId ?: "the owner"}")
                true
            } else {
                // Surface the node's typed reason rather than a status code: it
                // distinguishes "already has an identity" from "not the owner",
                // and those need different things from the person reading it.
                logInfo(method, "node refused the link: ${r.status.value} ${answerForLog(r.bodyAsText())}")
                false
            }
        } catch (e: Exception) {
            logInfo(method, "link request failed: ${e.message}")
            false
        } finally {
            client.close()
        }
    }

    // ─── Agent Mode (global) ─────────────────────────────────────────────────
    // GET/PUT /v1/system/agent-mode — drives federation transport posture.
    // Hand-rolled (not via SDK) because the route is newer than the SDK regen
    // cadence and uses an envelope distinct from the SuccessResponse default.

    /**
     * Fetch the current global [AgentMode] plus the disk facts that gate
     * SERVER eligibility.
     */
    suspend fun getAgentMode(): AgentModeStatus {
        val method = "getAgentMode"
        logDebug(method, "Fetching agent-mode from $baseUrl/v1/system/agent-mode")
        val client = agentHttpClient {
            install(io.ktor.client.plugins.contentnegotiation.ContentNegotiation) { json(jsonConfig) }
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 10000
                connectTimeoutMillis = 5000
            }
        }
        return try {
            val response = client.get("$baseUrl/v1/system/agent-mode") {
                authHeader()?.let { header("Authorization", it) }
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "Agent-mode fetch failed: ${response.status}")
            }
            parseAgentModeStatus(response.bodyAsText())
        } catch (e: Exception) {
            logException(method, e, "url=$baseUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Attempt to switch the global [AgentMode]. Handles the 400
     * INSUFFICIENT_DISK case as a typed [AgentModeChangeResult.InsufficientDisk]
     * so the UI can render an actionable inline message. Every other no is thrown with
     * its status, and no answer as what it was, so the two are never one (CSD-022).
     */
    suspend fun setAgentMode(mode: AgentMode): AgentModeChangeResult {
        val method = "setAgentMode"
        logInfo(method, "Setting agent-mode → ${mode.wire}")
        val client = agentHttpClient {
            install(io.ktor.client.plugins.contentnegotiation.ContentNegotiation) { json(jsonConfig) }
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 15000
                connectTimeoutMillis = 5000
            }
        }
        return try {
            val response = client.put("$baseUrl/v1/system/agent-mode") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("mode", mode.wire) })
            }
            val body = response.bodyAsText()
            val refused = if (response.status.value == 400) runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull() else null
            when {
                response.status.isSuccess() -> {
                    val root = Json.parseToJsonElement(body).jsonObject
                    val status = parseAgentModeStatus(body, asked = mode)
                    val requiresRestart = root["requires_restart"]?.jsonPrimitive?.booleanOrNull ?: true
                    AgentModeChangeResult.Success(status, requiresRestart)
                }
                (refused?.get("error") as? JsonPrimitive)?.contentOrNull == "INSUFFICIENT_DISK" -> {
                    val available = refused?.get("available_bytes")?.jsonPrimitive?.longOrNull ?: 0L
                    val required = refused?.get("required_bytes")?.jsonPrimitive?.longOrNull ?: 0L
                    AgentModeChangeResult.InsufficientDisk(available, required)
                }
                else -> throw answered(response, "Agent-mode change failed: ${response.status}")
            }
        } catch (e: Exception) {
            logException(method, e, "mode=${mode.wire}")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Decode an [AgentModeStatus] from a `{"data": {...}}`-wrapped response.
     * Used by both GET (envelope = SuccessResponse) and PUT (envelope adds
     * `requires_restart`). Tolerates an unwrapped `{...}` body for resilience.
     *
     * An answer that names no mode this app knows is no reading of the mode, so the GET fails (CSD-036). A PUT that was
     * accepted set the mode it [asked] for, whatever its answer repeats of it.
     */
    private fun parseAgentModeStatus(rawBody: String, asked: AgentMode? = null): AgentModeStatus {
        val root = Json.parseToJsonElement(rawBody).jsonObject
        val data = root["data"]?.jsonObject ?: root
        val named = AgentMode.fromWire(data["mode"]?.jsonPrimitive?.contentOrNull) ?: asked
            ?: throw IllegalStateException("the agent-mode answer names no mode this app knows")
        return AgentModeStatus(
            mode = named,
            availableDiskBytes = data["available_disk_bytes"]?.jsonPrimitive?.longOrNull,
            serverMinimumDiskBytes = data["server_minimum_disk_bytes"]?.jsonPrimitive?.longOrNull,
            serverEligible = data["server_eligible"]?.jsonPrimitive?.booleanOrNull,
            dataDir = data["data_dir"]?.jsonPrimitive?.contentOrNull ?: "",
        )
    }

    // ─── Federation surface (/v1/federation/*) ───────────────────────────────
    //
    // Served NATIVELY by the local ciris-server node (:4243) — the Python
    // duplicate routes on the agent (:8080) were deleted in the 2.9.7 DRY
    // purge. The node exposes: announce, node-code, peering, peers,
    // peers/{key_id}, self-key-record, conformance, adopt-scrubbed — and,
    // since ciris-server 0.5.115 (CIRISServer#261), the seven the purge
    // deleted from the agent: peers/{key_id}/sas (GET + PUT),
    // peers/{key_id}/trust, peers/{key_id}/appearance
    // (src/federation_peers.rs router), identity, metrics,
    // content/{content_id} and events/{channel} (src/federation_surface.rs
    // router). Every method below calls the node; none is disabled.
    //
    // What is still missing is narrower than a route (CSD-104 §3b):
    // appearance cannot set a display name (`alias_override` is always null),
    // there is no distinct SAS-mismatch record, and the peer list carries no
    // verification state (CIRISServer#684); the SAS for a person is derived
    // over node × person, not person × person (CIRISServer#683).

    /**
     * Short-lived Ktor client for one direct-HTTP request. Mirrors the
     * pattern used by [getAgentMode] / [getSystemStatus] — created per-call
     * so a stuck request never poisons unrelated traffic.
     */
    // Default timeout suits quick federation GETs. Touch-gated ceremony calls
    // (provision-holder / family cosign) pass a LONG timeout: slot 9c with touch
    // policy ALWAYS needs a physical touch per Ed25519 sign, and provisioning does
    // three (USB ML-DSA wrap-challenge, holder record, custody attestation) — each
    // a session-open + PIN + human-touch-wait + sign round-trip. 30s is far too
    // short for three human touches; the request (and idle socket) must wait.
    private fun federationHttpClient(
        requestTimeoutMillis: Long = 30_000,
    ): io.ktor.client.HttpClient =
        agentHttpClient {
            install(io.ktor.client.plugins.contentnegotiation.ContentNegotiation) { json(jsonConfig) }
            install(io.ktor.client.plugins.HttpTimeout) {
                this.requestTimeoutMillis = requestTimeoutMillis
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = requestTimeoutMillis
            }
        }

    /** The ring stream is reopened after this long with nothing on it. */
    private val RING_STREAM_QUIET_MS = 120_000L
    /** How many pages of the room list are read for live calls: a bound, so a list that never ends is not read forever. */
    private val LIVE_CALL_PAGES = 20

    /** A streamed upload fails only when nothing moves for this long. */
    private val UPLOAD_STALL_MS = 120_000L

    /**
     * How long `POST /v1/chat` waits, and an invitation into a group. The node may itself wait 30 s inside either for the
     * other person's keys, so at the general 30 s the app always gave up first and the reason never arrived (CIRISClient#646).
     */
    private val START_CHAT_TIMEOUT_MS = 90_000L

    /** One attempt to reach a person, named in both sides' logs. The node reads it for tracing and nothing else. */
    private val REQUEST_ID_HEADER = "x-ciris-request-id"

    /** How long add-device calls wait: past the node's own 30 s wait for an owner route. */
    private val ADD_DEVICE_TIMEOUT_MS = 45_000L

    /** Timeout for touch-gated YubiKey ceremony calls (3 touches × human latency). */
    private val ceremonyTimeoutMillis: Long = 180_000

    /** A final-genesis sign is one touch per item a holder owes (round one: 3 rows + a record and a grant per serve node). */
    private val finalGenesisSignTimeoutMillis: Long = 600_000

    /**
     * Decode the ``{"data": <T>}`` envelope used by every federation
     * route. Tolerates an unwrapped ``<T>`` for resilience the same way
     * [parseAgentModeStatus] does.
     */
    private inline fun <reified T> decodeFederationEnvelope(
        rawBody: String,
        deserializer: kotlinx.serialization.KSerializer<T>,
    ): T {
        val root = Json.parseToJsonElement(rawBody).jsonObject
        val dataElement = root["data"] ?: root
        return jsonConfig.decodeFromString(deserializer, dataElement.toString())
    }

    // ─── GRADED ENFORCEMENT LADDER (/v1/admin/*) — CIRISServer #346/#361/#375 ───
    //
    // The owner's actual recourse against an admitted-but-hostile peer, in
    // src/admin_ops.rs. Every mutating call is preview → commit-with-hash: the
    // hash covers the normalized selection AND the exact row-id set it returned,
    // so what was previewed is what executes and anything else is refused with
    // `preview_hash_mismatch`. `{delegation_id, reason}` are mandatory in every
    // tombstone; the route refuses without them.
    //
    // A REFUSAL IS RETURNED, NOT THROWN. Its `{id, text}` message is the whole
    // point of these routes — "this reaches X and does not reach Y" — and a
    // client that turned a 403 into a bare exception would throw away the
    // sentence the operator needs. Only transport/parse faults throw.

    /** Parse the shared `{refused, refusal, message:{id,text}, …}` refusal body. */
    private fun parseAdminRefusal(raw: String, status: HttpStatusCode): AdminRefusal =
        try {
            jsonConfig.decodeFromString(AdminRefusal.serializer(), raw)
        } catch (e: Exception) {
            // A body this module did not author (a proxy's 502 page, an empty
            // 500). Named as its own refusal token rather than mislabelled as
            // one of the ladder's — an unparsed refusal is a distinct fact.
            //
            // The synthesized text carries NO status code: the bundle entry it
            // resolves to could not carry one, and a fallback that says more
            // than its translation would make the sentence change with the
            // reader's language. The status goes to the log instead.
            logWarn("parseAdminRefusal", "unparsable refusal body (${status.value}): ${e.message}")
            AdminRefusal(
                refusal = "unparsable_response",
                message = AdminMessage(
                    id = "moderation.ladder.unparsable_response",
                    text = "The node answered with a body this app could not read.",
                ),
            )
        }

    /**
     * **The blast-radius check** — `POST {nodeUrl}/v1/admin/preview`.
     *
     * Read-only. Returns the exact row set a commit would act on, the per-key
     * counts, whether the page was truncated, where the time window was actually
     * enforced, and the SELECTION HASH the commit must present.
     */
    suspend fun adminPreview(
        selection: AdminSelectionDto,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): AdminPreviewOutcome {
        val method = "adminPreview"
        logInfo(method, "POST $nodeUrl/v1/admin/preview")
        val client = federationHttpClient()
        return try {
            val bodyText = jsonConfig.encodeToString(AdminSelectionDto.serializer(), selection)
            val response = client.post("$nodeUrl/v1/admin/preview") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                AdminPreviewOutcome.Refused(
                    response.status.value,
                    parseAdminRefusal(raw, response.status),
                )
            } else {
                AdminPreviewOutcome.Ok(
                    jsonConfig.decodeFromString(AdminPreviewResponse.serializer(), raw),
                )
            }
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Commit one rung of the ladder — `POST {nodeUrl}{op.route}`.
     *
     * [op] carries the route, as the node's operations catalogue states it
     * (`GET /v1/operations`), so a caller cannot send a tier-4 body down a
     * tier-0 door and never builds a URL from an op name. [request] must carry
     * the selection that was PREVIEWED together with the hash that preview
     * returned; passing the form's current selection instead is exactly what
     * the hash exists to refuse.
     */
    suspend fun adminLadderCommit(
        op: ai.ciris.mobile.shared.models.LadderRung,
        request: AdminLadderCommitRequest,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): AdminOpOutcome {
        val method = "adminLadderCommit"
        logInfo(
            method,
            "POST $nodeUrl${op.route} op=${op.op} tier=${op.tier} scope=${op.scope} " +
                "hash=${request.selectionHash.take(12)}…",
        )
        val client = federationHttpClient()
        return try {
            val bodyText = jsonConfig.encodeToString(
                AdminLadderCommitRequest.serializer(),
                request,
            )
            val response = client.post("$nodeUrl${op.route}") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                AdminOpOutcome.Refused(
                    response.status.value,
                    parseAdminRefusal(raw, response.status),
                )
            } else {
                AdminOpOutcome.Ok(jsonConfig.decodeFromString(AdminOpResponse.serializer(), raw))
            }
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, route=${op.route}")
            throw e
        } finally {
            client.close()
        }
    }

    // ── The node's catalogues (CSD-065 / CSD-090; CIRISClient#108, #109) ──
    //
    // Both routes are ungated and node-owned, so they go to the NODE URL and
    // carry no token. A 404 raises [RouteNotOnThisHost] (an older node: the
    // caller names its fallback); anything else that is not a 200 raises with
    // the status, so a failed read is never an empty catalogue.

    /** `GET {nodeUrl}/v1/vocabulary` — every enumerable wire vocabulary. */
    suspend fun getVocabulary(
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.NodeVocabulary {
        val method = "getVocabulary"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/vocabulary")
            val raw = response.bodyAsText()
            if (response.status == HttpStatusCode.NotFound) throw RouteNotOnThisHost("/v1/vocabulary")
            if (!response.status.isSuccess()) {
                throw answered(response, "vocabulary read failed: ${response.status}")
            }
            ai.ciris.mobile.shared.models.NodeVocabulary(
                jsonConfig.decodeFromString<Map<String, Map<String, List<String>>>>(raw),
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /** `GET {nodeUrl}/v1/operations` — the graded-act ladder, as the node states it. */
    suspend fun getOperations(
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.OperationsCatalogue {
        val method = "getOperations"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/operations")
            val raw = response.bodyAsText()
            if (response.status == HttpStatusCode.NotFound) throw RouteNotOnThisHost("/v1/operations")
            if (!response.status.isSuccess()) {
                throw answered(response, "operations read failed: ${response.status}")
            }
            jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.OperationsCatalogue.serializer(), raw)
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Federation identity card — local agent's signer_key_id, crate
     * version, peer counts, and advertised capabilities.
     *
     * Hits ``GET /v1/federation/identity`` on the LOCAL NODE (:4243) — served natively since ciris-server 0.5.115 (CIRISServer#261/#920).
     */
    suspend fun getFederationIdentity(): FederationIdentity {
        val method = "getFederationIdentity"
        logDebug(method, "GET $LOCAL_NODE_URL/v1/federation/identity")
        val client = federationHttpClient()
        return try {
            val response = client.get("$LOCAL_NODE_URL/v1/federation/identity") {
                authHeader()?.let { header("Authorization", it) }
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "Federation identity fetch failed: ${response.status}")
            }
            decodeFederationEnvelope(response.bodyAsText(), FederationIdentity.serializer())
        } catch (e: Exception) {
            logException(method, e, "url=$LOCAL_NODE_URL")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * This device's own key id, as ``GET /v1/federation/identity`` names it; null when the answer says that the device has
     * none it can read. Nothing else of the answer is asked for, so one without the peer counts, which only the device's
     * operator is sent, names the key like any other (CSD-046, CSD-051).
     */
    suspend fun getFederationSignerKeyId(): String? {
        val method = "getFederationSignerKeyId"
        logDebug(method, "GET $LOCAL_NODE_URL/v1/federation/identity")
        val client = federationHttpClient()
        return try {
            val response = client.get("$LOCAL_NODE_URL/v1/federation/identity") {
                authHeader()?.let { header("Authorization", it) }
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "Federation identity fetch failed: ${response.status}")
            }
            val named = decodeFederationEnvelope(response.bodyAsText(), JsonObject.serializer()).getValue("signer_key_id")
            named.jsonPrimitive.contentOrNull?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            logException(method, e, "url=$LOCAL_NODE_URL")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * List local peers (canonical + organic). Optional filters:
     *  - [canonicalOnly]: restrict to canonical (rock-solid) peers.
     *  - [trust]: restrict to one [PeerTrustState] vocabulary value.
     *
     * Hits ``GET /v1/federation/peers`` on the LOCAL NODE (:4243) —
     * the ciris-server substrate serves the peer list natively. The
     * node ignores ``canonical_only``/``trust`` query params, so both
     * filters are applied client-side after decode.
     */
    suspend fun listFederationPeers(
        canonicalOnly: Boolean? = null,
        trust: PeerTrustState? = null,
    ): FederationPeerListResponse {
        // The filters are this app's, so every caller shares the one request (OpenReads) and filters its own copy.
        var peers = openReads.join("GET /v1/federation/peers", LOCAL_NODE_URL, accessToken) { readFederationPeers() }
        if (canonicalOnly == true) peers = peers.filter { it.canonical }
        if (trust != null) peers = peers.filter { it.trust == trust }
        return FederationPeerListResponse(peers = peers, total = peers.size)
    }

    private suspend fun readFederationPeers(): List<LocalPeerState> {
        val method = "listFederationPeers"
        logDebug(method, "GET $LOCAL_NODE_URL/v1/federation/peers")
        val client = federationHttpClient()
        return try {
            val response = client.get("$LOCAL_NODE_URL/v1/federation/peers") {
                authHeader()?.let { header("Authorization", it) }
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "Federation peer list failed: ${response.status}")
            }
            decodeFederationEnvelope(response.bodyAsText(), FederationPeerListResponse.serializer()).peers
        } catch (e: Exception) {
            logException(method, e, "url=$LOCAL_NODE_URL")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Fetch one peer's [LocalPeerState].
     *
     * Hits ``GET /v1/federation/peers/{keyId}`` on the LOCAL NODE
     * (:4243). Surfaces 404 (peer unknown locally) as an exception;
     * the caller decides whether to retry or render a not-found shell.
     *
     * NOTE: the node does not enrich with the Edge per-medium
     * reachability snapshot the brain route used to add, so
     * [FederationPeerDetailResponse.reachability] may be null/empty —
     * the UI already renders that as "unknown".
     */
    suspend fun getFederationPeer(keyId: String): FederationPeerDetailResponse {
        val method = "getFederationPeer"
        logDebug(method, "GET $LOCAL_NODE_URL/v1/federation/peers/$keyId")
        val client = federationHttpClient()
        return try {
            val response = client.get("$LOCAL_NODE_URL/v1/federation/peers/$keyId") {
                authHeader()?.let { header("Authorization", it) }
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "Federation peer fetch failed: ${response.status} for $keyId")
            }
            decodeFederationEnvelope(response.bodyAsText(), FederationPeerDetailResponse.serializer())
        } catch (e: Exception) {
            logException(method, e, "keyId=$keyId")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Fetch the Signal-style SAS (5 words + 6 digits) for verifying a
     * peer's pubkey out-of-band.
     *
     * Hits ``GET /v1/federation/peers/{keyId}/sas`` on the LOCAL NODE (:4243) — served natively since ciris-server 0.5.115 (CIRISServer#261/#920)
     * (GET is byte-identical to Edge PyO3 ``peer_sas``, test-proven upstream).
     */
    suspend fun getFederationPeerSAS(keyId: String): FederationPeerSASResponse {
        val method = "getFederationPeerSAS"
        logDebug(method, "GET $LOCAL_NODE_URL/v1/federation/peers/$keyId/sas")
        val client = federationHttpClient()
        return try {
            val response = client.get("$LOCAL_NODE_URL/v1/federation/peers/$keyId/sas") {
                authHeader()?.let { header("Authorization", it) }
            }
            if (!response.status.isSuccess()) {
                // CSD-104: keep the node's `error` id — a 404 `PEER_SAS_UNAVAILABLE`
                // (key not in the directory) and a bare 404 (no route) have
                // opposite meanings, and a flattened message loses which.
                throw NodeRefusal.fromBody(response.status.value, response.bodyAsText())
            }
            decodeFederationEnvelope(response.bodyAsText(), FederationPeerSASResponse.serializer())
        } catch (e: Exception) {
            logException(method, e, "keyId=$keyId")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Update the [PeerTrustState] on a known peer.
     *
     * Hits ``PUT /v1/federation/peers/{keyId}/trust`` on the LOCAL NODE (:4243) — served natively since ciris-server 0.5.115 (CIRISServer#261/#920)
     * (owner-gated like /v1/config writes; sideband persists as signed
     * config:v1 CEG rows, so it replicates like all config).
     *
     * A 200 can say that the word was not kept: `block.label_kept: false`, for a person's id (server 0.7.8). It says no
     * only where it is sent.
     */
    suspend fun setFederationPeerTrust(
        keyId: String,
        trust: PeerTrustState,
        /** With `blocked`: refuse the person, and leave the chat with them. Only where the device names `peer:block`. */
        refuse: Boolean = false,
    ): PeerTrustAnswer {
        val method = "setFederationPeerTrust"
        logInfo(method, "PUT $LOCAL_NODE_URL/v1/federation/peers/$keyId/trust → ${trust.wire}")
        val client = federationHttpClient()
        return try {
            val response = client.put("$LOCAL_NODE_URL/v1/federation/peers/$keyId/trust") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(jsonConfig.encodeToString(
                    FederationPeerTrustUpdateRequest.serializer(),
                    FederationPeerTrustUpdateRequest(trust = trust, refuse = true.takeIf { refuse }),
                ))
            }
            if (!response.status.isSuccess()) {
                // CSD-104: a mismatch's first write is this one, and its refusal
                // has a remedy (owner / directory / route) only if the status and
                // body survive — a flattened message renders as a generic failure.
                throw NodeRefusal.fromBody(response.status.value, response.bodyAsText())
            }
            val body = response.bodyAsText()
            val block = (jsonConfig.parseToJsonElement(body) as? JsonObject)?.get("block") as? JsonObject
            PeerTrustAnswer(
                peer = decodeFederationEnvelope(body, LocalPeerState.serializer()),
                labelKept = (block?.get("label_kept") as? JsonPrimitive)?.booleanOrNull != false,
                block = block?.let { jsonConfig.decodeFromJsonElement(ai.ciris.mobile.shared.models.federation.BlockAnswer.serializer(), it) },
            )
        } catch (e: Exception) {
            logException(method, e, "keyId=$keyId, trust=${trust.wire}")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Update the local-user [PeerAppearance] on a known peer.
     *
     * Hits ``PUT /v1/federation/peers/{keyId}/appearance`` on the LOCAL NODE (:4243) — served natively since ciris-server 0.5.115 (CIRISServer#261/#920).
     */
    suspend fun setFederationPeerAppearance(
        keyId: String,
        appearance: PeerAppearance,
    ): LocalPeerState {
        val method = "setFederationPeerAppearance"
        logInfo(method, "PUT $LOCAL_NODE_URL/v1/federation/peers/$keyId/appearance")
        val client = federationHttpClient()
        return try {
            val response = client.put("$LOCAL_NODE_URL/v1/federation/peers/$keyId/appearance") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(jsonConfig.encodeToString(
                    FederationPeerAppearanceUpdateRequest.serializer(),
                    FederationPeerAppearanceUpdateRequest(appearance = appearance),
                ))
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "Federation peer appearance update failed: ${response.status} for $keyId")
            }
            decodeFederationEnvelope(response.bodyAsText(), LocalPeerState.serializer())
        } catch (e: Exception) {
            logException(method, e, "keyId=$keyId")
            throw e
        } finally {
            client.close()
        }
    }

    // ── CSD-104 · Verify someone's key (the peer detail's SAS ceremony) ────
    /**
     * Record the outcome of the out-of-band SAS comparison.
     *
     * Hits ``PUT /v1/federation/peers/{keyId}/sas`` `{"verified": bool}` on the
     * LOCAL NODE (CIRISServer `src/federation_peers.rs:784-823`). Owner session
     * on an owner-bound node; the row is a `config:*` sideband authored at
     * `cohort_scope: self`, so nobody but this node sees it. `false` clears
     * `verified_at` — it is what both a withdrawal and a mismatch write
     * (CSD-104 §3b, issue A). A refusal is thrown as a [NodeRefusal] so the
     * 403 (not the owner) and the 404 (`PEER_NOT_FOUND`) stay distinguishable.
     */
    suspend fun setFederationPeerSASVerified(
        keyId: String,
        verified: Boolean,
    ): ai.ciris.mobile.shared.models.federation.FederationPeerSASUpdateResponse {
        val method = "setFederationPeerSASVerified"
        logInfo(method, "PUT $LOCAL_NODE_URL/v1/federation/peers/$keyId/sas → verified=$verified")
        val client = federationHttpClient()
        return try {
            val response = client.put("$LOCAL_NODE_URL/v1/federation/peers/$keyId/sas") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(jsonConfig.encodeToString(
                    ai.ciris.mobile.shared.models.federation.FederationPeerSASUpdateRequest.serializer(),
                    ai.ciris.mobile.shared.models.federation.FederationPeerSASUpdateRequest(verified = verified),
                ))
            }
            if (!response.status.isSuccess()) {
                throw NodeRefusal.fromBody(response.status.value, response.bodyAsText())
            }
            decodeFederationEnvelope(
                response.bodyAsText(),
                ai.ciris.mobile.shared.models.federation.FederationPeerSASUpdateResponse.serializer(),
            )
        } catch (e: Exception) {
            logException(method, e, "keyId=$keyId, verified=$verified")
            throw e
        } finally {
            client.close()
        }
    }
    // ── end CSD-104 ────────────────────────────────────────────────────────

    // ═══════════════════════════════════════════════════════════════════════
    // Contacts + user-to-user chat (src/contacts_chat.rs)
    //
    // ALL five routes are owner-session gated (SYSTEM_ADMIN + FullAccess on an
    // owner-BOUND node) and every refusal carries `{error, reason_id}`. The id
    // is the difference between remedies that point in opposite directions —
    // `contacts.unknown_fed_id` means "admit the key first", while
    // `contacts.store_unavailable` means "go look at the node" — so these
    // methods throw [NodeRefusal] with the id intact rather than a flattened
    // sentence. Bodies are BARE JSON, not the federation `{data: …}` envelope.
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Build the typed refusal for a non-2xx `{error, reason_id}` body.
     *
     * Tolerates a body that is not that shape (a proxy's HTML 502, an empty
     * 401): [NodeRefusal.reasonId] is then null and the caller falls back to the
     * status, which is still a better answer than a parse exception.
     */
    private fun nodeRefusal(
        method: String,
        status: HttpStatusCode,
        raw: String,
        retryAfter: String? = null,
        logBody: Boolean = true,
    ): NodeRefusal {
        val refusal = NodeRefusal.fromBody(status.value, raw, NodeRefusal.retryAfterSeconds(retryAfter))
        // A holder act's refusal detail can name the holder's token label: status and id only.
        logError(method, "status=$status reason_id=${refusal.reasonId ?: "<none>"}" + if (logBody) " answer=${answerForLog(raw)}" else "")
        return refusal
    }

    // CONTACTS/CHAT FOLLOW THE ACTIVE NODE (codex, #464 sweep 6): these FIVE
    // methods — and only these — build their URLs from the MUTABLE baseUrl that
    // NodeSwitcherViewModel.switchTo() updates. The compile-time LOCAL_NODE_URL
    // here meant the app could display the switched node's mode and token while
    // listing LOCAL contacts and committing messages into LOCAL rooms — a
    // wrong-node send, and an attestation is irreversible. In node mode baseUrl
    // defaults to the same 127.0.0.1:4243, so unswitched behavior is unchanged.
    // The local-only surfaces above (claim, setup, owned-nodes) deliberately
    // keep LOCAL_NODE_URL: they must address the node PHYSICALLY HERE even
    // while the UI is switched elsewhere.
    /**
     * The owner's contacts — every federation identity this node holds a
     * `consent:replication:v1` grant to, with the derived pair-chat id.
     *
     * Hits ``GET /v1/contacts`` on the LOCAL NODE. The set is persist's
     * revocation-FOLDED consent peer set, so a withdrawn grant is already gone
     * and "un-contacting" needs no second call.
     *
     * Callers that ask while a request for it is open share that request ([OpenReads]).
     */
    suspend fun listContacts(nodeUrl: String = LOCAL_NODE_URL): ContactListResponse =
        openReads.join("GET /v1/contacts", nodeUrl, accessToken) { readContacts(nodeUrl) }

    private suspend fun readContacts(nodeUrl: String): ContactListResponse {
        // THE NODE URL, NOT baseUrl (CSD-005). `/v1/contacts` is the node's;
        // read at `$baseUrl` it was charged to the agent front door by the
        // route gate and, on a with-AI install, asked of the agent
        // (CIRISAgent#1213). The caller names the node, as the add, the code
        // and the removal already do.
        val method = "listContacts"
        logInfo(method, "GET $nodeUrl/v1/contacts")
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/contacts") {
                authHeader()?.let { header("Authorization", it) }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            val decoded = jsonConfig.decodeFromString(ContactListResponse.serializer(), raw)
            logInfo(method, "${decoded.contacts.size} contact(s) of ${decoded.total}")
            // Whether each row carries `display_name` at all is what says this node serves names (#380).
            val served = ai.ciris.mobile.shared.models.federation.servedMember(raw, "contacts", "display_name")
            decoded.copy(contacts = decoded.contacts.mapIndexed { i, c -> c.withServedName().copy(nameServed = served.getOrNull(i) == true) })
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    // The drive plane (CIRISServer 0.5.215, src/drive.rs)
    //
    // One door writes a file at a cohort, one listing covers everything this
    // person can reach, and notes are self-chat. Owner-session gated, bare JSON,
    // and ALWAYS THE NODE: every route here is the node's (`src/drive.rs`), and
    // an agent at the api base does not serve them (CIRISAgent#1213), so each
    // call takes `nodeUrl` — the active node, like contacts — never `$baseUrl`.
    // Refusals are `{error: <id>, detail}`, which NodeRefusal.fromBody reads as
    // the id and the node's English. `ClientDrive` binds these to `DriveApi`.
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * `GET /v1/drive`: with no [cohort], the WHOLE drive (every room this
     * person is admitted to); `self` alone; or ONE family or community room,
     * for which the node requires [roomId] (`drive.family_id_required` /
     * `drive.community_id_required`, `src/drive.rs` `room_for`, 0.5.217 and
     * 0.5.218 alike). A [roomId] without `family` / `community` would be
     * dropped by the node without a word, so it is refused here instead.
     * [limit] is ONE budget across every room listed (self rows first), so a
     * caller that wants a later room walks [after] = the last page's `resume`.
     */
    suspend fun readDrive(cohort: String?, roomId: String?, limit: Int, nodeUrl: String, after: String? = null): DriveListing {
        val method = "readDrive"
        require(roomId == null || cohort == "family" || cohort == "community") {
            "a drive room needs its cohort (family | community); cohort=$cohort would ignore room_id=$roomId"
        }
        val page = buildList {
            cohort?.let { add("cohort=${it.encodeURLParameter()}") }
            roomId?.let { add("room_id=${it.encodeURLParameter()}") }
            add("limit=$limit")
            after?.let { add("after=${it.encodeURLParameter()}") }
        }.joinToString("&")
        logInfo(method, "GET $nodeUrl/v1/drive?$page")
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/drive?$page") {
                authHeader()?.let { header("Authorization", it) }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            jsonConfig.decodeFromString(DriveListing.serializer(), raw).also {
                logInfo(method, "${it.entries.size} file(s) across ${it.rooms.size} room(s)")
            }
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * The query every per-file drive route takes (`FileQuery`, CIRISServer
     * `src/drive.rs`, the same on 0.5.217 and 0.5.218): `cohort` ALWAYS, and
     * `room_id` (the family id, or the community room) for a family or
     * community file. Never left to the node's default: `Cohort::parse` reads
     * a missing cohort as `self`, so a family file asked without one is looked
     * for in the self room and answered `404 drive.not_in_room`. A `self` file
     * names no room: the room IS the owner, and the node ignores one.
     */
    /**
     * `DELETE /v1/files/{id}`: the author's withdraw (CSD-007 §3.2). The node reads no
     * query; the one sent is ignored. Author only; a refusal comes back as a
     * [NodeRefusal] with the node's id.
     *
     * Rename, move and replace are not here: the node answers 501
     * `files.revision_awaits_persist` to all three, so the client calls none of them.
     */
    suspend fun withdrawFile(
        attestationId: String,
        cohort: String,
        roomId: String?,
        nodeUrl: String,
    ) {
        val method = "withdrawFile"
        val base = "$nodeUrl/v1/files/${attestationId.encodeURLPathPart()}"
        val client = federationHttpClient()
        try {
            val response = client.delete("$base?${fileQuery(cohort, roomId)}") {
                authHeader()?.let { header("Authorization", it) }
            }
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, response.bodyAsText())
            logInfo(method, "ok ${attestationId.take(16)}…")
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    internal fun fileQuery(cohort: String, roomId: String?): String = buildList {
        add("cohort=${cohort.encodeURLParameter()}")
        if (cohort != "self") roomId?.takeIf { it.isNotBlank() }?.let { add("room_id=${it.encodeURLParameter()}") }
    }.joinToString("&")

    /**
     * `GET /v1/files/{id}?cohort=…&room_id=…` ([fileQuery]). A 409
     * `drive.not_fetched` (on another device) and a 403 `drive.not_granted`
     * come back as [NodeRefusal]s with the id intact: they are true answers,
     * not failures, and the UI says them in words.
     */
    suspend fun readFile(attestationId: String, cohort: String, roomId: String?, nodeUrl: String): OpenedFile {
        val method = "readFile"
        val url = "$nodeUrl/v1/files/${attestationId.encodeURLPathPart()}?${fileQuery(cohort, roomId)}"
        logInfo(method, "GET $url")
        val client = federationHttpClient()
        return try {
            val response = client.get(url) { authHeader()?.let { header("Authorization", it) } }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            jsonConfig.decodeFromString(OpenedFile.serializer(), raw)
        } catch (e: Exception) {
            logException(method, e, "attestation=$attestationId")
            throw e
        } finally {
            client.close()
        }
    }

    // ── Files on an edition-2 node (CIRISServer 0.6, rev 17 / REV9 §2.3) ──────
    //
    // 0.6 has no drive object: a file is a `file:v1` row in a room, its bytes
    // one blob at the row's digest, at most 1 MiB (`files_chunked_not_served`
    // past that). `ClientDrive` maps these onto the 0.5 models when the node
    // reports `edition: 2`; nothing else calls them. None of these bodies is
    // wrapped in `data`.

    /** `GET /v1/drive` on 0.6: the person's self rooms and their live file rows. */
    suspend fun readDriveV62(nodeUrl: String): ai.ciris.mobile.shared.models.drive.V62Drive =
        getV62("readDriveV62", "$nodeUrl/v1/drive", ai.ciris.mobile.shared.models.drive.V62Drive.serializer())

    /** `GET /v1/chat/{room}/files`: the room's file rows, live or not. */
    suspend fun listRoomFilesV62(roomId: String, nodeUrl: String): ai.ciris.mobile.shared.models.drive.V62RoomFiles =
        // An open chat reads them with every quiet read, and again as it opens, sends or closes the files panel, which
        // reads them too: one open at a time (OpenReads). Never one from before a flag, a reveal, an upload or a removal.
        openReads.join("GET /v1/chat/$roomId/files", nodeUrl, accessToken) {
            getV62("listRoomFilesV62", "$nodeUrl/v1/chat/${roomId.encodeURLPathPart()}/files",
                ai.ciris.mobile.shared.models.drive.V62RoomFiles.serializer())
        }

    /** `GET /v1/files/{row}` on 0.6: the row found in any room the person is in, with its bytes. */
    suspend fun readFileV62(attestationId: String, nodeUrl: String): ai.ciris.mobile.shared.models.drive.V62FileBytes =
        getV62("readFileV62", "$nodeUrl/v1/files/${attestationId.encodeURLPathPart()}",
            ai.ciris.mobile.shared.models.drive.V62FileBytes.serializer())

    /**
     * `GET /v1/files/{row}/meta`: the file's row without its bytes, found in any room
     * the person is in. The same members as a row of the listing (CSD-007 §3.2).
     */
    suspend fun readFileMetaV62(attestationId: String, nodeUrl: String): ai.ciris.mobile.shared.models.drive.V62FileRow =
        getV62("readFileMetaV62", "$nodeUrl/v1/files/${attestationId.encodeURLPathPart()}/meta",
            ai.ciris.mobile.shared.models.drive.V62FileRow.serializer())

    /**
     * `POST /v1/chat/{room}/files {name, format, data_base64}` → 201, or, with
     * [roomId] null, `POST /v1/files` with no `community_id`: the person's self
     * room, which the node founds on the first write (CIRISServer ec8ba2e1).
     */
    suspend fun writeRoomFileV62(
        roomId: String?,
        name: String,
        format: String,
        dataBase64: String,
        nodeUrl: String,
    ): ai.ciris.mobile.shared.models.drive.V62FileWritten {
        val method = "writeRoomFileV62"
        val url = if (roomId == null) "$nodeUrl/v1/files" else "$nodeUrl/v1/chat/${roomId.encodeURLPathPart()}/files"
        logInfo(method, "POST $url format=$format b64=${dataBase64.length}")
        val client = federationHttpClient()
        return try {
            val response = client.post(url) {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("name", JsonPrimitive(name))
                    put("format", JsonPrimitive(format))
                    put("data_base64", JsonPrimitive(dataBase64))
                }.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.drive.V62FileWritten.serializer(), raw)
        } catch (e: Exception) {
            logException(method, e, "room=$roomId")
            throw e
        } finally {
            client.close()
        }
    }

    private suspend fun <T> getV62(method: String, url: String, serializer: kotlinx.serialization.KSerializer<T>): T {
        logInfo(method, "GET $url")
        val client = federationHttpClient()
        return try {
            val response = client.get(url) { authHeader()?.let { header("Authorization", it) } }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            jsonConfig.decodeFromString(serializer, raw)
        } catch (e: Exception) {
            logException(method, e, "url=$url")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * `GET /v1/files/{id}/custody?cohort=…&room_id=…` (CSD-107): which of the
     * person's devices the file is on. The per-file query every drive route
     * takes ([fileQuery]). The NODE's route, like every drive route, so it
     * goes to [nodeUrl], never `$baseUrl`.
     *
     * The route is in CIRISServer v0.5.218 (`src/drive.rs` `file_custody`),
     * which is TAGGED (405acc17) but not released: no GitHub release and no
     * PyPI 0.5.218 as of 2026-10-01; the latest release is 0.5.217, which
     * does not mount it and answers a bare 404. The caller reads that 404 as
     * "this node is too old" ([FileCustody] is parsed leniently, so a field
     * the release adds or renames does not break the read).
     */
    suspend fun readFileCustody(attestationId: String, cohort: String, roomId: String?, nodeUrl: String): FileCustody {
        val method = "readFileCustody"
        val url = "$nodeUrl/v1/files/${attestationId.encodeURLPathPart()}/custody?${fileQuery(cohort, roomId)}"
        logInfo(method, "GET $url")
        val client = federationHttpClient()
        return try {
            val response = client.get(url) { authHeader()?.let { header("Authorization", it) } }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            FileCustody.fromWire(jsonConfig.parseToJsonElement(raw).jsonObject).also {
                logInfo(method, "devices=${it.devices.size}/${it.devicesTotal} held_here=${it.heldHere} receipts=${it.receiptsSupported}")
            }
        } catch (e: Exception) {
            logException(method, e, "attestation=$attestationId")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * 0.6 `GET /v1/files/{id}/custody` (CSD-107 §3.1): no query (the node reads
     * none), owner bearer, the node's own route. A refusal is [nodeRefusal]; an
     * empty 404 is the caller's "not served", a 404 with a body is a refusal.
     */
    suspend fun readFileCustodyV62(attestationId: String, nodeUrl: String): FileCustodyV62 {
        val method = "readFileCustodyV62"
        val url = "$nodeUrl/v1/files/${attestationId.encodeURLPathPart()}/custody"
        logInfo(method, "GET $url")
        val client = federationHttpClient()
        return try {
            val response = client.get(url) { authHeader()?.let { header("Authorization", it) } }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            FileCustodyV62.fromWire(jsonConfig.parseToJsonElement(raw).jsonObject).also {
                logInfo(method, "devices=${it.devices.size} copies_here=${it.copiesHere}")
            }
        } catch (e: Exception) {
            logException(method, e, "attestation=$attestationId")
            throw e
        } finally {
            client.close()
        }
    }

    /** `POST /v1/files`. The caller has already refused anything over the node's inline cap. */
    suspend fun writeFile(write: FileWrite, nodeUrl: String): FileWritten {
        val method = "writeFile"
        logInfo(method, "POST $nodeUrl/v1/files cohort=${write.cohort} media=${write.mediaType} named=${write.filename != null}")
        val client = federationHttpClient()
        return try {
            val response = client.post("$nodeUrl/v1/files") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(jsonConfig.encodeToString(FileWrite.serializer(), write))
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            jsonConfig.decodeFromString(FileWritten.serializer(), raw).also {
                logInfo(method, "written ${it.attestationId} crossed=${it.crossed} addressed=${it.addressed} excluded=${it.excluded.size}")
            }
        } catch (e: Exception) {
            logException(method, e, "cohort=${write.cohort}")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * `POST /v1/files`, streamed (CIRISServer `src/drive.rs` `parse_upload`). Every
     * field precedes the file, because the node seals the bytes as they arrive
     * (`drive.field_after_file` otherwise), and `size` is the file's exact length,
     * which lets it stream up to 2.5 GiB instead of collecting the part whole. No
     * overall time limit, since a large file over a slow link takes as long as it
     * takes; a stalled connection still fails after [UPLOAD_STALL_MS]. Refusals are
     * the node's, by name.
     */
    suspend fun writeFileStreamed(
        cohort: String,
        roomId: String?,
        mediaType: String,
        file: ai.ciris.mobile.shared.platform.PickedFileStream,
        onProgress: (Long, Long) -> Unit,
        nodeUrl: String,
    ): FileWritten {
        val method = "writeFileStreamed"
        logInfo(method, "POST $nodeUrl/v1/files (streamed) cohort=$cohort media=$mediaType size=${file.sizeBytes}")
        val client = agentHttpClient {
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = io.ktor.client.plugins.HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = UPLOAD_STALL_MS
            }
        }
        return try {
            val form = io.ktor.client.request.forms.MultiPartFormDataContent(
                io.ktor.client.request.forms.formData {
                    append("cohort", cohort)
                    roomId?.let { append("room_id", it) }
                    append("media_type", mediaType)
                    append("filename", file.name)
                    append("size", file.sizeBytes.toString())
                    append(
                        "file",
                        io.ktor.client.request.forms.ChannelProvider(file.sizeBytes) { file.open() },
                        io.ktor.http.Headers.build {
                            append(io.ktor.http.HttpHeaders.ContentType, mediaType)
                            append(
                                io.ktor.http.HttpHeaders.ContentDisposition,
                                "filename=\"${file.name.replace("\"", "")}\"",
                            )
                        },
                    )
                },
            )
            val response = client.post("$nodeUrl/v1/files") {
                authHeader()?.let { header("Authorization", it) }
                setBody(form)
                // Ktor counts the whole form, framing included; the person cares about the file.
                onUpload { sent, _ -> onProgress(minOf(sent, file.sizeBytes), file.sizeBytes) }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            jsonConfig.decodeFromString(FileWritten.serializer(), raw).also {
                logInfo(method, "written ${it.attestationId} crossed=${it.crossed}")
            }
        } catch (e: Exception) {
            logException(method, e, "cohort=$cohort size=${file.sizeBytes}")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * `POST /v1/mesh/relay` on THIS device's own node: one read on another node the
     * person owns, signed by the node and checked by the target against the owner's
     * self-key roster (CIRISServer 0.5.245 `src/mesh_relay.rs`). The target's status
     * and body come back verbatim; the relay's own failures are
     * `{"error": "<token>: …"}` and become a [RelayRefusal].
     */
    suspend fun meshRelay(
        targetKeyId: String,
        method: String,
        path: String,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.viewmodels.RelayAnswer {
        val method_ = "meshRelay"
        logInfo(method_, "POST $nodeUrl/v1/mesh/relay $method $path")
        // The relay waits on the mesh; a slow target is its timeout to name, not ours.
        val client = federationHttpClient(requestTimeoutMillis = 60_000)
        return try {
            val response = client.post("$nodeUrl/v1/mesh/relay") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("target_key_id", targetKeyId)
                    put("method", method)
                    put("path", path)
                }.toString())
            }
            val raw = response.bodyAsText()
            val code = response.status.value
            val relayError = runCatching {
                (jsonConfig.parseToJsonElement(raw) as? JsonObject)?.get("error")?.jsonPrimitive?.contentOrNull
            }.getOrNull()
            // The relay's own refusals carry {"error": "<token>: …"}; anything else is the target's answer.
            if (relayError != null && (code == 502 || code == 504 || code == 401 || relayError.contains("relayable"))) {
                throw ai.ciris.mobile.shared.viewmodels.RelayRefusal(code, relayError.substringBefore(':').trim(), relayError)
            }
            ai.ciris.mobile.shared.viewmodels.RelayAnswer(code, raw)
        } catch (e: ai.ciris.mobile.shared.viewmodels.RelayRefusal) {
            throw e
        } catch (e: Exception) {
            logException(method_, e, "target=$targetKeyId path=$path")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * The call routes on [nodeUrl] (CSD-134; CIRISServer release/0.5.246 d662d99a), as a
     * [ai.ciris.mobile.shared.calls.CallTransport] for [ai.ciris.mobile.shared.calls.CallSession].
     *
     * The frames socket opens with the join answer's single-use `frames_ticket` on
     * every platform: a browser cannot put a header on a WebSocket, and one path for
     * all of them is one path to test. The session header goes too where it can.
     * Frames are sent from one queue, in order. [scope] owns the socket's coroutines.
     */
    fun callTransport(
        nodeUrl: String,
        scope: kotlinx.coroutines.CoroutineScope,
    ): ai.ciris.mobile.shared.calls.CallTransport = NodeCallTransport(nodeUrl, scope)

    /**
     * Ringing on [nodeUrl] (CSD-134; CIRISServer 0.5.255): the ring stream
     * `GET /v1/calls/events`, `GET /v1/calls/ringing` and `POST /v1/chat/{room}/call/decline`.
     */
    fun ringTransport(nodeUrl: String): ai.ciris.mobile.shared.calls.RingTransport = NodeRingTransport(nodeUrl)

    private inner class NodeRingTransport(private val nodeUrl: String) : ai.ciris.mobile.shared.calls.RingTransport {
        override suspend fun stream(onEvent: suspend (ai.ciris.mobile.shared.calls.RingEvent) -> Unit) {
            // Open-ended: the stream lives as long as the session. A socket quiet for
            // RING_STREAM_QUIET_MS is reopened, and its opening frame says what is ringing.
            val client = federationHttpClient(requestTimeoutMillis = Long.MAX_VALUE)
            try {
                client.prepareGet("$nodeUrl/v1/calls/events") {
                    authHeader()?.let { header("Authorization", it) }
                    header("Accept", "text/event-stream")
                    timeout { socketTimeoutMillis = RING_STREAM_QUIET_MS }
                }.execute { response ->
                    if (!response.status.isSuccess()) {
                        // 404: a node before 0.5.255 has no ring stream. Retried slowly by the watcher.
                        throw IllegalStateException("ring stream HTTP ${response.status.value}")
                    }
                    logInfo("ringStream", "open on $nodeUrl")
                    val body = response.bodyAsChannel()
                    var event: String? = null
                    val data = StringBuilder()
                    while (!body.isClosedForRead) {
                        val line = body.readUTF8Line() ?: break
                        when {
                            line.isEmpty() -> {
                                if (data.isNotEmpty()) {
                                    val o = runCatching { jsonConfig.parseToJsonElement(data.toString()) as? JsonObject }.getOrNull()
                                    o?.let { ai.ciris.mobile.shared.calls.RingEvent.parse(event, it) }?.let { onEvent(it) }
                                }
                                event = null
                                data.clear()
                            }
                            line.startsWith(":") -> Unit
                            line.startsWith("event:") -> event = line.substring(6).trim()
                            line.startsWith("data:") -> {
                                if (data.isNotEmpty()) data.append('\n')
                                data.append(line.substring(5).trim())
                            }
                        }
                    }
                }
            } finally {
                client.close()
            }
        }

        // Each room's `call` on the room list (CIRISServer 0.7.1). A node that lists none answers
        // an empty list here, which is the truth as far as it says.
        override suspend fun liveCalls(): List<ai.ciris.mobile.shared.calls.LiveCall>? {
            val rooms = mutableListOf<ai.ciris.mobile.shared.models.federation.CommunityRoom>()
            var after: String? = null
            for (page in 0 until LIVE_CALL_PAGES) {
                // Its own request: this read is asked because the ring stream said something, and one opened
                // before that would not have it.
                val list = readCommunities(nodeUrl, after)
                rooms += list.communities
                after = list.resume ?: break
            }
            return rooms.mapNotNull { room ->
                val call = room.call?.takeIf { it.live } ?: return@mapNotNull null
                ai.ciris.mobile.shared.calls.LiveCall(
                    room = room.communityId,
                    video = call.video,
                    people = call.people,
                    openedBy = call.openedBy,
                    mine = call.openedBy != null && call.openedBy == room.myKeyId,
                    joinedHere = call.joinedHere == true,
                )
            }
        }

        override suspend fun ringingNow(): List<ai.ciris.mobile.shared.calls.IncomingRing> {
            val client = federationHttpClient()
            try {
                val response = client.get("$nodeUrl/v1/calls/ringing") { authHeader()?.let { header("Authorization", it) } }
                if (!response.status.isSuccess()) throw IllegalStateException("HTTP ${response.status.value}")
                val o = jsonConfig.parseToJsonElement(response.bodyAsText()) as JsonObject
                return ai.ciris.mobile.shared.calls.IncomingRing.parseList(o)
            } finally {
                client.close()
            }
        }

        override suspend fun decline(
            room: String,
            reason: ai.ciris.mobile.shared.calls.DeclineReason,
        ): ai.ciris.mobile.shared.calls.DeclineAnswer {
            val method = "declineCall"
            val path = "/v1/chat/${room.encodeURLPathPart()}/call/decline"
            logInfo(method, "POST $nodeUrl$path reason=${reason.wire}")
            val client = federationHttpClient()
            try {
                val response = client.post("$nodeUrl$path") {
                    authHeader()?.let { header("Authorization", it) }
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject { put("reason", reason.wire) }.toString())
                }
                val raw = response.bodyAsText()
                if (!response.status.isSuccess()) {
                    val r = NodeRefusal.fromBody(response.status.value, raw)
                    logInfo(method, "refused ${response.status.value} reason_id=${r.reasonId}")
                    throw ai.ciris.mobile.shared.calls.CallRefusal(r.reasonId ?: "call.plumbing", r.detail)
                }
                return ai.ciris.mobile.shared.calls.DeclineAnswer.parse(jsonConfig.parseToJsonElement(raw) as JsonObject)
            } finally {
                client.close()
            }
        }
    }

    private inner class NodeCallTransport(
        private val nodeUrl: String,
        private val scope: kotlinx.coroutines.CoroutineScope,
    ) : ai.ciris.mobile.shared.calls.CallTransport {
        private var framesPath: String? = null
        private var ticket: String? = null

        private fun callPath(room: String) = "/v1/chat/${room.encodeURLPathPart()}/call"

        override suspend fun join(room: String, video: Boolean): ai.ciris.mobile.shared.calls.CallJoinAnswer =
            join(room, video, null)

        // `relay` is the person's choice for this node, or what a phone carrying its own
        // call says about its network (calls/RelayChoice.kt). Omitted, the node decides.
        override suspend fun join(room: String, video: Boolean, relay: Boolean?): ai.ciris.mobile.shared.calls.CallJoinAnswer =
            join(room, video, relay, null)

        // `alert` is the opener's choice of how the room hears of the call (CIRISServer 0.5.255).
        // Omitted, the node decides by the room's size.
        override suspend fun join(
            room: String,
            video: Boolean,
            relay: Boolean?,
            alert: ai.ciris.mobile.shared.calls.CallAlert?,
        ): ai.ciris.mobile.shared.calls.CallJoinAnswer {
            val method = "joinCall"
            logInfo(method, "POST $nodeUrl${callPath(room)} video=$video relay=${relay ?: "-"} alert=${alert?.wire ?: "-"}")
            val client = federationHttpClient()
            try {
                val response = client.post("$nodeUrl${callPath(room)}") {
                    authHeader()?.let { header("Authorization", it) }
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject { put("video", video); relay?.let { put("relay", it) }; alert?.let { put("alert", it.wire) } }.toString())
                }
                val raw = response.bodyAsText()
                if (!response.status.isSuccess()) {
                    val r = NodeRefusal.fromBody(response.status.value, raw)
                    logInfo(method, "refused ${response.status.value} reason_id=${r.reasonId}")
                    // The node's own failure with no reason in it is no refusal: the call couldn't start, and may be tried again.
                    if (r.reasonId == null && response.status.value >= 500) throw IllegalStateException("HTTP ${response.status.value}")
                    // `call.full` names the node's cap, so the screen can say it (CIRISServer 0.5.254).
                    val maxPeople = runCatching {
                        ((jsonConfig.parseToJsonElement(raw) as JsonObject)["max_people"] as kotlinx.serialization.json.JsonPrimitive).contentOrNull?.toIntOrNull()
                    }.getOrNull()
                    throw ai.ciris.mobile.shared.calls.CallRefusal(r.reasonId ?: "call.plumbing", r.detail, maxPeople)
                }
                val o = jsonConfig.parseToJsonElement(raw) as JsonObject
                framesPath = (o["frames_socket"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
                ticket = (o["frames_ticket"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
                // The ticket is a single-use credential: its presence is logged, never its value.
                logInfo(method, "answered ${response.status.value} frames_socket=${framesPath ?: "(default)"} ticket=${ticket != null}")
                return ai.ciris.mobile.shared.calls.CallJoinAnswer.parse(o)
            } finally {
                client.close()
            }
        }

        override suspend fun leave(room: String) = leave(room, ai.ciris.mobile.shared.calls.LeaveReason.LEFT)

        override suspend fun reach(room: String): List<ai.ciris.mobile.shared.calls.ReachMember>? {
            val client = federationHttpClient()
            try {
                val response = client.get("$nodeUrl${callPath(room)}") { authHeader()?.let { header("Authorization", it) } }
                if (!response.status.isSuccess()) return null
                val o = jsonConfig.parseToJsonElement(response.bodyAsText()) as? JsonObject ?: return null
                return ai.ciris.mobile.shared.calls.ReachMember.parseList(o)
            } catch (e: Exception) {
                logInfo("callReach", "no reach: ${e.message?.take(120)}")
                return null
            } finally {
                client.close()
            }
        }

        // The call this node is in, in this room: `joined.call_id`, null when it is in none. Read while a
        // call gives way to another (CSD-134 §2.5), so an answer that is not read is "not known yet".
        override suspend fun joinedCall(room: String): String? {
            val client = federationHttpClient()
            try {
                val response = client.get("$nodeUrl${callPath(room)}") { authHeader()?.let { header("Authorization", it) } }
                if (!response.status.isSuccess()) return null
                val o = jsonConfig.parseToJsonElement(response.bodyAsText()) as? JsonObject ?: return null
                return ((o["joined"] as? JsonObject)?.get("call_id") as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                logInfo("callJoined", "not read: ${e.message?.take(120)}")
                return null
            } finally {
                client.close()
            }
        }

        // Never throws: a measurement that does not reach the node costs nothing but its log line.
        override suspend fun postStats(
            room: String,
            stats: ai.ciris.mobile.shared.calls.CallStats,
        ): ai.ciris.mobile.shared.calls.StatsAnswer {
            val client = federationHttpClient()
            return try {
                val response = client.post("$nodeUrl${callPath(room)}/stats") {
                    authHeader()?.let { header("Authorization", it) }
                    contentType(ContentType.Application.Json)
                    setBody(stats.toJson().toString())
                }
                ai.ciris.mobile.shared.calls.StatsAnswer.of(response.status.value)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                logInfo("callStats", "not sent: ${e::class.simpleName}")
                ai.ciris.mobile.shared.calls.StatsAnswer.FAILED
            } finally {
                client.close()
            }
        }

        override suspend fun setRelay(room: String, relay: Boolean): ai.ciris.mobile.shared.calls.RelayAnswer {
            val method = "setCallRelay"
            logInfo(method, "POST $nodeUrl${callPath(room)}/relay relay=$relay")
            val client = federationHttpClient()
            try {
                val response = client.post("$nodeUrl${callPath(room)}/relay") {
                    authHeader()?.let { header("Authorization", it) }
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject { put("relay", relay) }.toString())
                }
                val raw = response.bodyAsText()
                if (!response.status.isSuccess()) {
                    // The node's own failure is not a refusal: it may be asked again.
                    if (response.status.value >= 500) throw IllegalStateException("HTTP ${response.status.value}")
                    // 409 call.not_joined; a node before 0.5.254 has no route (404/405).
                    val r = NodeRefusal.fromBody(response.status.value, raw)
                    logInfo(method, "refused ${response.status.value} reason_id=${r.reasonId}")
                    throw ai.ciris.mobile.shared.calls.CallRefusal(
                        r.reasonId ?: ai.ciris.mobile.shared.calls.CallTransport.RELAY_UNAVAILABLE, r.detail,
                    )
                }
                val o = jsonConfig.parseToJsonElement(raw) as JsonObject
                fun bool(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { !it.isString }?.contentOrNull?.toBooleanStrictOrNull()
                return ai.ciris.mobile.shared.calls.RelayAnswer(
                    relaying = bool("relaying") ?: false,
                    relayingFor = (o["relaying_for"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0,
                    serveSeat = bool("serve_seat") ?: false,
                )
            } finally {
                client.close()
            }
        }

        override suspend fun leave(room: String, reason: ai.ciris.mobile.shared.calls.LeaveReason) {
            val client = federationHttpClient()
            try {
                // `left` tells the others why (CSD-134); a node that does not read it reports `left`.
                val response = client.delete("$nodeUrl${callPath(room)}") {
                    authHeader()?.let { header("Authorization", it) }
                    // The node accepts only left|backgrounded (CIRISServer e5a9ccc3); removed and
                    // lost are its words about others, never a reason this device gives.
                    url.parameters.append(
                        "left",
                        if (reason == ai.ciris.mobile.shared.calls.LeaveReason.BACKGROUNDED) "backgrounded" else "left",
                    )
                }
                // A no was read as a yes: the status was never looked at. CallSession says "not confirmed".
                if (!response.status.isSuccess()) {
                    val r = NodeRefusal.fromBody(response.status.value, response.bodyAsText())
                    logInfo("leaveCall", "refused ${response.status.value} reason_id=${r.reasonId ?: "-"}")
                    throw ai.ciris.mobile.shared.calls.CallRefusal(r.reasonId ?: ai.ciris.mobile.shared.calls.CallSession.PLUMBING, r.detail)
                }
            } finally {
                client.close()
            }
        }

        private var shareTicket: String? = null

        override suspend fun startShare(room: String): ai.ciris.mobile.shared.calls.CallShareAnswer {
            val client = federationHttpClient()
            try {
                // NO BODY: the node's handler takes none (CIRISServer v0.7.1 `share(State, HeaderMap, Path)`).
                // This sent `{}`, in a write of its own after the head; a node that answers before
                // those two bytes are in answers `Connection: close` and resets the connection on
                // them, and the app then read a reset in place of the 200: 15 of 20 starts lost in
                // one call, none of 20 without the body (CallRequestBodiesTest, the matrix's share_starts).
                val response = client.post("$nodeUrl${callPath(room)}/share") {
                    authHeader()?.let { header("Authorization", it) }
                }
                val raw = response.bodyAsText()
                if (!response.status.isSuccess()) {
                    // A node without the share route (before Edge 45.1) answers 404 or 405: not available, by name.
                    val r = NodeRefusal.fromBody(response.status.value, raw)
                    throw ai.ciris.mobile.shared.calls.CallRefusal(
                        r.reasonId ?: ai.ciris.mobile.shared.calls.CallTransport.SHARE_UNAVAILABLE, r.detail,
                    )
                }
                val o = jsonConfig.parseToJsonElement(raw) as JsonObject
                shareTicket = (o["frames_ticket"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
                return ai.ciris.mobile.shared.calls.CallShareAnswer(
                    streamId = (o["stream_id"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull ?: "",
                    frameBudgetBytes = ai.ciris.mobile.shared.calls.frameBudget(o["frame_budget_bytes"]),
                )
            } finally {
                client.close()
            }
        }

        override suspend fun openShareFrames(room: String): ai.ciris.mobile.shared.calls.CallSocket =
            openSocket("${callPath(room)}/share/frames", shareTicket.also { shareTicket = null })

        override suspend fun stopShare(room: String) {
            val client = federationHttpClient()
            try {
                val response = client.delete("$nodeUrl${callPath(room)}/share") { authHeader()?.let { header("Authorization", it) } }
                if (response.status.isSuccess()) return
                val r = NodeRefusal.fromBody(response.status.value, response.bodyAsText())
                // `call.no_share`: the node has no share from this device, which is what a stop
                // asks for. 0.6 ends the share when its frames socket closes, and this device
                // closes that socket first, so the DELETE arrives after (live5 calls-2d, 409 at
                // 03:51:21.096Z, 5 ms after the node ended the track). Stopped, not an error.
                if (r.reasonId == ai.ciris.mobile.shared.calls.CallTransport.NO_SHARE) return
                logInfo("stopShare", "refused ${response.status.value} reason_id=${r.reasonId ?: "-"}")
                // Any other answer is not a confirmed stop: CallShare says "not confirmed".
                throw ai.ciris.mobile.shared.calls.CallRefusal(r.reasonId ?: "call.share_stop_failed", r.detail)
            } finally {
                client.close()
            }
        }

        override suspend fun openFrames(room: String): ai.ciris.mobile.shared.calls.CallSocket =
            openSocket(framesPath ?: "${callPath(room)}/frames", ticket.also { ticket = null })

        private suspend fun openSocket(path: String, ticket: String?): ai.ciris.mobile.shared.calls.CallSocket {
            val base = nodeUrl.replaceFirst(Regex("^http"), "ws")
            val url = base + path + (ticket?.let { "?ticket=${it.encodeURLParameter()}" } ?: "") // single use
            val http = agentHttpClient { install(io.ktor.client.plugins.websocket.WebSockets) }
            val auth = authHeader()
            val session = try {
                http.webSocketSession(url) { auth?.let { header("Authorization", it) } }
            } catch (e: Exception) {
                // The URL carries the ticket, so only the path is logged.
                logInfo("openCallSocket", "failed for $path: ${e::class.simpleName}: ${ai.ciris.mobile.shared.calls.redactTicket(e.message)}")
                http.close()
                throw e
            }
            return KtorCallSocket(session, http, scope)
        }
    }

    private class KtorCallSocket(
        private val session: io.ktor.client.plugins.websocket.DefaultClientWebSocketSession,
        private val http: io.ktor.client.HttpClient,
        private val scope: kotlinx.coroutines.CoroutineScope,
    ) : ai.ciris.mobile.shared.calls.CallSocket {
        private val outbox = kotlinx.coroutines.channels.Channel<ByteArray>(capacity = 64)
        private val sender = scope.launch {
            for (bytes in outbox) session.send(io.ktor.websocket.Frame.Binary(true, bytes))
        }

        override val incoming = kotlinx.coroutines.flow.flow {
            for (frame in session.incoming) {
                when (frame) {
                    is io.ktor.websocket.Frame.Binary -> emit(ai.ciris.mobile.shared.calls.CallSocketMessage.Binary(frame.readBytes()))
                    is io.ktor.websocket.Frame.Text -> emit(ai.ciris.mobile.shared.calls.CallSocketMessage.Text(frame.readText()))
                    else -> Unit
                }
            }
            val reason = runCatching { session.closeReason.await()?.message }.getOrNull()
            emit(ai.ciris.mobile.shared.calls.CallSocketMessage.Closed(reason?.ifBlank { null }))
        }

        /** Dropped, not queued without bound, when the socket cannot keep up: live media is never late-delivered. */
        override fun send(bytes: ByteArray) {
            outbox.trySend(bytes)
        }

        override fun close() {
            outbox.close()
            scope.launch {
                runCatching { session.close(io.ktor.websocket.CloseReason(io.ktor.websocket.CloseReason.Codes.NORMAL, "left")) }
                sender.cancel()
                http.close()
            }
        }
    }

    /** `GET /v1/notes`: notes to self, newest last. */
    suspend fun readNotes(nodeUrl: String): NoteListing =
        // The Chats list, People's groups and Notes all ask this one: one open at a time (OpenReads).
        openReads.join("GET /v1/notes", nodeUrl, accessToken) { fetchNotes(nodeUrl) }

    private suspend fun fetchNotes(nodeUrl: String): NoteListing {
        val method = "readNotes"
        logInfo(method, "GET $nodeUrl/v1/notes")
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/notes") { authHeader()?.let { header("Authorization", it) } }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            // 0.6 answers `{self_rooms, notes, total}` with each note in the
            // chat message shape (CIRISServer `communities.rs` `read_notes`).
            if (raw.contains("\"self_rooms\"")) {
                jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.drive.V62Notes.serializer(), raw).toListing()
            } else {
                jsonConfig.decodeFromString(NoteListing.serializer(), raw)
            }
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /** `POST /v1/notes`. An empty body is refused by the node (`notes.empty`); callers don't send one. */
    suspend fun writeNote(body: String, nodeUrl: String) {
        val method = "writeNote"
        logInfo(method, "POST $nodeUrl/v1/notes (${body.length} chars)")
        val client = federationHttpClient()
        try {
            val response = client.post("$nodeUrl/v1/notes") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(jsonConfig.encodeToString(NoteWrite.serializer(), NoteWrite(body)))
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * `PUT /v1/notes/{id} {body}`: the author's edit of a note, a new row over the
     * same note (CSD-008 §3). A refusal comes back as a [NodeRefusal] with the node's id.
     */
    suspend fun editNote(attestationId: String, body: String, nodeUrl: String) {
        val method = "editNote"
        val url = "$nodeUrl/v1/notes/${attestationId.encodeURLPathPart()}"
        logInfo(method, "PUT $url (${body.length} chars)")
        val client = federationHttpClient()
        try {
            val response = client.put(url) {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(jsonConfig.encodeToString(NoteWrite.serializer(), NoteWrite(body)))
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
        } catch (e: Exception) {
            logException(method, e, "url=$url")
            throw e
        } finally {
            client.close()
        }
    }

    /** `DELETE /v1/notes/{id}`: the author's withdraw of a note (CSD-008 §3). No body. */
    suspend fun deleteNote(attestationId: String, nodeUrl: String) {
        val method = "deleteNote"
        val url = "$nodeUrl/v1/notes/${attestationId.encodeURLPathPart()}"
        logInfo(method, "DELETE $url")
        val client = federationHttpClient()
        try {
            val response = client.delete(url) { authHeader()?.let { header("Authorization", it) } }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
        } catch (e: Exception) {
            logException(method, e, "url=$url")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * `GET /v1/media/policy` (0.5.217, CIRISServer#643): the node's render
     * policy, public — no session. Parsed by [MediaPolicy.fromWire]; the caller
     * narrows the compiled-in table by it. A 404 with no id is a node that
     * predates the route and surfaces as a [NodeRefusal] the caller reads as such.
     */
    suspend fun readMediaPolicy(nodeUrl: String): MediaPolicy {
        val method = "readMediaPolicy"
        logInfo(method, "GET $nodeUrl/v1/media/policy")
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/media/policy")
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            MediaPolicy.fromWire(jsonConfig.parseToJsonElement(raw).jsonObject).also {
                logInfo(method, "policy v${it.policyVersion} tier_a=${it.tierA.size} renditions=${it.renditions}")
            }
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Add [keyId] as a contact — emit (or return) the replication consent grant
     * that lets the two nodes exchange this pair's rows.
     *
     * Hits ``POST /v1/contacts``. Idempotent: an existing grant comes back with
     * [AddContactResponse.freshlyEmitted] `false` rather than being re-authored.
     *
     * The refusal worth surfacing on its own is `contacts.unknown_fed_id`: the
     * key is not in this node's federation directory, and the remedy is to
     * ADMIT it first (peering), not to retype it.
     *
     * [keyId] may be a fed-ID or a contact code (the node reads either from
     * `key_id`). [nodeUrl] defaults to [baseUrl] for existing callers; People
     * passes the NODE's address, because on a with-AI install [baseUrl] is the
     * agent, which does not serve the 0.5.218 contact surface (CIRISAgent#1213)
     * — see [ai.ciris.mobile.shared.viewmodels.contactsNodeUrl].
     */
    suspend fun addContact(keyId: String, nodeUrl: String = baseUrl, requestId: String? = null, connectRequest: Boolean = false): AddContactResponse {
        val method = "addContact"
        // [keyId] can be a contact code: no part of it goes into a log.
        logInfo(method, "POST $nodeUrl/v1/contacts request=${requestId ?: "none"}")
        val client = federationHttpClient()
        return try {
            val body = buildJsonObject {
                put("key_id", keyId)
                // Only where the node names the feature (Capability.CONTACTS_CONNECT_REQUEST): the caller asks.
                if (connectRequest) put("connect_request", true)
            }
            val response = client.post("$nodeUrl/v1/contacts") {
                authHeader()?.let { header("Authorization", it) }
                requestId?.let { header(REQUEST_ID_HEADER, it) }
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw, logBody = false)
            val decoded = jsonConfig.decodeFromString(AddContactResponse.serializer(), raw)
                .copy(httpStatus = response.status.value)
            if (decoded.pending) {
                // A typed NOT-YET (202 `contacts.awaiting_key_body`, …): nothing
                // was written. Logged as pending, never as "added" (CIRISClient#188).
                logInfo(
                    method,
                    "contact PENDING status=${response.status.value} reason_id=${decoded.reasonId} " +
                        "converges_on_its_own=${decoded.convergesOnItsOwn} key_id=${decoded.keyId.take(16)}…",
                )
            } else {
                logInfo(method, "contact added freshly_emitted=${decoded.freshlyEmitted} community=${decoded.chatCommunityId.take(20)}…")
            }
            decoded
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * The person's own **contact code** — `GET {nodeUrl}/v1/self/contact-code?nodes=`
     * (CIRISServer#673, 0.5.218; CSD-092). Owner session.
     *
     * [nodes]: null = every announced device, `"none"` = the fed-ID only, or a
     * comma list of announced node key ids ([contactCodeUrl] builds the query).
     * Throws [NodeRefusal]: `self.node_not_announced` (400) for a private or
     * foreign device, and a bare 404 from a node older than 0.5.218.
     */
    suspend fun getContactCode(
        nodes: String?,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.ContactCodeResponse {
        val method = "getContactCode"
        val url = contactCodeUrl(nodeUrl, nodes)
        logInfo(method, "GET $url")
        val client = federationHttpClient()
        return try {
            val response = client.get(url) {
                authHeader()?.let { header("Authorization", it) }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            val decoded = jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.ContactCodeResponse.serializer(),
                raw,
            )
            logInfo(
                method,
                "format=${decoded.format} available=${decoded.availableNodes.size} " +
                    "included=${decoded.includedNodes.size} without_transport=${decoded.nodesWithoutTransport.size}",
            )
            decoded
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    // ─── Withdrawing consent (CIRISServer#657, 0.5.218) ─────────────────────
    //
    // THE NODE URL, NOT baseUrl. These two routes live on ciris-server and are
    // signed there with the person's own pen (the owner-signer capsule). On a
    // with-AI install `baseUrl` is the AGENT, which does not proxy them
    // (CIRISAgent#1213), so an unqualified call would 404 on the agent and read
    // as "this node is too old" — a wrong answer, about the wrong machine. The
    // caller names the node, the way the accord calls do.

    /**
     * Un-contact a person — `DELETE {nodeUrl}/v1/contacts/{key_id}`.
     *
     * Returns the node's own account, including [RemoveContactResponse.remainingGrants]:
     * grants this node wrote before the person re-signed them, which the person
     * cannot withdraw and which therefore STAY LIVE. The 409
     * `consent.grant_not_owner_authored` (every grant naming them is one of
     * those) is the same fact with nothing withdrawn, so it comes back as a
     * response rather than an exception — a caller that let it fall into an
     * error path could forget that the grants it names are still active.
     *
     * Every other non-2xx throws [NodeRefusal]; a 404 with no `reason_id` is a
     * node that predates the route.
     */
    suspend fun removeContact(keyId: String, nodeUrl: String = LOCAL_NODE_URL): RemoveContactResponse {
        val method = "removeContact"
        val url = "$nodeUrl/v1/contacts/${keyId.encodeURLPathPart()}"
        logInfo(method, "DELETE $url")
        val client = federationHttpClient()
        return try {
            val response = client.delete(url) {
                authHeader()?.let { header("Authorization", it) }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                grantsStillActive(response.status, raw)?.let { remaining ->
                    logInfo(method, "nothing withdrawn: ${remaining.size} node-authored grant(s) stay live")
                    return RemoveContactResponse(keyId = keyId, remainingGrants = remaining, contact = true)
                }
                throw nodeRefusal(method, response.status, raw)
            }
            val decoded = jsonConfig.decodeFromString(RemoveContactResponse.serializer(), raw)
            logInfo(method, "withdrawn=${decoded.withdrawn.size} remaining=${decoded.remainingGrants.size} contact=${decoded.contact}")
            decoded
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Withdraw one `consent:replication` grant —
     * `POST {nodeUrl}/v1/federation/peering/revoke {attestation_id}`.
     *
     * A node-authored grant comes back as a response with
     * [RevokeGrantResponse.remainingGrants] set (see [removeContact]); every
     * other non-2xx throws [NodeRefusal].
     */
    suspend fun revokePeeringGrant(
        attestationId: String,
        nodeUrl: String = LOCAL_NODE_URL,
        /** The session for [nodeUrl]. Defaults to this client's, which is the ACTIVE node's — not [nodeUrl]'s after a switch. */
        token: String? = accessToken,
    ): RevokeGrantResponse {
        val method = "revokePeeringGrant"
        logInfo(method, "POST $nodeUrl/v1/federation/peering/revoke grant=${attestationId.take(16)}…")
        val client = federationHttpClient()
        return try {
            val response = client.post("$nodeUrl/v1/federation/peering/revoke") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("attestation_id", attestationId) }.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                grantsStillActive(response.status, raw)?.let { remaining ->
                    logInfo(method, "not withdrawn: the grant is node-authored and stays live")
                    return RevokeGrantResponse(attestationId = attestationId, remainingGrants = remaining.ifEmpty { listOf(attestationId) })
                }
                throw nodeRefusal(method, response.status, raw)
            }
            val decoded = jsonConfig.decodeFromString(RevokeGrantResponse.serializer(), raw)
            logInfo(method, "withdrawn grant=${decoded.attestationId.take(16)}… withdraws=${decoded.withdraws?.take(16)}")
            decoded
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /** The grants a 409 `consent.grant_not_owner_authored` names, or null for any other answer. */
    private fun grantsStillActive(status: HttpStatusCode, raw: String): List<String>? {
        if (status != HttpStatusCode.Conflict) return null
        val refusal = NodeRefusal.fromBody(status.value, raw)
        if (refusal.reasonId != REFUSAL_GRANT_NOT_OWNER_AUTHORED) return null
        return try {
            Json.parseToJsonElement(raw).jsonObject["grants"]?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                .orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * `POST /v1/chat {"key_id", "create": false}`: whether there is a chat with [keyId]. Signs, sends and stores nothing,
     * on a node that names `Capability.CHAT_FIND` and on no other ([ClientFindChat] asks only there).
     */
    internal suspend fun findChat(keyId: String, nodeUrl: String): FindChatAnswer {
        val url = "$nodeUrl/v1/chat"
        val raw = communityCall("findChat", url) {
            it.post(url) {
                authHeader()?.let { h -> header("Authorization", h) }
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("key_id", keyId); put("create", false) }.toString())
            }
        }
        return jsonConfig.decodeFromString(FindChatAnswer.serializer(), raw)
    }

    /**
     * Open (or re-open) the two-member chat community with [keyId].
     *
     * Hits ``POST /v1/chat``. The community id is DERIVED from the two key_ids
     * sorted, so both ends dial the same room; [ChatCommunity.freshlyCreated] is
     * `false` when the existing roster row was returned.
     *
     * Refuses `chat.not_a_contact` when no replication grant stands — a room
     * whose messages cannot replicate to the other member is one nothing ever
     * leaves, so [addContact] is the prerequisite, not a nicety.
     */
    suspend fun startChat(keyId: String, nodeUrl: String = LOCAL_NODE_URL, requestId: String? = null, connectRequest: Boolean = false): ChatCommunity {
        // The chat routes are the NODE's (`src/contacts_chat.rs`, CSD-091):
        // the caller names the node, never `baseUrl` (CIRISAgent#1213).
        val method = "startChat"
        logInfo(method, "POST $nodeUrl/v1/chat request=${requestId ?: "none"}")
        val client = federationHttpClient(START_CHAT_TIMEOUT_MS)
        return try {
            val body = buildJsonObject {
                put("key_id", keyId)
                // Only where the node names the feature (Capability.CONTACTS_CONNECT_REQUEST): the caller asks.
                if (connectRequest) put("connect_request", true)
            }
            val response = client.post("$nodeUrl/v1/chat") {
                authHeader()?.let { header("Authorization", it) }
                requestId?.let { header(REQUEST_ID_HEADER, it) }
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw, logBody = false)
            val decoded = jsonConfig.decodeFromString(ChatCommunity.serializer(), raw)
            if (decoded.communityId.isBlank() && decoded.request == null) {
                throw kotlinx.serialization.SerializationException("neither a room nor a request")
            }
            logInfo(
                method,
                "community=${decoded.communityId.take(24)}… members=${decoded.memberKeyIds.size} " +
                    "fresh=${decoded.freshlyCreated} state=${decoded.state ?: "<none: pre-0.5.218>"}",
            )
            decoded
        } catch (e: kotlinx.serialization.SerializationException) {
            // The decoder's own message quotes the answer, which names both people's keys.
            logError(method, "the answer could not be read request=${requestId ?: "none"}")
            throw e
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * The community transcript, OLDEST FIRST — every chat row authored by an
     * ACTIVE member, with the structural composers already folded into each
     * row's `status`.
     *
     * Hits ``GET /v1/chat/{communityId}/messages``. Anchored on the roster, not
     * on the caller: the membership gate (`chat.not_a_member`) is the only thing
     * between a non-member and the content, and owning the node is NOT
     * membership in the cohort.
     */
    suspend fun listChatMessages(communityId: String, nodeUrl: String = LOCAL_NODE_URL): ChatTranscript {
        // A pair room OR an N-member room (CIRISServer#594): the route reads
        // either by id, so this is also how a room of more than two is entered.
        val method = "listChatMessages"
        logInfo(method, "GET $nodeUrl/v1/chat/$communityId/messages")
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/chat/$communityId/messages") {
                authHeader()?.let { header("Authorization", it) }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            val decoded = jsonConfig.decodeFromString(ChatTranscript.serializer(), raw)
            logInfo(method, "${decoded.messages.size} message(s) of ${decoded.total}")
            decoded
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * A message's lifecycle — the original and every later row that names it,
     * oldest first. `GET /v1/chat/{communityId}/messages/{attestationId}/history`.
     *
     * Returns null on a BARE 404 (no `reason_id`): a node older than the route,
     * which the caller shows as "the node offers no fuller history", never as a
     * history of one row.
     */
    suspend fun getChatMessageHistory(
        communityId: String,
        attestationId: String,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ChatMessageHistory? {
        val method = "getChatMessageHistory"
        val url = "$nodeUrl/v1/chat/$communityId/messages/$attestationId/history"
        logInfo(method, "GET $url")
        val client = federationHttpClient()
        return try {
            val response = client.get(url) { authHeader()?.let { header("Authorization", it) } }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                val refusal = nodeRefusal(method, response.status, raw)
                if (response.status.value == 404 && refusal.reasonId == null) return null
                throw refusal
            }
            jsonConfig.decodeFromString(ChatMessageHistory.serializer(), raw)
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Revise one of the owner's own messages: `supersede` (a replacement
     * [body]), `withdraw` or `recant`.
     * `POST /v1/chat/{communityId}/messages/{attestationId}/{op}`. The node signs
     * the revision as the author, with the person key it holds; it refuses
     * `chat.not_author`, `chat.message_not_found`, `chat.message_not_live`,
     * `chat.message_too_large`, `chat.reason_invalid`. [reason] is a code from
     * edge's closed set ([ChatRevisionReason]), plaintext to every room holder,
     * so it is sent only when the person chose one. Returns the new row's
     * attestation id.
     */
    suspend fun reviseChatMessage(
        communityId: String,
        attestationId: String,
        op: String,
        body: String? = null,
        reason: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
    ): String {
        require(op == "supersede" || op == "withdraw" || op == "recant") { "unknown revision $op" }
        val method = "reviseChatMessage"
        val url = "$nodeUrl/v1/chat/$communityId/messages/$attestationId/$op"
        logInfo(method, "POST $url")
        val client = federationHttpClient()
        return try {
            val payload = buildJsonObject {
                if (op == "supersede") put("body", body ?: "")
                if (op != "supersede") reason?.let { put("reason", it) }
            }
            val response = client.post(url) {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(payload.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            jsonConfig.parseToJsonElement(raw).jsonObject["attestation_id"]?.jsonPrimitive?.contentOrNull ?: ""
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Say something in [communityId] — emit a `scores` attestation on
     * `chat:message:v1`, authored by the OWNER's identity key (the human wrote
     * it, not the box) and placed at the `community` tier.
     *
     * Hits ``POST /v1/chat/{communityId}/messages``.
     *
     * [SendChatMessageResult.message] `null` is a SUCCESS: the row landed and
     * only the read-back projection did not resolve. Callers refresh the list;
     * reporting a failed send there would be a lie about a committed write.
     */
    suspend fun sendChatMessage(
        communityId: String,
        body: String,
        contentType: String? = null,
        attachmentId: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
    ): SendChatMessageResult {
        val method = "sendChatMessage"
        logInfo(method, "POST $nodeUrl/v1/chat/$communityId/messages bytes=${body.length}")
        val client = federationHttpClient()
        return try {
            val payload = buildJsonObject {
                put("body", body)
                contentType?.let { put("content_type", it) }
                attachmentId?.let { put("attachment_attestation_id", it) }
            }
            val response = client.post("$nodeUrl/v1/chat/$communityId/messages") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(payload.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            val decoded = jsonConfig.decodeFromString(SendChatMessageResult.serializer(), raw)
            logInfo(
                method,
                "attestation=${decoded.attestationId.take(24)}… readback=${if (decoded.message != null) "ok" else "deferred"}",
            )
            decoded
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * This viewer's consent to see one flagged item, a message or a room file.
     * Hits ``POST /v1/chat/{communityId}/items/{itemId}/reveal`` with no body;
     * it is per item and stays on the viewer's own devices (0.5.243).
     */
    /**
     * A room moderator's own signed decision on one message or room file
     * (CIRISServer 0.5.246): flag it as [contentClass], `reported` or
     * `infohazard`, or clear the live flag when [contentClass] is null. [itemId]
     * for a flag is the current version's id; for a clear it is the version that
     * carries the flag (`moderation.item_attestation_id`), or the node answers 409
     * `moderation.nothing_to_clear`. The node answers the item's moderation view;
     * the caller re-reads the listing.
     */
    suspend fun moderateRoomItem(communityId: String, itemId: String, contentClass: String?, nodeUrl: String = LOCAL_NODE_URL) {
        val method = if (contentClass == null) "clearRoomItem" else "flagRoomItem"
        val room = communityId.encodeURLPathPart()
        val item = itemId.encodeURLPathPart()
        val client = federationHttpClient()
        try {
            val response = if (contentClass == null) {
                client.post("$nodeUrl/v1/chat/$room/items/$item/clear") {
                    authHeader()?.let { header("Authorization", it) }
                }
            } else {
                client.post("$nodeUrl/v1/chat/$room/items/$item/flag") {
                    authHeader()?.let { header("Authorization", it) }
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject { put("class", JsonPrimitive(contentClass)) }.toString())
                }
            }
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, response.bodyAsText())
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * An appeal of a moderator's flag (CIRISServer 0.5.246, CC 4.5.5), on the same
     * item routes. With [grounds] (`new_evidence` | `procedural_error` |
     * `quorum_compromise`) it FILES: the flagged item's author, or a review
     * holder. With [outcome] (`upheld` | `partial` | `reversed`) it RULES: a
     * review holder only. Exactly one is given. [itemId] is the version that
     * carries the flag (`moderation.item_attestation_id`).
     */
    suspend fun appealRoomItem(communityId: String, itemId: String, grounds: String?, outcome: String?, nodeUrl: String = LOCAL_NODE_URL) {
        require((grounds == null) != (outcome == null)) { "an appeal files with grounds or rules with an outcome, not both" }
        val method = if (grounds != null) "reconsiderRoomItem" else "ruleRoomItem"
        val room = communityId.encodeURLPathPart()
        val item = itemId.encodeURLPathPart()
        val client = federationHttpClient()
        try {
            val response = if (grounds != null) {
                client.post("$nodeUrl/v1/chat/$room/items/$item/reconsider") {
                    authHeader()?.let { header("Authorization", it) }
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject { put("grounds", JsonPrimitive(grounds)) }.toString())
                }
            } else {
                client.post("$nodeUrl/v1/chat/$room/items/$item/rule") {
                    authHeader()?.let { header("Authorization", it) }
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject { put("outcome", JsonPrimitive(outcome!!)) }.toString())
                }
            }
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, response.bodyAsText())
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /** Every flagged item of a room, each with its flags (server 0.7.9). Hits ``GET /v1/chat/{communityId}/flags``. */
    suspend fun listRoomFlags(communityId: String, nodeUrl: String = LOCAL_NODE_URL): ai.ciris.mobile.shared.models.chat.RoomFlags {
        val method = "listRoomFlags"
        val room = communityId.encodeURLPathPart()
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/chat/$room/flags") {
                authHeader()?.let { header("Authorization", it) }
            }
            if (!response.status.isSuccess()) throw answered(response, "Room flags failed: ${response.status}")
            jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.chat.RoomFlags.serializer(), response.bodyAsText())
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /** Take back this viewer's choice to see one held item: held again, for them alone. Hits ``POST …/items/{itemId}/hide``. */
    suspend fun hideRoomItem(communityId: String, itemId: String, nodeUrl: String = LOCAL_NODE_URL) {
        val method = "hideRoomItem"
        val room = communityId.encodeURLPathPart()
        val item = itemId.encodeURLPathPart()
        val client = federationHttpClient()
        try {
            val response = client.post("$nodeUrl/v1/chat/$room/items/$item/hide") {
                authHeader()?.let { header("Authorization", it) }
            }
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, response.bodyAsText())
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    suspend fun revealRoomItem(communityId: String, itemId: String, nodeUrl: String = LOCAL_NODE_URL) {
        val method = "revealRoomItem"
        val client = federationHttpClient()
        try {
            val response = client.post(
                "$nodeUrl/v1/chat/${communityId.encodeURLPathPart()}/items/${itemId.encodeURLPathPart()}/reveal",
            ) {
                authHeader()?.let { header("Authorization", it) }
            }
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, response.bodyAsText())
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Edge metrics snapshot — counters and gauges for envelopes,
     * verify failures, queue depths, transport bytes, and peer
     * reachability ratios.
     *
     * Served by the node (:4243), not the agent: the agent's copy was
     * deleted in the 2.9.7 DRY purge (Edge's ``metrics_snapshot`` owns it).
     */
    suspend fun getFederationMetrics(): FederationMetricsResponse {
        // Node-served since ciris-server 0.5.115 (CIRISServer#261) — PyO3
        // metrics_snapshot key formats; the verified-feed receiver count is
        // served under the old `inline_text_subscriber_count` key (CSD-049).
        val method = "getFederationMetrics"
        logDebug(method, "GET $LOCAL_NODE_URL/v1/federation/metrics")
        val client = federationHttpClient()
        return try {
            val response = client.get("$LOCAL_NODE_URL/v1/federation/metrics") {
                authHeader()?.let { header("Authorization", it) }
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "Federation metrics fetch failed: ${response.status}")
            }
            decodeFederationEnvelope(response.bodyAsText(), FederationMetricsResponse.serializer())
        } catch (e: Exception) {
            logException(method, e, "url=$LOCAL_NODE_URL")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Substrate component versions for the Trust page's fabric section.
     *
     * Hits ``GET /v1/system/fabric``. Returns each in-process cdylib crate's
     * runtime version + the (pending) embedded-version / registry-hash status.
     */
    suspend fun getFabricVersions(): ai.ciris.mobile.shared.models.FabricVersionsResponse {
        val method = "getFabricVersions"
        logDebug(method, "GET /v1/system/fabric")
        val client = agentHttpClient {
            install(io.ktor.client.plugins.contentnegotiation.ContentNegotiation) { json(jsonConfig) }
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 10000
                connectTimeoutMillis = 5000
            }
        }
        return try {
            val response = client.get("$baseUrl/v1/system/fabric") {
                authHeader()?.let { header("Authorization", it) }
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "Fabric versions fetch failed: ${response.status}")
            }
            val root = Json.parseToJsonElement(response.bodyAsText()).jsonObject
            val data = root["data"] ?: throw RuntimeException("Fabric response missing 'data'")
            val decoder = Json { ignoreUnknownKeys = true }
            decoder.decodeFromJsonElement(
                ai.ciris.mobile.shared.models.FabricVersionsResponse.serializer(),
                data,
            )
        } catch (e: Exception) {
            logException(method, e, "url=$baseUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Fetch federation content by SHA-256 [contentId] from [peerKeyId].
     *
     * The backend requires ``peer_key_id`` — there is no global
     * content directory today, the caller must know a candidate
     * holder. [timeoutMs] is per-fetch and clamped server-side to
     * ``[1, 300_000]`` ms; defaults to 5_000 ms here so the typical
     * user-driven case doesn't block the UI for 30s on miss.
     *
     * Served by the node (:4243), not the agent: the agent's copy was
     * deleted in the 2.9.7 DRY purge (Edge's ``fetch_content`` owns it,
     * with SHA-256 integrity enforced Rust-side).
     */
    suspend fun fetchFederationContent(
        contentId: String,
        peerKeyId: String,
        timeoutMs: Int = 5_000,
    ): FederationContentResponse {
        // Node-served since ciris-server 0.5.115 (CIRISServer#261) — the
        // agent's 400/404/503 envelopes; multimedia ContentResult::External
        // surfaces as 503 FETCH_FAILED for now (already localized in the UI).
        val method = "fetchFederationContent"
        logInfo(method, "POST $LOCAL_NODE_URL/v1/federation/content/$contentId from peer=$peerKeyId timeout=${timeoutMs}ms")
        val client = federationHttpClient()
        return try {
            val response = client.post("$LOCAL_NODE_URL/v1/federation/content/$contentId") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(jsonConfig.encodeToString(
                    FederationContentRequest.serializer(),
                    FederationContentRequest(peerKeyId = peerKeyId, timeoutMs = timeoutMs),
                ))
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "Federation content fetch failed: ${response.status} for $contentId")
            }
            decodeFederationEnvelope(response.bodyAsText(), FederationContentResponse.serializer())
        } catch (e: Exception) {
            logException(method, e, "contentId=$contentId, peer=$peerKeyId")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Propose a moderation action on a piece of content — the CC 4.5.13
     * **reverse-quorum open-labeling path**. ANYONE (any adult member)
     * MAY propose; this is deliberately NOT the authoritative duty-holder
     * action (that is the gated ``POST /v1/safety/moderation``). It files
     * a report→``scores`` Contribution against [targetId] and opens the
     * **48-hour participation window** within which a present
     * moderator/steward may act unilaterally, else the community
     * (reverse-quorum of live responders) decides.
     *
     * [action] is the wire token — one of ``report`` | ``takedown`` |
     * ``question`` (see [ai.ciris.mobile.shared.viewmodels.ModerationAction]).
     * [reason] is an optional free-form rationale.
     *
     * Hits ``POST {nodeUrl}/v1/safety/reports`` — the FSD/MODERATION_CHILD_SAFETY.md
     * §4.4 "report → surface → act" surface, a NODE route (`src/safety/report.rs`),
     * so it goes to the node URL like every other safety call, never
     * to `$baseUrl` (on a with-AI install that is the agent, which does not
     * proxy it).
     *
     * **The route exists on neither host** (CIRISServer#665: no
     * `src/safety/report.rs`, no route literal). A 404 raises
     * [RouteNotOnThisHost] so the sheet says "this node can't take a proposal
     * yet" in words, instead of a status code dressed as a failure.
     *
     * [targetId] is the CONTENT the proposal names (a message or file id),
     * sent as `target_id`. It is not a key, so it is never sent as
     * `target_key_id`; the author's key, when the caller knows it, rides
     * separately as [targetKeyId]. The body is tolerant of either a
     * ``{"data": …}`` envelope or a bare object on response.
     */
    suspend fun proposeModeration(
        targetId: String,
        action: String,
        reason: String? = null,
        targetKeyId: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ModerationProposalResult {
        val method = "proposeModeration"
        logInfo(method, "POST $nodeUrl/v1/safety/reports target=$targetId action=$action reason=${reason?.length ?: 0} characters")
        val client = federationHttpClient()
        return try {
            val response = client.post("$nodeUrl/v1/safety/reports") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(jsonConfig.encodeToString(
                    JsonObject.serializer(),
                    buildJsonObject {
                        // The content the proposal names (CC 4.5.13: "against the target").
                        put("target_id", targetId)
                        // The contributor, only when the caller actually knows their key.
                        if (!targetKeyId.isNullOrBlank()) put("target_key_id", targetKeyId)
                        // report | takedown | question (the proposed action).
                        put("action", action)
                        // The open-labeling allegation token; rides `scores`.
                        put("allegation_type", "moderation:proposed:$action")
                        if (!reason.isNullOrBlank()) put("reason", reason)
                    },
                ))
            }
            if (response.status == HttpStatusCode.NotFound) {
                throw RouteNotOnThisHost("/v1/safety/reports")
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "Moderation proposal failed: ${response.status}")
            }
            // Tolerant parse — the window/contribution id may or may not be
            // echoed (the route is not yet live). Absence is not an error:
            // the 48h window is the constitutional default.
            val rawBody = response.bodyAsText()
            val root = runCatching { Json.parseToJsonElement(rawBody).jsonObject }.getOrNull()
            val data = root?.get("data")?.let {
                runCatching { it.jsonObject }.getOrNull()
            } ?: root
            ModerationProposalResult(
                contributionId = data?.get("contribution_id")?.jsonPrimitive?.contentOrNull
                    ?: data?.get("attestation_id")?.jsonPrimitive?.contentOrNull,
                windowClosesAt = data?.get("window_closes_at")?.jsonPrimitive?.contentOrNull,
            )
        } catch (e: Exception) {
            logException(method, e, "target=$targetId action=$action")
            throw e
        } finally {
            client.close()
        }
    }

    // ─── NodeCode share/add (/v1/system/peers/*) ─────────────────────────────
    //
    // NodeCode is the BOOTSTRAP UX for adding a peer; SAS verification
    // (above) is the post-add step that promotes UNKNOWN → TRUSTED.

    /**
     * Get a shareable NodeCode for the local agent's federation
     * identity. OBSERVER+ readable.
     *
     * Hits ``GET /v1/system/peers/my-node-code``.
     */
    suspend fun getMyNodeCode(
        transportHint: String? = null,
        aliasHint: String? = null,
    ): NodeCodeShareResponse {
        val method = "getMyNodeCode"
        // The AGENT's route (CIRISAgent routes/system/peers.py); a bare node
        // has no /v1/system/peers/* (CSD-032). Raise, never 404 into a banner.
        if (nodeSkip(method)) throw RouteNotOnThisHost("/v1/system/peers/my-node-code")
        logDebug(method, "GET /v1/system/peers/my-node-code aliasHint=${aliasHint != null}")
        val client = federationHttpClient()
        return try {
            val response = client.get("$baseUrl/v1/system/peers/my-node-code") {
                authHeader()?.let { header("Authorization", it) }
                if (transportHint != null) parameter("transport_hint", transportHint)
                if (aliasHint != null) parameter("alias_hint", aliasHint)
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "NodeCode share failed: ${response.status}")
            }
            decodeFederationEnvelope(response.bodyAsText(), NodeCodeShareResponse.serializer())
        } catch (e: Exception) {
            logException(method, e, "url=$baseUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Full federation identity aggregate — persist's
     * ``LocalIdentityAggregate`` (signing Ed25519 + optional ML-DSA-65,
     * Reticulum transport keys, content-encryption X25519 + ML-KEM-768)
     * plus the companion NodeCode identity. This is THE address the
     * production lens / registry servers use to reach this node.
     * OBSERVER+ readable.
     *
     * Hits ``GET /v1/system/peers/federation-identity``. Returns null
     * on the assistant's own 503 for it (persist identity not yet
     * initialized) so the caller can render an "initializing" state instead
     * of an error banner. Any other 503 is a read that failed.
     */
    suspend fun getFederationIdentityAggregate(): FederationIdentityResponse? {
        val method = "getFederationIdentityAggregate"
        // Agent-only (routes/system/peers.py); the node serves no aggregate (CSD-032).
        if (nodeSkip(method)) throw RouteNotOnThisHost("/v1/system/peers/federation-identity")
        logDebug(method, "GET /v1/system/peers/federation-identity")
        val client = federationHttpClient()
        return try {
            val response = client.get("$baseUrl/v1/system/peers/federation-identity") {
                authHeader()?.let { header("Authorization", it) }
            }
            if (!response.status.isSuccess()) {
                val no = answered(response, "Federation identity aggregate fetch failed: ${response.status}")
                // Its own word for "not ready yet". Any other 503 (it couldn't judge the session) is a read that failed (CSD-032).
                if (no.status != 503 || no.refusal.detail != "FEDERATION_IDENTITY_UNAVAILABLE") throw no
                logDebug(method, "federation identity not yet available (503)")
                null
            } else {
                decodeFederationEnvelope(response.bodyAsText(), FederationIdentityResponse.serializer())
            }
        } catch (e: Exception) {
            logException(method, e, "url=$baseUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Add a peer from a NodeCode string. Whitespace and dashes are
     * tolerated server-side. SYSTEM_ADMIN required.
     *
     * Hits ``POST /v1/system/peers/add-from-code``.
     */
    suspend fun addPeerFromNodeCode(code: String): NodeCodeAddResponse {
        val method = "addPeerFromNodeCode"
        // Agent-only (routes/system/peers.py, SYSTEM_ADMIN); a bare node has no
        // add-from-code, so say so instead of a raw 404 (CSD-033).
        if (nodeSkip(method)) throw RouteNotOnThisHost("/v1/system/peers/add-from-code")
        logInfo(method, "POST /v1/system/peers/add-from-code code=${code.length} characters")
        val client = federationHttpClient()
        return try {
            val response = client.post("$baseUrl/v1/system/peers/add-from-code") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(jsonConfig.encodeToString(
                    NodeCodeAddRequest.serializer(),
                    NodeCodeAddRequest(code = code),
                ))
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "NodeCode add failed: ${response.status}")
            }
            decodeFederationEnvelope(response.bodyAsText(), NodeCodeAddResponse.serializer())
        } catch (e: Exception) {
            logException(method, e, "code=${code.length} characters")
            throw e
        } finally {
            client.close()
        }
    }

    // ─── Self-at-login ceremony (/v1/self/login) ─────────────────────────────
    //
    // CEG self-at-login: roots a federation identity in a hardware key and
    // presents app/agent occurrences + a hardware_attestation blob. The node's
    // self_login admits the identity and promotes the occurrences. NOT in the
    // generated SDK yet — hand-written direct HTTP.

    /**
     * Perform the CEG self-at-login ceremony.
     *
     * Hits ``POST /v1/self/login``. On success the returned
     * [SelfLoginResponse.accessToken] (if present) is applied to this client.
     */
    suspend fun selfLogin(
        request: SelfLoginRequest,
        nodeUrl: String = LOCAL_NODE_URL,
    ): SelfLoginResponse {
        val method = "selfLogin"
        logInfo(method, "POST $nodeUrl/v1/self/login identityKey=${request.identityKeyId.take(16)}… occurrences=${request.occurrences.map { it.kind }}")
        val client = federationHttpClient()
        return try {
            // Plain unsigned POST to the LOCAL node. Any federation signing the
            // ceremony needs is performed by the node's substrate, not the app.
            val bodyText = jsonConfig.encodeToString(SelfLoginRequest.serializer(), request)
            val response = client.post("$nodeUrl/v1/self/login") {
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "Self-login failed: ${response.status}")
            }
            val parsed = decodeFederationEnvelope(response.bodyAsText(), SelfLoginResponse.serializer())
            parsed.accessToken?.let { setAccessToken(it) }
            parsed
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    // ─── Bilateral consent:replication peering (/v1/federation/*) ─────────────
    //
    // GET  /v1/federation/self-key-record → this node's SignedKeyRecord
    // POST /v1/federation/peering         → register peer + emit consent grant
    //
    // The consent-objects card drives these against TWO nodes (A and B), each
    // with its own base URL + token, so these methods take an explicit
    // [nodeUrl]/[token] rather than relying solely on the client's current
    // baseUrl. NOT in the generated SDK yet — hand-written direct HTTP.

    /**
     * Fetch a node's own [SignedKeyRecord].
     *
     * Hits ``GET {nodeUrl}/v1/federation/self-key-record``.
     *
     * `/v1/federation` is a SUBSTRATE prefix — served natively by the NODE and
     * never proxied from the brain — so [nodeUrl] defaults to [LOCAL_NODE_URL],
     * not to this client's [baseUrl] (which addresses the Python brain).
     */
    suspend fun getSelfKeyRecord(
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): SignedKeyRecord {
        val method = "getSelfKeyRecord"
        logDebug(method, "GET $nodeUrl/v1/federation/self-key-record")
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/federation/self-key-record") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "self-key-record fetch failed: ${response.status} for $nodeUrl")
            }
            // ciris-server returns the CANONICAL persist SignedKeyRecord, which nests
            // the fields under `record` ({"record":{"key_id":…,"pubkey_ed25519_base64":…}}).
            // The flat client model expects `key_id` at the top, so map the nested
            // shape here (tolerating a flat body too). We only need the identity fields.
            val text = response.bodyAsText()
            val root = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
                .parseToJsonElement(text).jsonObject
            val rec = root["record"]?.jsonObject ?: root
            val keyId = rec["key_id"]?.jsonPrimitive?.contentOrNull
                ?: throw RuntimeException("self-key-record missing key_id")
            SignedKeyRecord(
                keyId = keyId,
                publicKey = rec["pubkey_ed25519_base64"]?.jsonPrimitive?.contentOrNull,
                signature = rec["scrub_signature_classical"]?.jsonPrimitive?.contentOrNull,
                algorithm = rec["algorithm"]?.jsonPrimitive?.contentOrNull,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Lightweight liveness probe for the local **ciris-server** node read API.
     *
     * Issues a raw `GET {nodeUrl}/v1/identity`. Any HTTP response — including a
     * non-2xx like 404/401 — means the node process is up and serving, so this
     * returns true. Only a transport/connection failure (node not running)
     * returns false. Used by startup to degrade gracefully when richer endpoints
     * (e.g. /v1/setup/status) are unavailable on a node that is otherwise up.
     */
    // ---- Desktop browser sign-in (ported from ciris-server 0.5.165) --------
    // The node serves the browser flow because desktop has no native Google
    // SDK; the app polls for the result. Ported rather than copied wholesale:
    // the server's client tree does NOT carry the 2.9.14 three-step wizard, so
    // replacing our tree with theirs would have deleted it.
    /**
     * **Desktop browser sign-in: start it, then collect the session.**
     *
     * Desktop has no native Google SDK, so the node serves the browser flow and
     * the APP has to learn the result — two processes, one sign-in. The app
     * generates a nonce, opens the browser at [oauthBrowserLoginUrl], and polls
     * here until the node hands the bearer over. One-time: the first successful
     * collection removes it, so a leaked nonce cannot be replayed afterwards.
     *
     * `null` means NOT YET (the node answers 204) — the human is still in the
     * browser. That is deliberately distinct from a failure: a caller that
     * treated "not yet" as "failed" would abandon a sign-in that is still going.
     */
    suspend fun collectOAuthHandoff(
        appNonce: String,
        localNodeUrl: String = LOCAL_NODE_URL,
        /**
         * Accept a sign-in that completed without OUR nonce — a stray browser
         * tab opened at the plain `/login` URL. Off while we still expect our
         * own flow to land; the caller turns it on only after waiting, so the
         * bound path always wins when it exists.
         */
        allowUnbound: Boolean = false,
    ): OAuthHandoff? = (pollOAuthHandoff(appNonce, localNodeUrl, allowUnbound) as? OAuthHandoffPoll.Ready)?.handoff

    /**
     * Poll the desktop OAuth hand-off, distinguishing a TERMINAL node failure
     * from "still waiting" (#1098 follow-up).
     *
     * `collectOAuthHandoff` collapsed every non-204 to null, so a failed
     * sign-in — the node already reporting e.g. `auth.oauth.store_unavailable`
     * or `auth.oauth.flow_expired` — was indistinguishable from "the human is
     * still in the browser", and the caller spun the full ~3-minute timeout
     * instead of returning to Login with the reason. This surfaces the node's
     * own `reason_id`. Only a node-reported terminal state (a body carrying a
     * `reason_id`) stops the poll; an unrecognized non-success is treated as
     * transient so a boot blip does not abort a live sign-in.
     */
    suspend fun pollOAuthHandoff(
        appNonce: String,
        localNodeUrl: String = LOCAL_NODE_URL,
        allowUnbound: Boolean = false,
    ): OAuthHandoffPoll {
        val client = federationHttpClient()
        return try {
            val response = client.get(
                "$localNodeUrl/v1/auth/oauth/handoff?app_nonce=$appNonce&allow_unbound=$allowUnbound"
            )
            OAuthHandoffPoll.classify(
                response.status.value,
                if (response.status.value == 204) "" else response.bodyAsText(),
            )
        } catch (_: Exception) {
            OAuthHandoffPoll.Unclear
        } finally {
            client.close()
        }
    }

    /**
     * `GET {node}/v1/auth/signin-state` — what signing in would do here, asked
     * BEFORE anyone tries (CSD-081, CIRISClient#110). Unauthenticated. Null when
     * the node cannot say (an older node without the route, or unreachable):
     * the Login screen then says nothing rather than guessing.
     */
    suspend fun getSigninState(nodeUrl: String = LOCAL_NODE_URL): ai.ciris.mobile.shared.models.SigninState? {
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/auth/signin-state")
            if (!response.status.isSuccess()) return null
            jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.SigninState.serializer(), response.bodyAsText())
        } catch (e: Exception) {
            logDebug("getSigninState", "signin-state unavailable: ${e.message?.take(80)}")
            null
        } finally {
            client.close()
        }
    }

    /**
     * `claimed` from `GET /v1/auth/signin-state` as sent: true, false, or null when the node did not answer or sent no
     * such member. [getSigninState]'s model defaults an absent member to false, which the check after a reset
     * (CSD-039, ResetCheck) must not take as "no owner".
     */
    suspend fun signinClaimed(nodeUrl: String = baseUrl): Boolean? {
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/auth/signin-state")
            if (!response.status.isSuccess()) return null
            (Json.parseToJsonElement(response.bodyAsText()) as? JsonObject)?.get("claimed")
                ?.let { it as? JsonPrimitive }?.takeIf { !it.isString }?.booleanOrNull
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        } finally {
            client.close()
        }
    }

    /** The browser URL that starts a desktop sign-in for [provider]. */
    fun oauthBrowserLoginUrl(
        provider: String,
        appNonce: String,
        localNodeUrl: String = LOCAL_NODE_URL,
    ): String = "$localNodeUrl/v1/auth/oauth/$provider/login?app_nonce=$appNonce"

    /**
     * The browser URL that starts a HELD sign-in (CIRISServer#980, 0.6.8; loopback only): the node verifies the
     * provider's answer and stops, with no user, session or claim, and the hand-off for [appNonce] answers
     * `status: "held"`. First run's way to sign in on a platform with no native provider control.
     */
    fun oauthHoldLoginUrl(
        provider: String,
        appNonce: String,
        localNodeUrl: String = LOCAL_NODE_URL,
    ): String = "$localNodeUrl/v1/auth/oauth/$provider/login?app_nonce=$appNonce&intent=hold"

    /**
     * `POST {node}/v1/auth/native/{provider}` `{"hold": …}`: redeem a held sign-in at Apply (CIRISServer#980).
     * The answer is the native sign-in's (an owner session). A refusal is a [NodeRefusal] by its reason id
     * (`auth.oauth.hold_expired`, `auth.oauth.hold_unknown`, `auth.oauth.hold_wrong_provider`, ...). One use.
     */
    suspend fun redeemHeldSignIn(
        provider: String,
        hold: String,
        localNodeUrl: String = LOCAL_NODE_URL,
    ): String {
        val method = "redeemHeldSignIn"
        logInfo(method, "POST $localNodeUrl/v1/auth/native/$provider (hold)")
        val client = federationHttpClient()
        return try {
            val response = client.post("$localNodeUrl/v1/auth/native/$provider") {
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("hold", hold) }.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw NodeRefusal.fromBody(response.status.value, raw)
            val tokenValue = Json.parseToJsonElement(raw).jsonObject["access_token"]?.jsonPrimitive?.content
            if (tokenValue.isNullOrBlank()) throw RuntimeException("held sign-in: no access_token in the answer")
            tokenValue
        } catch (e: Exception) {
            logException(method, e, "localNodeUrl=$localNodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * The OAuth providers this deployment actually has credentials for.
     *
     * A provider only appears here when the node was provisioned with its
     * client_id AND client_secret (the PKCE secret CI bakes from GH secrets into
     * `oauth.json`; see `oauth_provider_sync.py` — an unprovisioned provider is
     * skipped). So an empty/`google`-less list is the authoritative "sign-in with
     * Google is NOT wired on this build" signal, and the Login screen greys the
     * button out rather than offering a door that opens onto redirect_uri_mismatch.
     *
     * Served natively by the node on :4243 and proxied through the agent's front
     * door on :8080, so it answers in both node and agent mode.
     *
     * An empty list is an answer. No answer, a refusal and a body this client
     * cannot read are thrown: a node that said nothing has not said "not offered".
     */
    suspend fun getOAuthProviders(nodeUrl: String = baseUrl): List<String> {
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/auth/oauth/providers")
            if (!response.status.isSuccess()) throw answered(response, "API error: HTTP ${response.status}")
            val root = jsonConfig.parseToJsonElement(response.bodyAsText()).jsonObject
            // Tolerate {providers:[...]} and {data:{providers:[...]}}, where each
            // entry is either a bare "google" string or an object with a name/
            // provider/id field.
            val arr = (root["providers"] ?: (root["data"] as? JsonObject)?.get("providers"))
                as? kotlinx.serialization.json.JsonArray ?: throw IllegalStateException("no list of providers in the answer")
            arr.mapNotNull { el ->
                when (el) {
                    is JsonPrimitive -> el.content
                    is JsonObject -> (el["name"] ?: el["provider"] ?: el["id"])
                        ?.let { (it as? JsonPrimitive)?.content }
                    else -> null
                }
            }.map { it.lowercase() }
        } finally {
            client.close()
        }
    }

    /**
     * Does [url] answer at all — transport-level liveness, nothing more.
     *
     * Separate from [isLocalNodeUp], which asks `/v1/identity` and therefore
     * answers a question about node STATE. A caller waiting for a restart wants
     * "is anything serving here", and CIRISClient#52 is what happens when those
     * two are the same function: the reconfigure hold polled an identity
     * aggregate 180 times while the node answered /health throughout.
     *
     * Any HTTP response counts, including a non-2xx: something replied, so the
     * socket is up and the node is listening. Only a transport failure is false.
     */
    suspend fun isEndpointAnswering(url: String): Boolean {
        val client = federationHttpClient()
        return try {
            client.get(url)
            true
        } catch (_: Exception) {
            false
        } finally {
            client.close()
        }
    }

    suspend fun isLocalNodeUp(nodeUrl: String = baseUrl): Boolean {
        val client = federationHttpClient()
        return try {
            client.get("$nodeUrl/v1/identity")
            true
        } catch (_: Exception) {
            false
        } finally {
            client.close()
        }
    }

    /**
     * Drive THIS device's LOCAL node to **mint the founder's hardware-rooted
     * USER federation identity** — `POST {localNodeUrl}/v1/self/identity`.
     *
     * The app performs NO crypto. The local ciris-server mints the hybrid
     * Ed25519 + ML-DSA-65 keypair in its keyring/substrate, custodied per the
     * chosen [backend] (`pkcs11`=YubiKey / `platform-sealed`=TPM·SE /
     * `software`=dev), writes the genesis CEG object to its outbox, and returns
     * the public result: the `key_id`, the shareable `CIRIS-V2-…` [fedcode], the
     * pubkeys, and the honest `hardware_type`. This is a plain owner-session
     * POST (Bearer [token]); there is no x-ciris signing in Kotlin.
     *
     * Mirrors `CIRISServer/src/identity.rs` `self_identity_handler`. All request
     * fields are optional — the node defaults the backend to `platform-sealed`
     * and the alias to `<node>-user`.
     *
     * @param label optional human display name → the `label-fingerprint` key_id.
     * @param backend optional custody hint: `pkcs11` | `platform-sealed` |
     *        `software`. Unknown values are rejected by the node (400).
     * @param provision for `pkcs11`: provision an empty PIV slot via `ykman`.
     * @param pivSlot for `pkcs11`: the PIV slot (default `9c`).
     * @param localNodeUrl base URL of THIS device's local node ([LOCAL_NODE_URL]).
     */
    suspend fun mintUserIdentity(
        label: String? = null,
        backend: String? = null,
        provision: Boolean? = null,
        pivSlot: String? = null,
        localNodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): MintedIdentity {
        val method = "mintUserIdentity"
        logInfo(method, "POST $localNodeUrl/v1/self/identity backend=${backend ?: "(default)"} label=${label != null}")
        val client = federationHttpClient()
        return try {
            val request = MintIdentityRequest(
                backend = backend,
                label = label,
                provision = provision,
                pivSlot = pivSlot,
            )
            val bodyText = jsonConfig.encodeToString(MintIdentityRequest.serializer(), request)
            val response = client.post("$localNodeUrl/v1/self/identity") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                // Typed, so a caller branches on the id (self_identity.alias_held:
                // this home already holds that key) instead of scraping a message.
                throw nodeRefusal(method, response.status, raw)
            }
            // The node returns a FLAT JSON object (no `{"data": …}` envelope);
            // decodeFederationEnvelope tolerates the unwrapped shape.
            decodeFederationEnvelope(raw, MintedIdentity.serializer())
        } catch (e: Exception) {
            logException(method, e, "localNodeUrl=$localNodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Attach an OAuth identity to an existing certificate — `POST
     * {localNodeUrl}/v1/self/oauth-link`.
     *
     * CIRISServer#432, the client half. The node has routed this all along
     * (`src/auth/oauth_link.rs`), and nothing called it: the generated SDK
     * targets `/v1/users/{userId}/oauth-links`, which the node does not route,
     * so the one surface that could fix a locally-claimed node was unreachable.
     * That is the original field report — a node claimed with a username and
     * password could never have Google attached to it.
     *
     * PASS [email], not [externalId], for a human. Nobody can look up their own
     * Google `sub`; an address is the handle a person actually holds. The node
     * writes it to the cert as a provisioning slot and stamps the verified
     * provider pair on the next successful sign-in, after which the address
     * stops being load-bearing.
     *
     * Owner-gated (SYSTEM_ADMIN + FullAccess) and it refuses a delegated
     * session, because this writes a stored row that would outlive an in-memory
     * grant. Refusals carry a `reason_id`, so "not signed in" and "signed in but
     * not the owner" are answers a UI can tell apart.
     *
     * @param waId certificate to link; omit for the node's ROOT (the owner),
     *   which is the case this exists for.
     */
    suspend fun linkOAuthIdentity(
        provider: String,
        email: String? = null,
        externalId: String? = null,
        waId: String? = null,
        localNodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): OAuthLinkResult {
        val method = "linkOAuthIdentity"
        logInfo(method, "POST $localNodeUrl/v1/self/oauth-link provider=$provider by=${if (email != null) "email" else "external_id"}")
        val client = federationHttpClient()
        return try {
            val body = buildJsonObject {
                put("provider", provider)
                waId?.let { put("wa_id", it) }
                email?.let { put("email", it) }
                externalId?.let { put("external_id", it) }
            }
            val response = client.post("$localNodeUrl/v1/self/oauth-link") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
            val raw = response.bodyAsText()
            val obj = try { Json.parseToJsonElement(raw).jsonObject } catch (_: Exception) { null }
            if (!response.status.isSuccess()) {
                // Carry the node's reason_id through — it is the difference
                // between "sign in" and "sign in as the owner".
                val reason = obj?.get("reason_id")?.jsonPrimitive?.contentOrNull
                val detail = obj?.get("error")?.jsonPrimitive?.contentOrNull
                    ?: obj?.get("detail")?.jsonPrimitive?.contentOrNull
                throw RuntimeException(detail ?: "Could not link $provider (${response.status})", null).also {
                    logError(method, "status=${response.status} reason_id=${reason ?: "<none>"} answer=${answerForLog(raw)}")
                }
            }
            OAuthLinkResult(
                provider = obj?.get("provider")?.jsonPrimitive?.contentOrNull ?: provider,
                linked = obj?.get("linked")?.jsonPrimitive?.booleanOrNull ?: false,
                isPrimary = obj?.get("is_primary")?.jsonPrimitive?.booleanOrNull ?: false,
            )
        } catch (e: Exception) {
            logException(method, e, "localNodeUrl=$localNodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Register a peer on [nodeUrl] and emit this node's consent:replication
     * grant scoped to [PeeringRequest.attestationPrefixes]. Owner/admin-gated
     * server-side.
     *
     * Hits ``POST {nodeUrl}/v1/federation/peering``.
     */
    suspend fun postPeering(
        request: PeeringRequest,
        nodeUrl: String = baseUrl,
        token: String? = accessToken,
    ): PeeringResponse {
        val method = "postPeering"
        logInfo(method, "POST $nodeUrl/v1/federation/peering peer=${request.peerKeyId.take(16)}… prefixes=${request.attestationPrefixes}")
        val client = federationHttpClient()
        return try {
            val response = client.post("$nodeUrl/v1/federation/peering") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(jsonConfig.encodeToString(PeeringRequest.serializer(), request))
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "peering failed: ${response.status} for $nodeUrl")
            }
            decodeFederationEnvelope(response.bodyAsText(), PeeringResponse.serializer())
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, peer=${request.peerKeyId}")
            throw e
        } finally {
            client.close()
        }
    }

    // ─── NodeCode bootstrap + node-ownership claim (CEG §0.10) ────────────────
    //
    // GET  {nodeUrl}/v1/federation/node-code → the node's own NodeCode (PUBLIC,
    //      unauthenticated). Used to identity-pin a freshly-connected node: the
    //      served code's key_id + pubkey must match the code the founder scanned.
    // POST {localNodeUrl}/v1/setup/claim-remote → drive the LOCAL node to claim a
    //      remote/target node on the owner's behalf. The LOCAL node decodes the
    //      NodeCode, builds + JCS-canonicalizes + HYBRID-SIGNS the owner-binding
    //      delegates_to(user → target, infra:*) IN ITS SUBSTRATE with the owner's
    //      identity, and POSTs it to the target node's /v1/setup/root. The app
    //      performs NO crypto — it only calls claim-remote and shows the result.
    //
    // NOT in the generated SDK — hand-written direct HTTP. claim-remote is a plain
    // UNSIGNED localhost POST: the local node authenticates the operator via the
    // normal session, so there is no x-ciris signing in Kotlin.

    /**
     * Fetch a node's own NodeCode from `GET {nodeUrl}/v1/federation/node-code`.
     *
     * UNAUTHENTICATED — the NodeCode is a PUBLIC bootstrap handle. The caller
     * uses the returned [NodeCodeShareResponse.code] (decoded locally) to
     * identity-pin the node: confirm its key_id + pubkey match the code the user
     * scanned/pasted before trusting the connection.
     */
    suspend fun getNodeCode(nodeUrl: String = baseUrl): NodeCodeShareResponse {
        val method = "getNodeCode"
        logDebug(method, "GET $nodeUrl/v1/federation/node-code")
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/federation/node-code")
            if (!response.status.isSuccess()) {
                throw answered(response, "node-code fetch failed: ${response.status} for $nodeUrl")
            }
            decodeFederationEnvelope(response.bodyAsText(), NodeCodeShareResponse.serializer())
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * The CEG-native node list — `GET {nodeUrl}/v1/setup/owned-nodes`. Returns the
     * nodes owned by this node's bound owner (its fed ID), PROJECTED from the
     * `delegates_to(user → node)` owner-binding objects in the graph (NOT a
     * client-side store). By construction the local node appears once self-claimed.
     */
    suspend fun getOwnedNodes(nodeUrl: String = LOCAL_NODE_URL): OwnedNodesDto =
        // Ten screens ask who owns this device: one open at a time (OpenReads).
        openReads.join("GET /v1/setup/owned-nodes", nodeUrl, accessToken) { readOwnedNodes(nodeUrl) }

    private suspend fun readOwnedNodes(nodeUrl: String): OwnedNodesDto {
        val method = "getOwnedNodes"
        logDebug(method, "GET $nodeUrl/v1/setup/owned-nodes")
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/setup/owned-nodes")
            if (!response.status.isSuccess()) {
                throw nodeRefusal(method, response.status, runCatching { response.bodyAsText() }.getOrDefault(""))
            }
            jsonConfig.decodeFromString(OwnedNodesDto.serializer(), response.bodyAsText())
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **Which ownership state is this node in?** — for a self-claim that could
     * not go ahead (CIRISClient#184 item 3). Never throws.
     *
     * The two node-side signals ciris-server 0.5.231 serves for this, both
     * loopback reads needing no session:
     *
     * 1. `GET /v1/setup/owned-nodes` → `owner` (`src/auth/bootstrap.rs:1619`):
     *    the CEG owner-binding, the predicate every owner-gated route consults.
     *    A non-blank owner is decisive — [NodeOwnership.CLAIMED].
     * 2. `GET /v1/setup/status` → `setup_required` (`src/auth/bootstrap.rs:1653`,
     *    `is_first_run` at `:349` — "no ROOT WaCert"). `false` with no binding is
     *    [NodeOwnership.LEGACY_OWNED]; `true` is [NodeOwnership.FRESH].
     *
     * A BARE 404 on `owned-nodes` (no `reason_id`) is a node older than the
     * route: [NodeOwnershipProbe.RouteAbsent]. Anything else that is not an
     * answer is [NodeOwnershipProbe.Unknown], never a guess of FRESH.
     */
    suspend fun probeNodeOwnershipForClaim(nodeUrl: String = LOCAL_NODE_URL): NodeOwnershipProbe {
        val method = "probeNodeOwnershipForClaim"
        val client = federationHttpClient(requestTimeoutMillis = 10_000)
        return try {
            val owned = client.get("$nodeUrl/v1/setup/owned-nodes")
            val ownedBody = owned.bodyAsText()
            if (!owned.status.isSuccess()) {
                val refusal = NodeRefusal.fromBody(owned.status.value, ownedBody)
                return if (owned.status.value == 404 && refusal.reasonId == null) {
                    logInfo(method, "owned-nodes is a bare 404 at $nodeUrl — node predates the route")
                    NodeOwnershipProbe.RouteAbsent
                } else {
                    NodeOwnershipProbe.Unknown("owned-nodes ${owned.status.value} ${refusal.reasonId ?: ""}".trim())
                }
            }
            val owner = jsonConfig.decodeFromString(OwnedNodesDto.serializer(), ownedBody).owner
            if (!owner.isNullOrBlank()) {
                logInfo(method, "CLAIMED (owner=$owner)")
                return NodeOwnershipProbe.Known(NodeOwnership.CLAIMED)
            }
            val status = client.get("$nodeUrl/v1/setup/status")
            if (!status.status.isSuccess()) {
                return NodeOwnershipProbe.Unknown("setup/status ${status.status.value}")
            }
            // A narrow read: the generated setup model is the BRAIN's, and this is the node.
            val setupRequired = Regex("\"setup_required\"\\s*:\\s*(true|false)")
                .find(status.bodyAsText())?.groupValues?.get(1)?.toBooleanStrictOrNull()
                ?: return NodeOwnershipProbe.Unknown("setup/status carried no setup_required")
            val state = nodeOwnershipFrom(ownerBinding = null, nodeSetupRequired = setupRequired)
            logInfo(method, "$state (owner_binding=<none>, setup_required=$setupRequired)")
            NodeOwnershipProbe.Known(state)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarn(method, "ownership probe got no answer from $nodeUrl: ${e.message}")
            NodeOwnershipProbe.Unknown(e.message ?: e::class.simpleName ?: "exception")
        } finally {
            client.close()
        }
    }

    /**
     * Drive the LOCAL node to claim a remote/target node on the owner's behalf —
     * `POST {localNodeUrl}/v1/setup/claim-remote`.
     *
     * The body is `{ node_code, claim_pin, cohort_scope }`. The LOCAL node decodes
     * the [nodeCode], builds + JCS-canonicalizes + HYBRID-SIGNS the owner-binding
     * `delegates_to(user → target, infra:*)` IN ITS SUBSTRATE with the owner's
     * identity, and POSTs it to the target node's `/v1/setup/root`. The app does
     * NO crypto: this is a plain UNSIGNED localhost POST and the local node
     * authenticates the operator via the normal session (Bearer [token]).
     *
     * @param localNodeUrl base URL of THIS device's local node (defaults to
     *        [LOCAL_NODE_URL]). NOT the target node — the local node reaches the
     *        target itself.
     * @return the parsed [ClaimRemoteResponse]. A non-2xx is an answer and throws a
     *         [NodeRefusal] with the node's `reason_id`, status, body and `Retry-After`
     *         (CIRISClient#642); any other exception is no answer.
     */
    suspend fun claimRemote(
        nodeCode: String,
        claimPin: String,
        cohortScope: String,
        localNodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
        ownerPassword: String? = null,
        ownerUsername: String? = null,
        // NODE VENDOR DRIFT #11 (restored after the 2.9.28 re-vendor dropped it):
        // an OAuth owner has NO password, so without these two the claim succeeds
        // and the owner can then authenticate to NOTHING (CIRISServer#384).
        ownerOauthProvider: String? = null,
        ownerOauthExternalId: String? = null,
        // Another device's address (0.5.218, `claim.no_route`): see
        // [ClaimRemoteRequest.targetUrl]. Null on the self-claim.
        targetUrl: String? = null,
    ): ClaimRemoteResponse {
        val method = "claimRemote"
        // Log WHETHER an owner session path is being installed, and which kind.
        // #384 was invisible for exactly this reason: the claim reported success
        // and nothing said the owner had no way back in.
        val sessionPath = when {
            ownerPassword != null -> "password"
            ownerOauthProvider != null && ownerOauthExternalId != null -> "oauth:$ownerOauthProvider"
            else -> "NONE (owner will have no session path)"
        }
        logInfo(method, "POST $localNodeUrl/v1/setup/claim-remote node_code=${nodeCode.take(20)}… cohort=$cohortScope owner_session=$sessionPath")
        val client = federationHttpClient()
        return try {
            // Both halves or neither — a half pair is a ROOT cert the OAuth
            // sign-in lookup cannot key on, which silently reproduces #384.
            val oauthPair = ownerOauthProvider
                ?.takeIf { it.isNotBlank() }
                ?.let { pr -> ownerOauthExternalId?.takeIf { it.isNotBlank() }?.let { pr to it } }
            val request = ClaimRemoteRequest(
                nodeCode = nodeCode,
                claimPin = claimPin,
                cohortScope = cohortScope,
                ownerPassword = ownerPassword,
                ownerUsername = ownerUsername,
                ownerOauthProvider = oauthPair?.first,
                ownerOauthExternalId = oauthPair?.second,
                targetUrl = targetUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() },
            )
            val bodyText = jsonConfig.encodeToString(ClaimRemoteRequest.serializer(), request)
            val response = client.post("$localNodeUrl/v1/setup/claim-remote") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw, response.headers["Retry-After"])
            decodeFederationEnvelope(raw, ClaimRemoteResponse.serializer())
        } catch (e: NodeRefusal) {
            throw e
        } catch (e: Exception) {
            logException(method, e, "localNodeUrl=$localNodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Collect the owner session ANOTHER device's claim left here —
     * `POST {nodeUrl}/v1/setup/claimed-session` (CIRISServer 0.5.218, #678).
     *
     * The new device's half of the second-device flow (CSD-093). The approving
     * device's `claim-remote` delivers the claim to this node's `setup/root`;
     * since 0.5.218 the session that claim mints is kept HERE for this
     * device's wizard instead of travelling back to the approver. The wizard
     * already holds the one-time claim PIN (it showed it), and the PIN is what
     * collects the session: once, within 15 minutes, over loopback.
     *
     * UNAUTHENTICATED by design: this device has no session yet, which is the
     * point. No password crosses the network and the token never leaves the
     * device.
     *
     * Throws [NodeRefusal] on a non-2xx: `auth.claim.pin_invalid` (401),
     * `auth.claim.no_pending_session` (404 WITH an id), and a bare 404 from a
     * node older than 0.5.218, where the route does not exist.
     */
    suspend fun collectClaimedSession(
        claimPin: String,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.ClaimedSessionGrant {
        val method = "collectClaimedSession"
        // Never the PIN: it is a live secret until the node is claimed.
        logInfo(method, "POST $nodeUrl/v1/setup/claimed-session")
        val client = federationHttpClient()
        return try {
            val bodyText = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.federation.ClaimedSessionRequest.serializer(),
                ai.ciris.mobile.shared.models.federation.ClaimedSessionRequest(claimPin = claimPin.trim()),
            )
            val response = client.post("$nodeUrl/v1/setup/claimed-session") {
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.ClaimedSessionGrant.serializer(),
                raw,
            )
        } catch (e: NodeRefusal) {
            throw e
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    // ─── ADD A DEVICE (CIRISServer 0.5.231, FSD/ADD_DEVICE.md; CSD-093 / CSD-094) ───

    /**
     * One add-device call: [method] `nodeUrl + path`, an optional JSON [body],
     * the client's bearer when [withSession]. A non-2xx is a [NodeRefusal] —
     * `{error, reason_id}` with an `add_device.*` id, or no id at all for a
     * bare 404 from a node older than 0.5.231.
     */
    private suspend fun addDeviceCall(
        method: String,
        verb: HttpMethod,
        nodeUrl: String,
        path: String,
        body: String?,
        withSession: Boolean,
    ): String {
        logInfo(method, "${verb.value} $nodeUrl$path")
        // The node waits up to 30 s for the other device's address before it can
        // answer 503 with Retry-After, so at 30 s the client gave up first and the
        // person saw a raw timeout. 0.5.245 waits 25 s.
        val client = federationHttpClient(requestTimeoutMillis = ADD_DEVICE_TIMEOUT_MS)
        return try {
            val response = client.request("$nodeUrl$path") {
                this.method = verb
                if (withSession) accessToken?.let { header("Authorization", "Bearer $it") }
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body ?: "{}")
                }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                // 503 add_device.owner_route_pending carries Retry-After (CIRISServer#798).
                throw nodeRefusal(method, response.status, raw, response.headers["Retry-After"])
            }
            raw
        } catch (e: NodeRefusal) {
            throw e
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * `POST /v1/setup/add-device {code, label, device_class}` on a 0.6 node
     * (edition 2): the new device's request, 202 `{state: "dialling", ...}`.
     * The 0.5 body ([addDeviceStart]) is refused there `add_device.malformed_body`.
     */
    suspend fun addDeviceStartSix(
        code: String,
        label: String?,
        deviceClass: String,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.AddDeviceProgress {
        val body = jsonConfig.encodeToString(
            ai.ciris.mobile.shared.models.federation.AddDeviceStartRequestSix.serializer(),
            ai.ciris.mobile.shared.models.federation.AddDeviceStartRequestSix(
                code = code.trim(),
                label = label?.trim()?.ifBlank { null },
                deviceClass = deviceClass,
            ),
        )
        val raw = addDeviceCall("addDeviceStartSix", HttpMethod.Post, nodeUrl, "/v1/setup/add-device", body, withSession = false)
        return decodeFederationEnvelope(raw, ai.ciris.mobile.shared.models.federation.AddDeviceProgress.serializer())
    }

    /** `GET /v1/setup/add-device` — where this device's request stands. */
    suspend fun addDeviceStatus(
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.AddDeviceProgress {
        val raw = addDeviceCall("addDeviceStatus", HttpMethod.Get, nodeUrl, "/v1/setup/add-device", null, withSession = false)
        return decodeFederationEnvelope(raw, ai.ciris.mobile.shared.models.federation.AddDeviceProgress.serializer())
    }

    /**
     * `POST /v1/setup/add-device/session {pickup}` on THIS device's own node (loopback, no bearer): collect
     * the owner session the join earned, once, within 15 minutes of the seat and only while the progress
     * says `session: "waiting"`. [pickup] is the `session_pickup` the start answered with: a credential,
     * never logged. 401 `add_device.session_pickup_invalid`, 409 `add_device.session_not_ready`, 404
     * `add_device.session_collected`.
     */
    suspend fun collectAddDeviceSession(
        pickup: String,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.ClaimedSessionGrant {
        val body = jsonConfig.encodeToString(
            ai.ciris.mobile.shared.models.federation.AddDeviceSessionRequest.serializer(),
            ai.ciris.mobile.shared.models.federation.AddDeviceSessionRequest(pickup = pickup),
        )
        // Never the pickup in the log line: addDeviceCall logs only the verb and the path.
        val raw = addDeviceCall("collectAddDeviceSession", HttpMethod.Post, nodeUrl, "/v1/setup/add-device/session", body, withSession = false)
        return decodeFederationEnvelope(raw, ai.ciris.mobile.shared.models.federation.ClaimedSessionGrant.serializer())
    }

    /**
     * `DELETE /v1/setup/add-device` — cancel this device's request: the node
     * stops it here. It sends nothing to the other device (`cancel_join`).
     */
    suspend fun addDeviceCancel(
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.AddDeviceProgress {
        val raw = addDeviceCall("addDeviceCancel", HttpMethod.Delete, nodeUrl, "/v1/setup/add-device", null, withSession = false)
        return decodeFederationEnvelope(raw, ai.ciris.mobile.shared.models.federation.AddDeviceProgress.serializer())
    }

    /**
     * `POST /v1/self/add-device {seconds?}` — the owner opens "Add a device" and gets the person's contact
     * code (CSD-094; CIRISServer `e06b8e71` `src/add_device.rs:1350`). A second press while the window is
     * open re-issues the code and restarts the window. The answer carries the code: never log it.
     */
    suspend fun openAddDevice(
        seconds: Long? = null,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.OpenAddDeviceResponse {
        val body = jsonConfig.encodeToString(
            ai.ciris.mobile.shared.models.federation.OpenAddDeviceBody.serializer(),
            ai.ciris.mobile.shared.models.federation.OpenAddDeviceBody(seconds),
        )
        val raw = addDeviceCall("openAddDevice", HttpMethod.Post, nodeUrl, "/v1/self/add-device", body, withSession = true)
        return decodeFederationEnvelope(raw, ai.ciris.mobile.shared.models.federation.OpenAddDeviceResponse.serializer())
    }

    /** `GET /v1/self/add-device` — the codes on screen, newest first, and the window. */
    suspend fun listAddDevice(
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.AddDeviceList {
        val raw = addDeviceCall("listAddDevice", HttpMethod.Get, nodeUrl, "/v1/self/add-device", null, withSession = true)
        return decodeFederationEnvelope(raw, ai.ciris.mobile.shared.models.federation.AddDeviceList.serializer())
    }

    /** `DELETE /v1/self/add-device` — stop accepting; codes already held stay. */
    suspend fun closeAddDevice(
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.CloseAddDeviceResponse {
        val raw = addDeviceCall("closeAddDevice", HttpMethod.Delete, nodeUrl, "/v1/self/add-device", null, withSession = true)
        return decodeFederationEnvelope(raw, ai.ciris.mobile.shared.models.federation.CloseAddDeviceResponse.serializer())
    }

    /** `POST /v1/self/add-device/{link}/confirm` — the two screens match. Releases the join; it is not "added". */
    suspend fun confirmAddDevice(
        link: Long,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.ConfirmAddDeviceResponse {
        val raw = addDeviceCall("confirmAddDevice", HttpMethod.Post, nodeUrl, "/v1/self/add-device/${link}/confirm", "{}", withSession = true)
        return decodeFederationEnvelope(raw, ai.ciris.mobile.shared.models.federation.ConfirmAddDeviceResponse.serializer())
    }

    /** `POST /v1/self/add-device/{link}/deny` — no; nothing is written about the device. */
    suspend fun denyAddDevice(
        link: Long,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.DenyAddDeviceResponse {
        val raw = addDeviceCall("denyAddDevice", HttpMethod.Post, nodeUrl, "/v1/self/add-device/${link}/deny", "{}", withSession = true)
        return decodeFederationEnvelope(raw, ai.ciris.mobile.shared.models.federation.DenyAddDeviceResponse.serializer())
    }

    /**
     * `GET /v1/self/roster/proposals` (CIRISServer#794, `src/self_devices.rs:1428-1451`)
     * — every held change to the owner's own device keys, decided now. Owner
     * session. A node without #794 answers a bare 404.
     */
    suspend fun getRosterProposals(
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.RosterProposalsResponse {
        val raw = addDeviceCall("getRosterProposals", HttpMethod.Get, nodeUrl, "/v1/self/roster/proposals", null, withSession = true)
        return decodeFederationEnvelope(raw, ai.ciris.mobile.shared.models.federation.RosterProposalsResponse.serializer())
    }

    /**
     * `POST /v1/self/roster/proposals/{id}/assent` or `/object`, body `{}`
     * (`answer_proposal`, `src/self_devices.rs:1478-1541`): THIS device signs
     * its answer to a change another of the person's devices proposed.
     * 404 `self.roster_proposal_unknown`; 409 `self.roster_own_proposal`.
     */
    suspend fun answerRosterProposal(
        proposalId: String,
        assent: Boolean,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.RosterAnswerResponse {
        val id = proposalId.encodeURLPathPart()
        // Two literal paths, not one with the verb spliced in, so each route is citable.
        val path = if (assent) "/v1/self/roster/proposals/$id/assent" else "/v1/self/roster/proposals/$id/object"
        val raw = addDeviceCall("answerRosterProposal", HttpMethod.Post, nodeUrl, path, "{}", withSession = true)
        return decodeFederationEnvelope(raw, ai.ciris.mobile.shared.models.federation.RosterAnswerResponse.serializer())
    }

    /**
     * **Upgrade an existing (already-owned) node to a fed-ID owner-binding** —
     * `POST {localNodeUrl}/v1/self/upgrade-owner`. The WAs-need-fed-IDs migration:
     * a node owned the legacy way (a password/OAuth ROOT WA with NO fed-ID) is
     * re-rooted on a fed-ID by persisting `delegates_to(fed-ID → node)` — the
     * existing login is PRESERVED (non-destructive owner-binding model).
     *
     * PREREQ: a fed-ID must already be minted on the node ([mintUserIdentity]) and
     * [token] must be the EXISTING owner's session (password/OAuth login). Returns
     * `{ owner, node_key_id, owner_binding_attestation_id }`.
     *
     * Sent with NO body: the node signs with the key the mint made active. Any body, `{}` too, is read as a
     * binding staged elsewhere and refused (CIRISClient#629).
     */
    suspend fun upgradeOwnerToFedId(
        localNodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): String {
        val method = "upgradeOwnerToFedId"
        logInfo(method, "POST $localNodeUrl/v1/self/upgrade-owner")
        val client = federationHttpClient()
        return try {
            val response = client.post("$localNodeUrl/v1/self/upgrade-owner") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw nodeRefusal(method, response.status, raw)
            }
            raw
        } catch (e: Exception) {
            logException(method, e, "localNodeUrl=$localNodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **Record the bound owner's self-declared age band** — `POST {localNodeUrl}/v1/self/age`.
     * The wizard-time, loopback + owner-session path (the app does NO crypto): the
     * LOCAL node records the self-declared age for its bound owner fed-ID in its
     * substrate. Run AFTER the claim (the owner must exist) with the owner session.
     * [band] is one of `minor`, `under_13`, `13_15`, `16_17`, `adult`; anything else is refused here, unsent. Returns the raw JSON.
     */
    suspend fun setAgeSelf(
        band: String,
        localNodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): String {
        val method = "setAgeSelf"
        // Nothing outside the node's set is ever sent (the band is not logged: it is the person's answer).
        require(ai.ciris.mobile.shared.viewmodels.AgeBandWire.sendable(band)) { "age band outside the set the node takes" }
        logInfo(method, "POST $localNodeUrl/v1/self/age")
        val client = federationHttpClient()
        return try {
            val response = client.post("$localNodeUrl/v1/self/age") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody("{\"band\":\"$band\"}")
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                // A NodeRefusal, so a caller can tell a refusal by id from a node
                // that does not take the write (a bare 404) without
                // reading a message. The body is not logged: it may echo the band.
                throw NodeRefusal.fromBody(response.status.value, raw)
            }
            raw
        } catch (e: Exception) {
            // Never the node's own text: it may echo the band. Status and id only.
            logException(
                method,
                RuntimeException(if (e is NodeRefusal) "status=${e.statusCode} reason=${e.reasonId}" else e::class.simpleName ?: "error"),
                "localNodeUrl=$localNodeUrl",
            )
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **Read the owner's own recorded age band** — `GET {localNodeUrl}/v1/self/age`
     * (0.6.4+, owner session). Answers `{band, of, source}`. The band is the
     * node's READING of the stored statement, not an echo of what was sent: a
     * self-declared `adult` raises nothing and reads `unknown`, and an expired
     * statement reads `unknown` too. Returns the band string as the node gave
     * it. The band is not logged: it is the person's answer.
     */
    suspend fun getAgeSelf(
        localNodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): String {
        val method = "getAgeSelf"
        logDebug(method, "GET $localNodeUrl/v1/self/age")
        val client = federationHttpClient()
        return try {
            val response = client.get("$localNodeUrl/v1/self/age") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw NodeRefusal.fromBody(response.status.value, raw)
            (kotlinx.serialization.json.Json.parseToJsonElement(raw) as? kotlinx.serialization.json.JsonObject)
                ?.get("band")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
                ?: throw RuntimeException("self age answer carries no band")
        } catch (e: Exception) {
            logException(
                method,
                RuntimeException(if (e is NodeRefusal) "status=${e.statusCode} reason=${e.reasonId}" else e::class.simpleName ?: "error"),
                "localNodeUrl=$localNodeUrl",
            )
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **The owner's own name** — `GET {localNodeUrl}/v1/self/name` (server 0.6.7,
     * CIRISServer#964). Answers `{display_name, source, of}`; the name is null
     * when none is stated. Returns (key id, name). A 0.6.6 node answers 404.
     */
    suspend fun getSelfName(localNodeUrl: String = LOCAL_NODE_URL, token: String? = accessToken): Pair<String?, String?> {
        val client = federationHttpClient()
        return try {
            val response = client.get("$localNodeUrl/v1/self/name") { token?.let { header("Authorization", "Bearer $it") } }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw NodeRefusal.fromBody(response.status.value, raw)
            val o = kotlinx.serialization.json.Json.parseToJsonElement(raw) as? kotlinx.serialization.json.JsonObject
            fun s(k: String) = (o?.get(k) as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
            s("of") to s("display_name")
        } finally {
            client.close()
        }
    }

    /** **State the owner's own name** — `PUT {localNodeUrl}/v1/self/name {"display_name"}` (server 0.6.7). */
    suspend fun putSelfName(name: String, localNodeUrl: String = LOCAL_NODE_URL, token: String? = accessToken) {
        val client = federationHttpClient()
        try {
            val response = client.put("$localNodeUrl/v1/self/name") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(kotlinx.serialization.json.buildJsonObject { put("display_name", kotlinx.serialization.json.JsonPrimitive(name)) }.toString())
            }
            if (!response.status.isSuccess()) throw NodeRefusal.fromBody(response.status.value, response.bodyAsText())
        } finally {
            client.close()
        }
    }

    /**
     * **Opt IN to the federation** — `POST {localNodeUrl}/v1/federation/announce`.
     * Ownership is self-scoped (private) by default; this promotes the owner-binding
     * self→FEDERATION and enables the node's identity announce so the community can
     * find and federate with it. Owner-session-gated + loopback-only; idempotent and
     * takes effect on the node's NEXT boot. Run AFTER the claim (the owner must
     * exist) with the owner session. Returns the parsed [AnnounceOwnershipResponse].
     */
    suspend fun announceOwnership(
        localNodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.AnnounceOwnershipResponse {
        val method = "announceOwnership"
        logInfo(method, "POST $localNodeUrl/v1/federation/announce")
        val client = federationHttpClient()
        return try {
            val response = client.post("$localNodeUrl/v1/federation/announce") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody("{}")
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                logException(method, RuntimeException("status=${response.status} answer=${answerForLog(raw)}"), "localNodeUrl=$localNodeUrl")
                // A NodeRefusal so the wizard can keep the node's reason id (or "not
                // served" on a bare 404) instead of an exception sentence.
                throw NodeRefusal.fromBody(response.status.value, raw)
            }
            decodeFederationEnvelope(raw, ai.ciris.mobile.shared.models.federation.AnnounceOwnershipResponse.serializer())
        } catch (e: Exception) {
            logException(method, e, "localNodeUrl=$localNodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * The devices [fedId] made known to the federation, by key: `GET {nodeUrl}/v1/federation/people/{fed_id}/nodes`
     * (public). A node that can't say answers `federation.people_nodes_not_in_62` or `federation.people_nodes_unavailable`,
     * thrown as a [NodeRefusal]: that is "not known", never "none".
     */
    suspend fun getAnnouncedNodes(fedId: String, nodeUrl: String = LOCAL_NODE_URL): List<String> {
        val method = "getAnnouncedNodes"
        logDebug(method, "GET $nodeUrl/v1/federation/people/{fed_id}/nodes")
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/federation/people/${fedId.encodeURLPathPart()}/nodes")
            if (!response.status.isSuccess()) {
                throw nodeRefusal(method, response.status, runCatching { response.bodyAsText() }.getOrDefault(""))
            }
            decodeFederationEnvelope(response.bodyAsText(), ai.ciris.mobile.shared.models.federation.AnnouncedNodesResponse.serializer()).nodes
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    // ─── Delegations (device-authorization grants) — owner authorizes an agent ──
    //
    // The owner approves a device code an agent generated out-of-band, minting a
    // delegated `dgrant:` token (owner authority + actor attribution). These drive
    // the local node only (owner session); the in-memory grant registry is the
    // interim home until the substrate-native delegation surface lands.

    /** List the owner's LIVE delegations — `GET {nodeUrl}/v1/auth/device/grants`. */
    suspend fun listDelegations(
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): List<ai.ciris.mobile.shared.models.federation.DelegationDto> {
        val method = "listDelegations"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/auth/device/grants") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw NodeRefusal.fromBody(response.status.value, raw)
            }
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.DelegationsResponse.serializer(),
                raw,
            ).grants
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Create a delegation the owner hands to an agent —
     * `POST {nodeUrl}/v1/auth/device/delegate`. The owner names a `label` and
     * chooses `mode`: `"create"` mints a fresh agent fed-ID, `"existing"` binds
     * an `existingKeyId`. Owner-session-gated. Returns a claim URL + PIN to hand
     * over (the agent then claims via `POST /v1/auth/device/claim`).
     */
    suspend fun createDelegation(
        label: String,
        mode: String, // "create" | "existing"
        existingKeyId: String? = null,
        scope: List<String> = listOf("owner:act-on-behalf"),
        constraints: ai.ciris.mobile.shared.models.federation.DelegationConstraints? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.CreateDelegationResponse {
        val method = "createDelegation"
        logInfo(method, "POST $nodeUrl/v1/auth/device/delegate mode=$mode")
        val client = federationHttpClient()
        return try {
            val body = DelegationBodies.delegate(label, mode, existingKeyId, scope, constraints)
            val response = client.post("$nodeUrl/v1/auth/device/delegate") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                // Full body — never truncate a server error (the createDelegation-500
                // lesson: the load-bearing verify_hybrid_required / attesting_key_id
                // detail lived past char 160). The node also logs it server-side.
                throw NodeRefusal.fromBody(response.status.value, raw)
            }
            val parsed = jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.CreateDelegationResponse.serializer(),
                raw,
            )
            // Best-effort transparency: if the offer body didn't embed the grant's
            // characteristics but the node sent the compact `x-ciris-delegation`
            // response header, parse it so the owner can review what they granted.
            if (parsed.delegation == null) {
                response.headers["x-ciris-delegation"]?.let { hdr ->
                    runCatching {
                        jsonConfig.decodeFromString(
                            ai.ciris.mobile.shared.models.federation.GrantCharacteristics.serializer(),
                            hdr,
                        )
                    }.getOrNull()?.let { return parsed.copy(delegation = it) }
                }
            }
            parsed
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Approve a pending device code — `POST {nodeUrl}/v1/auth/device/approve`.
     * The owner enters the `user_code` the agent showed them; approving mints the
     * delegated token. Owner-session-gated; this is the human-consent gate.
     *
     * Optional [constraints] TIGHTEN the grant on approval (the server can only
     * narrow, never widen) — same shape as the issue path.
     */
    suspend fun approveDeviceCode(
        userCode: String,
        constraints: ai.ciris.mobile.shared.models.federation.DelegationConstraints? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): String {
        val method = "approveDeviceCode"
        logInfo(method, "POST $nodeUrl/v1/auth/device/approve user_code=$userCode")
        val client = federationHttpClient()
        return try {
            val response = client.post("$nodeUrl/v1/auth/device/approve") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(DelegationBodies.userCode(userCode, constraints))
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw NodeRefusal.fromBody(response.status.value, raw)
            }
            raw
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /** Revoke all delegations to a client — `POST {nodeUrl}/v1/auth/device/revoke`. */
    suspend fun revokeDelegation(
        clientId: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): String {
        val method = "revokeDelegation"
        logInfo(method, "POST $nodeUrl/v1/auth/device/revoke client_id=$clientId")
        val client = federationHttpClient()
        return try {
            val response = client.post("$nodeUrl/v1/auth/device/revoke") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(DelegationBodies.clientId(clientId))
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw NodeRefusal.fromBody(response.status.value, raw)
            }
            raw
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Refuse a pending device code — `POST {nodeUrl}/v1/auth/device/deny
     * {user_code}` (CSD-055). The owner's "no" to a code someone handed them:
     * without it the only answers were approve or let it expire. Owner-gated;
     * the node answers `{status: "denied", user_code}` and 404 for an unknown
     * code. A non-2xx throws [NodeRefusal] with the node's own sentence.
     */
    suspend fun denyDeviceCode(
        userCode: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): String {
        val method = "denyDeviceCode"
        logInfo(method, "POST $nodeUrl/v1/auth/device/deny user_code=$userCode")
        val client = federationHttpClient()
        return try {
            val response = client.post("$nodeUrl/v1/auth/device/deny") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(DelegationBodies.userCode(userCode))
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw NodeRefusal.fromBody(response.status.value, raw)
            }
            raw
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    // ─── Self-occurrence enrollment (/v1/self/occurrence*) — CIRISServer #76 ─────
    //
    // "Manage my self + log in as myself on another device" (src/auth/occurrence.rs,
    // CEG §5.6.8.8 / §11.7). A "self" is a roster of occurrence rows over ONE root
    // fed-ID; any ACTIVE occurrence stands in for the self, so a second device makes
    // the founder's identity survive the loss of the first.
    //
    //   GET  /v1/self/occurrences?identity_key_id=… → roster (PUBLIC, unauthenticated)
    //   POST /v1/self/occurrence                     → ADD a device (federation-signed)
    //   POST /v1/self/occurrence/revoke              → REVOKE a device (federation-signed)
    //
    // The ADD / REVOKE are federation-signed requests. The app holds NO keys and
    // performs NO crypto: it drives the LOCAL node with a plain owner-session POST and
    // the node signs with the user's resolved fed-ID signer — the SAME posture as the
    // consent / peering / claim-remote / delegation cards (see [createDelegation],
    // [claimRemote], [selfLogin]). There is no x-ciris signing in Kotlin.

    /**
     * The device roster — `GET {nodeUrl}/v1/self/occurrences?identity_key_id=…`.
     *
     * The roster itself is public §5.6.8.8 binding metadata (pubkeys +
     * device_class), same posture as the self-key-record, so the route answers
     * without a session. The session is SENT anyway: since 0.5.216 the owner's
     * own session also gets each device's `label`, which is not public.
     *
     * [includeRevoked] asks for the revoked devices too (each `revoked: true`,
     * after the active ones).
     *
     * Throws [NodeRefusal] on a non-2xx answer.
     */
    suspend fun getSelfOccurrences(
        identityKeyId: String,
        nodeUrl: String = LOCAL_NODE_URL,
        includeRevoked: Boolean = false,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.SelfOccurrencesResponse {
        val method = "getSelfOccurrences"
        logDebug(method, "GET $nodeUrl/v1/self/occurrences identity=${identityKeyId.take(16)}… include_revoked=$includeRevoked")
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/self/occurrences") {
                url {
                    parameters.append("identity_key_id", identityKeyId)
                    if (includeRevoked) parameters.append("include_revoked", "true")
                }
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw nodeRefusal(method, response.status, raw)
            }
            decodeFederationEnvelope(
                raw,
                ai.ciris.mobile.shared.models.federation.SelfOccurrencesResponse.serializer(),
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, identity=$identityKeyId")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Name a device — `POST {nodeUrl}/v1/self/occurrence/label` (0.5.216).
     *
     * Owner session only. The node writes an owner-signed label row attested to
     * the occurrence (the first a `scores`, each rename a `supersedes`); the
     * label is display-only. Refusals are typed: `self.label_empty` (blank or
     * over 64 characters), `self.not_your_device`, `self.owner_session_required`,
     * `self.delegate_may_not_author`, … A node older than 0.5.216 answers a bare
     * 404 (no `reason_id`): the route does not exist there.
     *
     * Throws [NodeRefusal] on a non-2xx answer.
     */
    suspend fun labelOccurrence(
        occurrenceKeyId: String,
        label: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.LabelOccurrenceResponse {
        val method = "labelOccurrence"
        logInfo(method, "POST $nodeUrl/v1/self/occurrence/label occurrence=${occurrenceKeyId.take(16)}…")
        val client = federationHttpClient()
        return try {
            val bodyText = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.federation.LabelOccurrenceRequest.serializer(),
                ai.ciris.mobile.shared.models.federation.LabelOccurrenceRequest(occurrenceKeyId, label),
            )
            val response = client.post("$nodeUrl/v1/self/occurrence/label") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw nodeRefusal(method, response.status, raw)
            }
            decodeFederationEnvelope(
                raw,
                ai.ciris.mobile.shared.models.federation.LabelOccurrenceResponse.serializer(),
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, occurrence=$occurrenceKeyId")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Announce an owned node's owner-binding at `federation` —
     * `POST {nodeUrl}/v1/self/nodes/{node_key_id}/announce` (CC 3.2), owner
     * session. Throws [NodeRefusal] on a non-2xx answer.
     */
    suspend fun announceOwnedNode(
        nodeKeyId: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ) {
        val method = "announceOwnedNode"
        val path = nodeKeyId.encodeURLPathPart()
        logInfo(method, "POST $nodeUrl/v1/self/nodes/${nodeKeyId.take(16)}…/announce")
        val client = federationHttpClient()
        try {
            val response = client.post("$nodeUrl/v1/self/nodes/$path/announce") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody("{}")
            }
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, response.bodyAsText())
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, node=$nodeKeyId")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Release a node the owner owns — `POST {nodeUrl}/v1/self/nodes/{node_key_id}/release`
     * (0.5.216).
     *
     * Owner session only. The node withdraws every live owner-binding the owner
     * holds on [nodeKeyId], signed with the owner's own pen, then re-reads
     * `nodes_owned_by` to prove it. Releasing the node that is ANSWERING needs
     * [forceSelf]; without it the node refuses `self.release_self_requires_force`
     * (409). Other refusals: `self.not_your_node` (403, also for a node it has
     * never heard of), `self.release_incomplete` (500: signed, but still listed).
     * A node older than 0.5.216 answers a bare 404.
     *
     * Throws [NodeRefusal] on a non-2xx answer.
     */
    suspend fun releaseNode(
        nodeKeyId: String,
        forceSelf: Boolean = false,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.ReleaseNodeResponse {
        val method = "releaseNode"
        logInfo(method, "POST $nodeUrl/v1/self/nodes/${nodeKeyId.take(16)}…/release force_self=$forceSelf")
        val client = federationHttpClient()
        return try {
            val bodyText = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.federation.ReleaseNodeRequest.serializer(),
                ai.ciris.mobile.shared.models.federation.ReleaseNodeRequest(forceSelf = forceSelf),
            )
            val path = nodeKeyId.encodeURLPathPart()
            val response = client.post("$nodeUrl/v1/self/nodes/$path/release") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw nodeRefusal(method, response.status, raw)
            }
            decodeFederationEnvelope(
                raw,
                ai.ciris.mobile.shared.models.federation.ReleaseNodeResponse.serializer(),
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, node=$nodeKeyId")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Add a device as an occurrence — `POST {nodeUrl}/v1/self/occurrence`.
     *
     * Federation-signed by the live primary (the user's fed-ID). The app sends a
     * plain owner-session POST to the LOCAL node; the node signs the body with the
     * resolved user signer (same as [createDelegation] / [claimRemote]). When the new
     * device's signing key is not yet in the directory, supply [request.occurrenceKeyRecord]
     * to admit it via the fail-secure proof-of-possession gate.
     */
    suspend fun addOccurrence(
        request: ai.ciris.mobile.shared.models.federation.AddOccurrenceRequest,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.AddOccurrenceResponse {
        val method = "addOccurrence"
        logInfo(
            method,
            "POST $nodeUrl/v1/self/occurrence identity=${request.identityKeyId.take(16)}… " +
                "occurrence=${request.occurrence.occurrenceKeyId.take(16)}… class=${request.occurrence.deviceClass}",
        )
        val client = federationHttpClient()
        return try {
            val bodyText = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.federation.AddOccurrenceRequest.serializer(),
                request,
            )
            val response = client.post("$nodeUrl/v1/self/occurrence") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("add occurrence failed: ${response.status}: ${raw.take(200)}")
            }
            decodeFederationEnvelope(
                raw,
                ai.ciris.mobile.shared.models.federation.AddOccurrenceResponse.serializer(),
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, identity=${request.identityKeyId}")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Revoke a (lost / stolen) device — `POST {nodeUrl}/v1/self/occurrence/revoke`.
     *
     * Federation-signed by a SURVIVING occurrence (or the root). For a STOLEN device
     * you must sign with a different surviving key — never the compromised one
     * (CEG §11.7.4). The app sends a plain owner-session POST to the LOCAL node; the
     * node signs with the resolved user signer.
     *
     * 0.5.218 (CIRISServer#700): the owner's session bearer authorises it and
     * revoke is an EVICTION — [forceSelf] is required when the device is the
     * node answering (else `self.release_self_requires_force`, 409), and a part
     * that did not finish answers 500 `self.evict_incomplete` with the part-by-part
     * report in the body. Throws [NodeRefusal] on a non-2xx answer, carrying
     * that body ([NodeRefusal.body]) so the report reaches the screen.
     */
    suspend fun revokeOccurrence(
        identityKeyId: String,
        occurrenceKeyId: String,
        reason: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
        forceSelf: Boolean = false,
    ): ai.ciris.mobile.shared.models.federation.RevokeOccurrenceResponse {
        val method = "revokeOccurrence"
        logInfo(
            method,
            "POST $nodeUrl/v1/self/occurrence/revoke identity=${identityKeyId.take(16)}… " +
                "occurrence=${occurrenceKeyId.take(16)}… force_self=$forceSelf",
        )
        val client = federationHttpClient()
        return try {
            val bodyText = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.federation.RevokeOccurrenceRequest.serializer(),
                ai.ciris.mobile.shared.models.federation.RevokeOccurrenceRequest(
                    identityKeyId = identityKeyId,
                    occurrenceKeyId = occurrenceKeyId,
                    reason = reason?.takeIf { it.isNotBlank() },
                    // Absent unless set: the body an older node reads is unchanged.
                    forceSelf = forceSelf.takeIf { it },
                ),
            )
            val response = client.post("$nodeUrl/v1/self/occurrence/revoke") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw nodeRefusal(method, response.status, raw)
            }
            decodeFederationEnvelope(
                raw,
                ai.ciris.mobile.shared.models.federation.RevokeOccurrenceResponse.serializer(),
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, identity=$identityKeyId")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Create a **portable software identity occurrence** — `POST {nodeUrl}/v1/self/
     * occurrence/portable`.
     *
     * The LOCAL node mints a fresh *software* hybrid keyset INTO [targetDir] (a USB
     * folder the user picked) and binds it as a primary-authorized occurrence of the
     * owner's self. The app passes only the PATH; the node writes the seeds + does
     * the crypto. NO private bytes are returned. Owner-session POST (Bearer [token])
     * + loopback-only.
     *
     * A software keyset is inherently insecure — the explicitly-accepted bootstrap
     * trade-off (surfaced in the UI danger sublabel + the on-disk manifest).
     *
     * Mirrors `CIRISServer/src/auth/portable_occurrence.rs`.
     */
    suspend fun createPortableOccurrence(
        targetDir: String,
        label: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.PortableOccurrenceResponse {
        val method = "createPortableOccurrence"
        logInfo(method, "POST $nodeUrl/v1/self/occurrence/portable target=$targetDir label=${label != null}")
        val client = federationHttpClient()
        return try {
            val bodyText = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.federation.PortableOccurrenceRequest.serializer(),
                ai.ciris.mobile.shared.models.federation.PortableOccurrenceRequest(
                    targetDir = targetDir,
                    label = label?.takeIf { it.isNotBlank() },
                ),
            )
            val response = client.post("$nodeUrl/v1/self/occurrence/portable") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("create portable occurrence failed: ${response.status}: ${raw.take(200)}")
            }
            decodeFederationEnvelope(
                raw,
                ai.ciris.mobile.shared.models.federation.PortableOccurrenceResponse.serializer(),
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, targetDir=$targetDir")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **Associate an existing fed-ID** as THIS device's active user identity —
     * `POST {nodeUrl}/v1/self/associate`.
     *
     * Directory path: [sourceDir] points at a folder holding a portable software
     * keyset; the node installs it as this device's user fed-ID (so this device
     * signs as that occurrence). YubiKey path ([yubikey] = true) is server-GATED in
     * this pass (returns 501 until the on-device token read is wired). Owner-session
     * POST + loopback-only.
     */
    suspend fun associateFedId(
        sourceDir: String? = null,
        yubikey: Boolean = false,
        /** `tpm` | `software` | null (the node's default). See [AssociateRequest.device]. */
        device: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.AssociateResponse {
        val method = "associateFedId"
        logInfo(method, "POST $nodeUrl/v1/self/associate source=${sourceDir ?: "(none)"} yubikey=$yubikey")
        val client = federationHttpClient()
        return try {
            val bodyText = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.federation.AssociateRequest.serializer(),
                ai.ciris.mobile.shared.models.federation.AssociateRequest(
                    sourceDir = sourceDir?.takeIf { it.isNotBlank() },
                    yubikey = yubikey,
                    device = device,
                ),
            )
            val response = client.post("$nodeUrl/v1/self/associate") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                // By id, not flattened (0.5.218: `self.associate.hardware_custody_unavailable`).
                throw NodeRefusal.fromBody(response.status.value, raw)
            }
            decodeFederationEnvelope(
                raw,
                ai.ciris.mobile.shared.models.federation.AssociateResponse.serializer(),
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, sourceDir=$sourceDir")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * NODE VENDOR DRIFT #12 (restored after the 2.9.28 re-vendor dropped it):
     * **does this folder hold a portable keyset?** (CIRISServer#404)
     *
     * Read-only: it discovers, it does not install. Ask it after a folder is
     * picked and before the operator commits, so "I have no idea if this folder
     * has the materials" stops being the state they are left in.
     *
     * A transport failure is NOT reported as "no keyset" — that would turn "we
     * could not ask" into "we asked and there is nothing there", which are
     * different facts with different remedies. It returns `null` for the first
     * and a verdict for the second, and the caller must render them differently.
     */
    suspend fun inspectKeysetFolder(
        dir: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.KeysetInspection? {
        val method = "inspectKeysetFolder"
        logInfo(method, "POST $nodeUrl/v1/self/identity/inspect dir=$dir")
        val client = federationHttpClient()
        return try {
            val bodyText = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.federation.KeysetInspectRequest.serializer(),
                ai.ciris.mobile.shared.models.federation.KeysetInspectRequest(dir = dir),
            )
            val response = client.post("$nodeUrl/v1/self/identity/inspect") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                logWarn(method, "inspect refused: ${response.status}: ${answerForLog(raw)}")
                null
            } else {
                jsonConfig.decodeFromString(
                    ai.ciris.mobile.shared.models.federation.KeysetInspection.serializer(),
                    raw,
                )
            }
        } catch (e: Exception) {
            logWarn(method, "inspect unavailable: ${e.message}")
            null
        } finally {
            client.close()
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  THE MESH-CONFIG + COMMONS SURFACES (CIRISServer #346/#365 + #367)
    //  src/mesh_config_surface.rs · src/commons_surface.rs
    //
    //  Both surfaces answer with a BODY on non-2XX statuses, and the body is
    //  the answer rather than an error page:
    //
    //    GET /v1/mesh-config      503 + {standing:"unreadable", settings:null}
    //    GET /v1/commons/standing 404 + {standing:"action_unknown", fold:null}
    //                             503 + {standing:"unreadable",    fold:null}
    //    POST (any write door)    409 + {refused:true, refusal:"<token>"}
    //
    //  So these calls decode the body FIRST and only throw when it will not
    //  parse. Treating a 404 here as a transport failure would erase the very
    //  distinction the two surfaces were built to preserve — "we could not
    //  ask" is a different fact from "nobody objected", and both are 200-shaped
    //  answers arriving on non-200 statuses.
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * Decode a surface body that may arrive on any status. Throws only when the
     * body is absent or unparseable — a refusal/absence body is a real answer.
     */
    private fun <T> decodeSurfaceBody(
        method: String,
        raw: String,
        status: HttpStatusCode,
        serializer: kotlinx.serialization.KSerializer<T>,
    ): T {
        // A server without the route answers a 404 with nothing in it, and the AI assistant's front door its own
        // {"detail":"Not Found"}. Neither is the surface speaking: its own 404 names what it could not find.
        if (status == HttpStatusCode.NotFound && (raw.isBlank() || raw.filterNot { it.isWhitespace() } == """{"detail":"NotFound"}""")) {
            throw RouteNotOnThisHost(method)
        }
        if (raw.isBlank()) {
            throw RuntimeException("$method: empty body (status=$status)")
        }
        return try {
            jsonConfig.decodeFromString(serializer, raw)
        } catch (e: Exception) {
            logException(method, e, "status=$status, answer=${answerForLog(raw)}")
            throw RuntimeException("$method failed: $status: ${raw.take(200)}")
        }
    }

    /**
     * The effective mesh-config values, their provenance, their counting-down
     * TTLs, the closed key registry and — the point of #365 — each key's
     * `consumption` label. `GET {nodeUrl}/v1/mesh-config`.
     *
     * [now] pins the instant every TTL counts down from (RFC 3339), so a replay
     * of an incident reads the same numbers twice.
     */
    suspend fun getMeshConfig(
        now: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.surfaces.MeshConfigRead {
        val method = "getMeshConfig"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/mesh-config") {
                token?.let { header("Authorization", "Bearer $it") }
                now?.let { parameter("now", it) }
            }
            decodeSurfaceBody(
                method,
                response.bodyAsText(),
                response.status,
                ai.ciris.mobile.shared.models.surfaces.MeshConfigRead.serializer(),
            ).also {
                // Neither a plane nor the surface's own no: an ended session, or an AI assistant that is stopped. It
                // reads as a plane with nothing in it, and is a read that failed (CSD-023).
                if (!response.status.isSuccess() && it.standing.isBlank() && !it.refused) {
                    throw answered(response, "API error: HTTP ${response.status.value}")
                }
            }
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /** Every mesh-config row this node holds, newest first — `GET {nodeUrl}/v1/mesh-config/history`. */
    suspend fun getMeshConfigHistory(
        limit: Int? = null,
        now: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.surfaces.MeshConfigHistory {
        val method = "getMeshConfigHistory"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/mesh-config/history") {
                token?.let { header("Authorization", "Bearer $it") }
                limit?.let { parameter("limit", it) }
                now?.let { parameter("now", it) }
            }
            decodeSurfaceBody(
                method,
                response.bodyAsText(),
                response.status,
                ai.ciris.mobile.shared.models.surfaces.MeshConfigHistory.serializer(),
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * The durable path — `POST {nodeUrl}/v1/mesh-config/durable`. Owner-gated
     * on the never-delegatable `wipe` verb.
     *
     * With `dry_run` the node signs and submits NOTHING and hands back the
     * canonical envelope + `payload_sha256` a co-signer must sign. Which acts
     * earn a durable setting is the substrate's ruling, re-read per call.
     */
    suspend fun postMeshConfigDurable(
        request: ai.ciris.mobile.shared.models.surfaces.MeshConfigDurableRequest,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.surfaces.MeshConfigWriteResult {
        val method = "postMeshConfigDurable"
        logInfo(method, "POST $nodeUrl/v1/mesh-config/durable key=${request.key} dry_run=${request.dryRun}")
        val client = federationHttpClient()
        return try {
            val body = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.surfaces.MeshConfigDurableRequest.serializer(),
                request,
            )
            val response = client.post("$nodeUrl/v1/mesh-config/durable") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            decodeSurfaceBody(
                method,
                response.bodyAsText(),
                response.status,
                ai.ciris.mobile.shared.models.surfaces.MeshConfigWriteResult.serializer(),
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, key=${request.key}")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * The emergency relief path — `POST {nodeUrl}/v1/mesh-config/relief`.
     * `ttl_hours` is mandatory: relief that does not expire is not relief. The
     * BOUND is the substrate's (`ttl_too_long`); this client never clamps.
     */
    suspend fun postMeshConfigRelief(
        request: ai.ciris.mobile.shared.models.surfaces.MeshConfigReliefRequest,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.surfaces.MeshConfigWriteResult {
        val method = "postMeshConfigRelief"
        logInfo(method, "POST $nodeUrl/v1/mesh-config/relief key=${request.key} ttl_hours=${request.ttlHours}")
        val client = federationHttpClient()
        return try {
            val body = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.surfaces.MeshConfigReliefRequest.serializer(),
                request,
            )
            val response = client.post("$nodeUrl/v1/mesh-config/relief") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            decodeSurfaceBody(
                method,
                response.bodyAsText(),
                response.status,
                ai.ciris.mobile.shared.models.surfaces.MeshConfigWriteResult.serializer(),
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, key=${request.key}")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * The commons' live answer about ONE action —
     * `GET {nodeUrl}/v1/commons/standing`.
     *
     * [cohort] is `family` | `community` | `affiliations`; `self` is refused
     * with its own token because one identity's own devices are not a commons.
     */
    suspend fun getCommonsStanding(
        cohort: String,
        cohortKeyId: String,
        actionId: String,
        now: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.surfaces.CommonsStanding {
        val method = "getCommonsStanding"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/commons/standing") {
                token?.let { header("Authorization", "Bearer $it") }
                parameter("cohort", cohort)
                parameter("cohort_key_id", cohortKeyId)
                parameter("action_id", actionId)
                now?.let { parameter("now", it) }
            }
            decodeSurfaceBody(
                method,
                response.bodyAsText(),
                response.status,
                ai.ciris.mobile.shared.models.surfaces.CommonsStanding.serializer(),
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, cohort=$cohort, action=$actionId")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **Raise the brake** — `POST {nodeUrl}/v1/commons/objections`. One member
     * is enough; there is no threshold to reach. `grounds` is mandatory and is
     * recorded, never interpreted.
     */
    suspend fun postCommonsObjection(
        request: ai.ciris.mobile.shared.models.surfaces.CommonsObjectionRequest,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.surfaces.CommonsWriteResult {
        val method = "postCommonsObjection"
        logInfo(method, "POST $nodeUrl/v1/commons/objections action=${request.actionId}")
        val client = federationHttpClient()
        return try {
            val body = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.surfaces.CommonsObjectionRequest.serializer(),
                request,
            )
            val response = client.post("$nodeUrl/v1/commons/objections") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            decodeSurfaceBody(
                method,
                response.bodyAsText(),
                response.status,
                ai.ciris.mobile.shared.models.surfaces.CommonsWriteResult.serializer(),
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, action=${request.actionId}")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Cast an upholding / overruling ballot — `POST {nodeUrl}/v1/commons/ballots`.
     *
     * A ballot has NO force on its own: its price is paid at read time against
     * a denominator that does not exist yet when it is cast. A member may change
     * their mind; the latest ballot governs.
     */
    suspend fun postCommonsBallot(
        request: ai.ciris.mobile.shared.models.surfaces.CommonsBallotRequest,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.surfaces.CommonsWriteResult {
        val method = "postCommonsBallot"
        logInfo(method, "POST $nodeUrl/v1/commons/ballots objection=${request.objectionId} upholds=${request.upholds}")
        val client = federationHttpClient()
        return try {
            val body = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.surfaces.CommonsBallotRequest.serializer(),
                request,
            )
            val response = client.post("$nodeUrl/v1/commons/ballots") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            decodeSurfaceBody(
                method,
                response.bodyAsText(),
                response.status,
                ai.ciris.mobile.shared.models.surfaces.CommonsWriteResult.serializer(),
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, objection=${request.objectionId}")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **Lift a brake** — `POST {nodeUrl}/v1/commons/dismissals`. This one costs
     * the cohort's m-of-n, and the returned `quorum` names what was counted
     * against what was required on BOTH arms.
     *
     * With `dry_run` nothing is signed or submitted: the response carries the
     * canonical envelope and the `payload_sha256` every co-signer must sign.
     * The m-of-n is unreachable without that step.
     */
    suspend fun postCommonsDismissal(
        request: ai.ciris.mobile.shared.models.surfaces.CommonsDismissalRequest,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.surfaces.CommonsWriteResult {
        val method = "postCommonsDismissal"
        logInfo(
            method,
            "POST $nodeUrl/v1/commons/dismissals objection=${request.objectionId} " +
                "dry_run=${request.dryRun} co_signers=${request.additionalScrubs.size}",
        )
        val client = federationHttpClient()
        return try {
            val body = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.surfaces.CommonsDismissalRequest.serializer(),
                request,
            )
            val response = client.post("$nodeUrl/v1/commons/dismissals") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            decodeSurfaceBody(
                method,
                response.bodyAsText(),
                response.status,
                ai.ciris.mobile.shared.models.surfaces.CommonsWriteResult.serializer(),
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, objection=${request.objectionId}")
            throw e
        } finally {
            client.close()
        }
    }

    // ─── HUMANITY_ACCORD surface (/v1/accord*) — CIRISServer #41 (src/accord.rs) ─
    //
    // The constitutional safe-mesh floor: a hardware-attested holder roster that
    // jointly holds a `quorum:2/3` kill-switch over invocations (CC 4.2.1). The app
    // drives the LOCAL node only (owner session); it holds NO keys and performs NO
    // crypto. `concur` just POSTs — the node's resolved local holder signer signs.

    /** The accord family + consensus protocol — `GET {nodeUrl}/v1/accord/family`. */
    suspend fun getAccordFamily(
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.AccordFamilyDto? {
        val method = "getAccordFamily"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/accord/family") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            // 404 / empty body = no accord family established yet.
            if (response.status == HttpStatusCode.NotFound || raw.isBlank()) {
                return null
            }
            if (!response.status.isSuccess()) {
                throw nodeRefusal(method, response.status, raw)
            }
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.AccordFamilyDto.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /** The accord holder registry — `GET {nodeUrl}/v1/accord-holders`. */
    suspend fun getAccordHolders(
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.AccordHoldersResponse? {
        val method = "getAccordHolders"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/accord-holders") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            // A bare 404 is "this node does not serve the roster" (0.6), not a failure.
            if (response.status == HttpStatusCode.NotFound && raw.isBlank()) return null
            if (!response.status.isSuccess()) {
                throw nodeRefusal(method, response.status, raw)
            }
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.AccordHoldersResponse.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /** Pending accord invocations + quorum status — `GET {nodeUrl}/v1/accord/invocations`. */
    suspend fun getAccordInvocations(
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): List<ai.ciris.mobile.shared.models.federation.AccordInvocationDto>? {
        val method = "getAccordInvocations"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/accord/invocations") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            // A bare 404 is "this node does not serve the list" (0.6), not a failure.
            if (response.status == HttpStatusCode.NotFound && raw.isBlank()) return null
            if (!response.status.isSuccess()) {
                throw nodeRefusal(method, response.status, raw)
            }
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.AccordInvocationsResponse.serializer(),
                raw,
            ).invocations
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Concur on a pending invocation as an accord holder —
     * `POST {nodeUrl}/v1/accord/invocation/concur`. Owner-session-gated. The app
     * holds NO keys: it posts the holder's fed [holderKeyId] + [mldsaUsbPath] + PIN
     * and the node RE-OPENS the holder's YubiKey + USB-wrapped ML-DSA and produces
     * the cosignature over the pending invocation's canonical bytes (mirrors
     * admit-node). Touch-gated — a touch-required slot 9c BLOCKS the call until tapped.
     */
    suspend fun concurInvocation(
        invocationKind: String,
        invocationId: String,
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String? = null,
        pivSlot: String? = null,
        modulePath: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.AccordConcurResponse {
        val method = "concurInvocation"
        logInfo(method, "POST $nodeUrl/v1/accord/invocation/concur kind=$invocationKind id=$invocationId holder=$holderKeyId usb=$mldsaUsbPath")
        // Touch-gated (slot 9c is touch-ALWAYS) — long timeout + the caller prompts.
        val client = federationHttpClient(ceremonyTimeoutMillis)
        return try {
            val pkcs11 = buildJsonObject {
                userPin?.takeIf { it.isNotBlank() }?.let { put("user_pin", JsonPrimitive(it)) }
                pivSlot?.takeIf { it.isNotBlank() }?.let { put("piv_slot", JsonPrimitive(it)) }
                modulePath?.takeIf { it.isNotBlank() }?.let { put("module_path", JsonPrimitive(it)) }
            }
            val bodyJson = buildJsonObject {
                put("invocation_kind", JsonPrimitive(invocationKind.trim()))
                put("invocation_id", JsonPrimitive(invocationId.trim()))
                put("key_id", JsonPrimitive(holderKeyId.trim()))
                put("mldsa_usb_path", JsonPrimitive(mldsaUsbPath.trim()))
                put("pkcs11", pkcs11)
            }
            val response = client.post("$nodeUrl/v1/accord/invocation/concur") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw nodeRefusal(method, response.status, raw, logBody = false)
            }
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.AccordConcurResponse.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * The accord's history — `GET {nodeUrl}/v1/accord/events`: completed drills + announcements
     * (CIRISServer#41), and since 0.7.7 every row (`accord:history`). Public read. Null when the
     * device has no such route (0.6.0 to 0.7.6: a bare 404).
     */
    suspend fun listAccordEvents(
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.AccordEventsResponse? {
        val method = "listAccordEvents"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/accord/events") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            if (response.status == HttpStatusCode.NotFound && raw.isBlank()) return null
            if (!response.status.isSuccess()) {
                throw nodeRefusal(method, response.status, raw)
            }
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.AccordEventsResponse.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * What holds the agent — `GET {agent}/v1/agent/conditions`, with the session (CSD-146 §3, row 1). Throws on a
     * refusal or no answer: a failed read draws no notice (L3), never "nothing holds".
     */
    suspend fun getAgentConditions(): ai.ciris.mobile.shared.models.AgentConditions {
        val method = "getAgentConditions"
        val client = agentHttpClient()
        return try {
            val response = client.get("$baseUrl/v1/agent/conditions") { authHeader()?.let { header("Authorization", it) } }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw answered(response, "get agent conditions failed: ${response.status}")
            jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.AgentConditions.serializer(), raw)
        } catch (e: Exception) {
            logException(method, e, "baseUrl=$baseUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * The accord's halt as the agent reports it — `accord_halt` on `GET {agent}/v1/agent/status`, with the session
     * (CSD-010 §3). Null where the agent reports none. Throws on a refusal or no answer: a halt that was not read is
     * never "no halt".
     */
    suspend fun getAccordHalt(): ai.ciris.mobile.shared.models.AccordHaltSeen? {
        val method = "getAccordHalt"
        val client = agentHttpClient()
        return try {
            val response = client.get("$baseUrl/v1/agent/status") { authHeader()?.let { header("Authorization", it) } }
            if (!response.status.isSuccess()) throw answered(response, "API error: HTTP ${response.status.value}")
            ai.ciris.mobile.shared.models.AccordHaltSeen.of(Json.parseToJsonElement(response.bodyAsText()).jsonObject)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logException(method, e, "baseUrl=$baseUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * The owner's resume, one step (CSD-146 §2.2, §3 rows 2 and 3): this device's node composes the signed RESUME for
     * [targetAgentId] — `POST {node}/v1/self/emergency-shutdown/resume/compose` — and the agent is given it unchanged,
     * `POST {agent}/v1/emergency/resume`. Throws [ai.ciris.mobile.shared.models.OwnerResumeRefused] on a refusal or no
     * answer at either step. The node writes the resume's reason; the app sends none.
     */
    suspend fun resumeOwnerStop(
        targetAgentId: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ) {
        val method = "resumeOwnerStop"
        val node = federationHttpClient()
        val composed: String = try {
            val response = node.post("$nodeUrl/v1/self/emergency-shutdown/resume/compose") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(kotlinx.serialization.json.buildJsonObject {
                    put("target_agent_id", kotlinx.serialization.json.JsonPrimitive(targetAgentId))
                }.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw ai.ciris.mobile.shared.models.OwnerResumeRefused(
                    "compose", response.status.value, raw.take(160), NodeRefusal.fromBody(response.status.value, raw).reasonId,
                )
            }
            raw
        } catch (e: ai.ciris.mobile.shared.models.OwnerResumeRefused) {
            logException(method, e, "nodeUrl=$nodeUrl"); throw e
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw ai.ciris.mobile.shared.models.OwnerResumeRefused("compose", null, e.message ?: e::class.simpleName ?: "")
        } finally {
            node.close()
        }
        val agent = agentHttpClient()
        try {
            val response = agent.post("$baseUrl/v1/emergency/resume") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(composed)
            }
            if (!response.status.isSuccess()) {
                val raw = response.bodyAsText()
                throw ai.ciris.mobile.shared.models.OwnerResumeRefused(
                    "resume", response.status.value, raw.take(160), NodeRefusal.fromBody(response.status.value, raw).reasonId,
                )
            }
            logInfo(method, "resume accepted")
        } catch (e: ai.ciris.mobile.shared.models.OwnerResumeRefused) {
            logException(method, e, "baseUrl=$baseUrl"); throw e
        } catch (e: Exception) {
            logException(method, e, "baseUrl=$baseUrl")
            throw ai.ciris.mobile.shared.models.OwnerResumeRefused("resume", null, e.message ?: e::class.simpleName ?: "")
        } finally {
            agent.close()
        }
    }

    /**
     * The read-only halt-latch state (the enforceable kill-switch) —
     * `GET {nodeUrl}/v1/accord/halt-status` (CIRISServer#41). Public read; drives
     * the unmissable ACTIVE-HALT banner. Never writes or clears the latch.
     */
    suspend fun getAccordHaltStatus(
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.AccordHaltStatusResponse {
        val method = "getAccordHaltStatus"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/accord/halt-status") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("get halt-status failed: ${response.status}: ${raw.take(160)}")
            }
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.AccordHaltStatusResponse.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **Initiate a drill** — `POST {nodeUrl}/v1/accord/drill` (owner-session-gated,
     * holder action). A drill is a NON-BINDING rehearsal of the 2-of-3 kill-switch
     * delivery path; it accumulates cosignatures toward quorum via
     * `/v1/accord/invocation/concur` and, on reaching it, is surfaced in
     * `/v1/accord/events` — it NEVER halts. Mirrors [concurInvocation]'s no-crypto
     * posture: the node builds + signs the drill invocation with its resolved local
     * holder signer; the app sends no crypto.
     */
    suspend fun initiateDrill(
        invocationId: String,
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String? = null,
        pivSlot: String? = null,
        modulePath: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.AccordConcurResponse? {
        val method = "initiateDrill"
        logInfo(method, "POST $nodeUrl/v1/accord/drill id=$invocationId holder=$holderKeyId usb=$mldsaUsbPath")
        // Touch-gated (slot 9c is touch-ALWAYS) — long timeout + the caller prompts.
        val client = federationHttpClient(ceremonyTimeoutMillis)
        return try {
            val pkcs11 = buildJsonObject {
                userPin?.takeIf { it.isNotBlank() }?.let { put("user_pin", JsonPrimitive(it)) }
                pivSlot?.takeIf { it.isNotBlank() }?.let { put("piv_slot", JsonPrimitive(it)) }
                modulePath?.takeIf { it.isNotBlank() }?.let { put("module_path", JsonPrimitive(it)) }
            }
            // The node synthesizes the (non-binding) drill invocation from the id and
            // produces the initiating cosignature from the holder's YubiKey + USB — the
            // app holds no keys and fabricates no signed envelope.
            val bodyJson = buildJsonObject {
                put("invocation_id", JsonPrimitive(invocationId.trim()))
                put("key_id", JsonPrimitive(holderKeyId.trim()))
                put("mldsa_usb_path", JsonPrimitive(mldsaUsbPath.trim()))
                put("pkcs11", pkcs11)
            }
            val response = client.post("$nodeUrl/v1/accord/drill") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw nodeRefusal(method, response.status, raw, logBody = false)
            }
            // A 200 whose body cannot be read was accepted: null, never a failure.
            runCatching {
                jsonConfig.decodeFromString(
                    ai.ciris.mobile.shared.models.federation.AccordConcurResponse.serializer(),
                    raw,
                )
            }.getOrNull()
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **Raise a halt** — `POST {nodeUrl}/v1/accord/halt` (owner-session-gated, holder
     * action). RAISES a 2-of-3 CONSTITUTIONAL kill-switch invocation: the node synthesizes
     * the constitutional invocation from [invocationId] and produces THIS holder's initiating
     * cosignature from their YubiKey + USB. That single signature is **sub-quorum** — it does
     * NOT latch anything; it gossips and the other holders cosign via
     * `/v1/accord/invocation/concur`, and the 2-of-3-completing signature is what latches the
     * halt. The binding twin of [initiateDrill]; the app holds no keys.
     */
    suspend fun initiateHalt(
        invocationId: String,
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String? = null,
        pivSlot: String? = null,
        modulePath: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.AccordConcurResponse? {
        val method = "initiateHalt"
        logInfo(method, "POST $nodeUrl/v1/accord/halt id=$invocationId holder=$holderKeyId usb=$mldsaUsbPath")
        // Touch-gated (slot 9c is touch-ALWAYS) — long timeout + the caller prompts.
        val client = federationHttpClient(ceremonyTimeoutMillis)
        return try {
            val pkcs11 = buildJsonObject {
                userPin?.takeIf { it.isNotBlank() }?.let { put("user_pin", JsonPrimitive(it)) }
                pivSlot?.takeIf { it.isNotBlank() }?.let { put("piv_slot", JsonPrimitive(it)) }
                modulePath?.takeIf { it.isNotBlank() }?.let { put("module_path", JsonPrimitive(it)) }
            }
            val bodyJson = buildJsonObject {
                put("invocation_id", JsonPrimitive(invocationId.trim()))
                put("key_id", JsonPrimitive(holderKeyId.trim()))
                put("mldsa_usb_path", JsonPrimitive(mldsaUsbPath.trim()))
                put("pkcs11", pkcs11)
            }
            val response = client.post("$nodeUrl/v1/accord/halt") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw nodeRefusal(method, response.status, raw, logBody = false)
            }
            // A 200 whose body cannot be read was accepted: null, never a failure.
            runCatching {
                jsonConfig.decodeFromString(
                    ai.ciris.mobile.shared.models.federation.AccordConcurResponse.serializer(),
                    raw,
                )
            }.getOrNull()
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * The 0.6 holder roster — `GET {nodeUrl}/v1/accord/holders` (open). Every non-2xx
     * is a [NodeRefusal]; 503 `accord.holders_not_judged` means the node could not
     * read its root lane, which is not an empty roster.
     */
    suspend fun getAccordHoldersV62(
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.AccordHoldersV62Response? {
        val method = "getAccordHoldersV62"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/accord/holders") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            // A bare 404 is "this node does not serve the roster", not a failure.
            if (response.status == HttpStatusCode.NotFound && raw.isBlank()) return null
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.AccordHoldersV62Response.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * A holder invokes from the node their hardware is on (0.6) —
     * `POST {nodeUrl}/v1/accord/halt` or `/drill` (loopback). Body
     * `{key_id, usb, identity_ref?, pkcs11?}`: [keyLabel] is the holder's label on the
     * token (`A1`), [usbPath] the USB-wrapped ML-DSA key directory, [identityRef] the
     * key the token must turn out to be. The client holds no `mldsa_seed` path, so it
     * sends `usb` only. The node mints the invocation id; none is sent. The PIN is in
     * the request body for this one call and is never logged or kept.
     *
     * A 200 is a success whatever its body: an unreadable body is an empty response,
     * never a failure. Every non-2xx is a [NodeRefusal].
     */
    suspend fun invokeAccordV62(
        kind: String,
        keyLabel: String,
        usbPath: String,
        identityRef: String? = null,
        userPin: String? = null,
        pivSlot: String? = null,
        modulePath: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.AccordInvokeV62Response {
        require(kind == "halt" || kind == "drill") { "kind" }
        val method = "invokeAccordV62"
        logInfo(method, "POST $nodeUrl/v1/accord/$kind")
        // Touch-gated: the call blocks until the holder taps.
        val client = federationHttpClient(ceremonyTimeoutMillis)
        return try {
            val pkcs11 = buildJsonObject {
                userPin?.takeIf { it.isNotBlank() }?.let { put("user_pin", JsonPrimitive(it)) }
                pivSlot?.takeIf { it.isNotBlank() }?.let { put("piv_slot", JsonPrimitive(it)) }
                modulePath?.takeIf { it.isNotBlank() }?.let { put("module_path", JsonPrimitive(it)) }
            }
            val bodyJson = buildJsonObject {
                put("key_id", JsonPrimitive(keyLabel.trim()))
                put("usb", JsonPrimitive(usbPath.trim()))
                identityRef?.takeIf { it.isNotBlank() }?.let { put("identity_ref", JsonPrimitive(it.trim())) }
                put("pkcs11", pkcs11)
            }
            val response = client.post("$nodeUrl/v1/accord/$kind") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw, logBody = false)
            runCatching {
                jsonConfig.decodeFromString(
                    ai.ciris.mobile.shared.models.federation.AccordInvokeV62Response.serializer(),
                    raw,
                )
            }.getOrDefault(ai.ciris.mobile.shared.models.federation.AccordInvokeV62Response())
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **Post an announce** — `POST {nodeUrl}/v1/accord/announce` (owner-session-gated,
     * holder action). An announce is a single-holder `notify` message (threshold 1 —
     * complete on a valid signature); it is gossiped + surfaced in `/v1/accord/events`
     * and NEVER halts. Mirrors [concurInvocation]'s no-crypto posture: the node builds
     * + signs the notify (binding the [message] to the payload hash) with its resolved
     * local holder signer; the app sends only the plaintext.
     */
    suspend fun initiateAnnounce(
        message: String,
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String? = null,
        pivSlot: String? = null,
        modulePath: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.AccordAnnounceResponse {
        val method = "initiateAnnounce"
        logInfo(method, "POST $nodeUrl/v1/accord/announce len=${message.length} holder=$holderKeyId usb=$mldsaUsbPath")
        // Touch-gated (slot 9c is touch-ALWAYS) — long timeout + the caller prompts.
        val client = federationHttpClient(ceremonyTimeoutMillis)
        return try {
            val pkcs11 = buildJsonObject {
                userPin?.takeIf { it.isNotBlank() }?.let { put("user_pin", JsonPrimitive(it)) }
                pivSlot?.takeIf { it.isNotBlank() }?.let { put("piv_slot", JsonPrimitive(it)) }
                modulePath?.takeIf { it.isNotBlank() }?.let { put("module_path", JsonPrimitive(it)) }
            }
            // The node synthesizes the `notify` invocation binding this message and
            // produces the cosignature from the holder's YubiKey + USB (app holds no keys).
            val bodyJson = buildJsonObject {
                put("message", JsonPrimitive(message))
                put("key_id", JsonPrimitive(holderKeyId.trim()))
                put("mldsa_usb_path", JsonPrimitive(mldsaUsbPath.trim()))
                put("pkcs11", pkcs11)
            }
            val response = client.post("$nodeUrl/v1/accord/announce") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw nodeRefusal(method, response.status, raw, logBody = false)
            }
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.AccordAnnounceResponse.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **Provision a portable accord holder** —
     * `POST {nodeUrl}/v1/accord/provision-holder`. The loopback-only setup route
     * behind the guided "Provision Accord Holder" flow (CIRISServer#41).
     *
     * The node opens the holder's ALREADY-FIPS-approved YubiKey (slot-9c Ed25519),
     * AEAD-wraps a fresh ML-DSA-65 seed to [mldsaUsbPath] (unwrappable only by the
     * YubiKey via touch + PIN), and mints the holder record + the portable_2fa
     * custody attestation. The app does NO crypto — it only POSTs to the loopback
     * endpoint; the substrate does everything.
     *
     * The ONE user choice is [mldsaUsbPath] (the USB directory). [userPin] is
     * optional (the token may prompt out of band); [pivSlot] defaults to `9c`.
     *
     * Touching the physical YubiKey (PIN + touch) is the real authority; a
     * touch-required token BLOCKS the call until tapped. On success the holder
     * asks the node owner to register them (`POST /v1/accord/holder`).
     */
    suspend fun provisionAccordHolder(
        keyId: String,
        mldsaUsbPath: String,
        userPin: String? = null,
        pivSlot: String? = null,
        modulePath: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.AccordProvisionResponse {
        val method = "provisionAccordHolder"
        logInfo(method, "POST $nodeUrl/v1/accord/provision-holder key_id=$keyId usb=$mldsaUsbPath")
        // Touch-gated: slot 9c (touch policy ALWAYS) needs a physical touch per
        // Ed25519 sign — provisioning does THREE (USB ML-DSA wrap-challenge, holder
        // record, custody attestation). Long timeout + the caller surfaces the
        // "touch each blink (~3×)" prompt.
        logInfo(method, "this needs ~3 YubiKey touches (slot 9c is touch-ALWAYS); waiting up to ${ceremonyTimeoutMillis / 1000}s")
        val client = federationHttpClient(ceremonyTimeoutMillis)
        return try {
            val pkcs11 = buildJsonObject {
                userPin?.takeIf { it.isNotBlank() }?.let { put("user_pin", JsonPrimitive(it)) }
                pivSlot?.takeIf { it.isNotBlank() }?.let { put("piv_slot", JsonPrimitive(it)) }
                modulePath?.takeIf { it.isNotBlank() }?.let { put("module_path", JsonPrimitive(it)) }
            }
            val bodyJson = buildJsonObject {
                put("key_id", JsonPrimitive(keyId.trim()))
                put("mldsa_usb_path", JsonPrimitive(mldsaUsbPath.trim()))
                put("pkcs11", pkcs11)
            }
            val response = client.post("$nodeUrl/v1/accord/provision-holder") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("provision holder failed: ${response.status}: ${raw.take(220)}")
            }
            val parsed = jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.AccordProvisionResponse.serializer(),
                raw,
            )
            logInfo(method, "provisioned key_id=${parsed.keyId} (custody=${parsed.custodyAttestation != null})")
            parsed
        } catch (e: Exception) {
            val hint = if (e is io.ktor.client.plugins.HttpRequestTimeoutException) {
                " — timed out waiting for YubiKey touches; touch the key EACH time it blinks (≈3×) and retry"
            } else {
                ""
            }
            logException(method, e, "nodeUrl=$nodeUrl$hint")
            throw RuntimeException("${e.message ?: "provision failed"}$hint", e)
        } finally {
            client.close()
        }
    }

    /**
     * **Admit a node to the trust root** — `POST {nodeUrl}/v1/accord/admit-node`
     * (loopback, CIRISServer#140 / CIRISVerify#162). The accord holder (A1) RE-OPENS
     * their YubiKey + USB-wrapped ML-DSA and **scrub-signs** the target node's
     * registration (+ emits their own `steward,accord_holder` anchor). The node
     * writes the resulting **admission records** to a predictable outbox path and
     * returns them — not the seed, which is the `GenesisBundle` the genesis ceremony
     * saves to `<home>/mesh-genesis.json`.
     * The app holds NO keys — the touch on the YubiKey IS consent.
     * 1-of-N bootstrap: a single holder suffices (a trust EXTENSION, not the 2/3
     * kill-switch). The target's pubkeys come from the node's self-key-record.
     */
    suspend fun admitNode(
        holderKeyId: String,
        mldsaUsbPath: String,
        targetKeyId: String,
        targetEd25519Base64: String,
        targetMlDsa65Base64: String,
        targetIdentityType: String = "node",
        userPin: String? = null,
        pivSlot: String? = null,
        modulePath: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.AdmitNodeResponse {
        val method = "admitNode"
        logInfo(method, "POST $nodeUrl/v1/accord/admit-node holder=$holderKeyId target=$targetKeyId usb=$mldsaUsbPath")
        logInfo(method, "needs a YubiKey touch (slot 9c is touch-ALWAYS) for the scrub + anchor signatures; waiting up to ${ceremonyTimeoutMillis / 1000}s")
        val client = federationHttpClient(ceremonyTimeoutMillis)
        return try {
            val pkcs11 = buildJsonObject {
                userPin?.takeIf { it.isNotBlank() }?.let { put("user_pin", JsonPrimitive(it)) }
                pivSlot?.takeIf { it.isNotBlank() }?.let { put("piv_slot", JsonPrimitive(it)) }
                modulePath?.takeIf { it.isNotBlank() }?.let { put("module_path", JsonPrimitive(it)) }
            }
            val target = buildJsonObject {
                put("key_id", JsonPrimitive(targetKeyId.trim()))
                put("pubkey_ed25519_base64", JsonPrimitive(targetEd25519Base64.trim()))
                put("pubkey_ml_dsa_65_base64", JsonPrimitive(targetMlDsa65Base64.trim()))
                put("identity_type", JsonPrimitive(targetIdentityType.trim().ifBlank { "node" }))
            }
            val bodyJson = buildJsonObject {
                put("key_id", JsonPrimitive(holderKeyId.trim()))
                put("mldsa_usb_path", JsonPrimitive(mldsaUsbPath.trim()))
                put("pkcs11", pkcs11)
                put("target", target)
            }
            val response = client.post("$nodeUrl/v1/accord/admit-node") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("admit node failed: ${response.status}: ${raw.take(220)}")
            }
            val parsed = jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.AdmitNodeResponse.serializer(),
                raw,
            )
            logInfo(method, "admitted target=$targetKeyId → saved seed to ${parsed.savedTo}")
            parsed
        } catch (e: Exception) {
            val hint = if (e is io.ktor.client.plugins.HttpRequestTimeoutException) {
                " — timed out waiting for the YubiKey touch; touch the key when it blinks and retry"
            } else {
                ""
            }
            logException(method, e, "nodeUrl=$nodeUrl$hint")
            throw RuntimeException("${e.message ?: "admit node failed"}$hint", e)
        } finally {
            client.close()
        }
    }

    /**
     * **List canonical servers** — `GET {nodeUrl}/v1/accord/canonical/servers`
     * (CIRISServer#164). The rock-solid mesh-seed anchors: nodes whose registration
     * an accord holder scrub-signed AND flagged `canonical`. Visible to everyone.
     */
    suspend fun listCanonicalServers(
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.CanonicalServersResponse {
        val method = "listCanonicalServers"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/accord/canonical/servers") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("list canonical servers failed: ${response.status}: ${raw.take(220)}")
            }
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.CanonicalServersResponse.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            ai.ciris.mobile.shared.models.federation.CanonicalServersResponse()
        } finally {
            client.close()
        }
    }

    /**
     * **Add a canonical server** — `POST {nodeUrl}/v1/accord/canonical/add`
     * (loopback, CIRISServer#164). The accord holder RE-OPENS their YubiKey +
     * USB-wrapped ML-DSA and **scrub-signs** the target node's registration, ALSO
     * flagging it `canonical` so it becomes a mesh-seed anchor. Same hardware inputs
     * as [admitNode], plus the target's pubkeys and an OPTIONAL bootstrap transport
     * ([transportKind] + [destination]) recorded as the canonical server's address.
     * 1-of-N: a single holder suffices. The app holds NO keys — the touch IS consent.
     */
    suspend fun addCanonicalServer(
        holderKeyId: String,
        mldsaUsbPath: String,
        targetKeyId: String,
        targetEd25519Base64: String,
        targetMlDsa65Base64: String,
        targetIdentityType: String = "node",
        userPin: String? = null,
        pivSlot: String? = null,
        modulePath: String? = null,
        transportKind: String? = null,
        destination: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.AddCanonicalServerResponse {
        val method = "addCanonicalServer"
        logInfo(method, "POST $nodeUrl/v1/accord/canonical/add holder=$holderKeyId target=$targetKeyId usb=$mldsaUsbPath")
        logInfo(method, "needs a YubiKey touch (slot 9c is touch-ALWAYS) for the scrub signature; waiting up to ${ceremonyTimeoutMillis / 1000}s")
        val client = federationHttpClient(ceremonyTimeoutMillis)
        return try {
            val pkcs11 = buildJsonObject {
                userPin?.takeIf { it.isNotBlank() }?.let { put("user_pin", JsonPrimitive(it)) }
                pivSlot?.takeIf { it.isNotBlank() }?.let { put("piv_slot", JsonPrimitive(it)) }
                modulePath?.takeIf { it.isNotBlank() }?.let { put("module_path", JsonPrimitive(it)) }
            }
            val target = buildJsonObject {
                put("key_id", JsonPrimitive(targetKeyId.trim()))
                put("pubkey_ed25519_base64", JsonPrimitive(targetEd25519Base64.trim()))
                put("pubkey_ml_dsa_65_base64", JsonPrimitive(targetMlDsa65Base64.trim()))
                put("identity_type", JsonPrimitive(targetIdentityType.trim().ifBlank { "node" }))
            }
            val bodyJson = buildJsonObject {
                put("key_id", JsonPrimitive(holderKeyId.trim()))
                put("mldsa_usb_path", JsonPrimitive(mldsaUsbPath.trim()))
                put("pkcs11", pkcs11)
                put("target", target)
                transportKind?.takeIf { it.isNotBlank() }?.let { put("transport_kind", JsonPrimitive(it.trim())) }
                destination?.takeIf { it.isNotBlank() }?.let { put("destination", JsonPrimitive(it.trim())) }
            }
            val response = client.post("$nodeUrl/v1/accord/canonical/add") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("add canonical server failed: ${response.status}: ${raw.take(220)}")
            }
            val parsed = jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.AddCanonicalServerResponse.serializer(),
                raw,
            )
            logInfo(
                method,
                "added canonical=${parsed.canonicalKeyId} → admission records at ${parsed.admissionRecordsPath}",
            )
            parsed
        } catch (e: Exception) {
            val hint = if (e is io.ktor.client.plugins.HttpRequestTimeoutException) {
                " — timed out waiting for the YubiKey touch; touch the key when it blinks and retry"
            } else {
                ""
            }
            logException(method, e, "nodeUrl=$nodeUrl$hint")
            throw RuntimeException("${e.message ?: "add canonical server failed"}$hint", e)
        } finally {
            client.close()
        }
    }

    /**
     * **Withdraw a canonical server** — `POST {nodeUrl}/v1/accord/canonical/withdraw`
     * (CIRISServer#164). DESTRUCTIVE: needs a 2-of-3 accord proposal (a second/third
     * holder must co-sign) — a lone holder cannot complete it. [proposalDigest] names
     * the accord proposal this withdrawal is authorized under.
     */
    suspend fun withdrawCanonical(
        keyId: String,
        proposalDigest: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.CanonicalWithdrawResponse {
        val method = "withdrawCanonical"
        logInfo(method, "POST $nodeUrl/v1/accord/canonical/withdraw key_id=$keyId")
        val client = federationHttpClient()
        return try {
            val bodyJson = buildJsonObject {
                put("key_id", JsonPrimitive(keyId.trim()))
                put("proposal_digest", JsonPrimitive(proposalDigest.trim()))
            }
            val response = client.post("$nodeUrl/v1/accord/canonical/withdraw") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("withdraw canonical failed: ${response.status}: ${raw.take(220)}")
            }
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.CanonicalWithdrawResponse.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw RuntimeException(e.message ?: "withdraw canonical failed", e)
        } finally {
            client.close()
        }
    }

    /**
     * **List withdrawn / superseded canonical servers** —
     * `GET {nodeUrl}/v1/accord/canonical/withdrawals` (CIRISServer#164). The audit
     * log of canonical records that were withdrawn or superseded. Visible to everyone.
     */
    suspend fun listCanonicalWithdrawals(
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.CanonicalWithdrawalsResponse {
        val method = "listCanonicalWithdrawals"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/accord/canonical/withdrawals") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("list canonical withdrawals failed: ${response.status}: ${raw.take(220)}")
            }
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.CanonicalWithdrawalsResponse.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            ai.ciris.mobile.shared.models.federation.CanonicalWithdrawalsResponse()
        } finally {
            client.close()
        }
    }

    /**
     * **Propose a canonical server (co-scrub scrub #1)** —
     * `POST {nodeUrl}/v1/accord/canonical/propose` (CIRISServer#174). The local accord
     * holder (A1) RE-OPENS their YubiKey + USB-wrapped ML-DSA and scrub-signs the
     * target as `canonical`, producing a 1-scrub **partial** that does NOT yet confer
     * canonical (m-of-n). The node saves + gossips it to accord peers; hand / gossip it
     * to the next holder to [cosignCanonicalServer]. Same hardware + body shape as
     * [addCanonicalServer]. The app holds NO keys — the YubiKey touch is consent.
     */
    suspend fun proposeCanonicalServer(
        holderKeyId: String,
        mldsaUsbPath: String,
        targetKeyId: String,
        targetEd25519Base64: String,
        targetMlDsa65Base64: String,
        targetIdentityType: String = "node",
        userPin: String? = null,
        pivSlot: String? = null,
        modulePath: String? = null,
        transportKind: String? = null,
        destination: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.ProposeCanonicalResponse {
        val method = "proposeCanonicalServer"
        logInfo(method, "POST $nodeUrl/v1/accord/canonical/propose holder=$holderKeyId target=$targetKeyId usb=$mldsaUsbPath")
        logInfo(method, "needs a YubiKey touch (slot 9c is touch-ALWAYS) for the scrub signature; waiting up to ${ceremonyTimeoutMillis / 1000}s")
        val client = federationHttpClient(ceremonyTimeoutMillis)
        return try {
            val pkcs11 = buildJsonObject {
                userPin?.takeIf { it.isNotBlank() }?.let { put("user_pin", JsonPrimitive(it)) }
                pivSlot?.takeIf { it.isNotBlank() }?.let { put("piv_slot", JsonPrimitive(it)) }
                modulePath?.takeIf { it.isNotBlank() }?.let { put("module_path", JsonPrimitive(it)) }
            }
            val target = buildJsonObject {
                put("key_id", JsonPrimitive(targetKeyId.trim()))
                put("pubkey_ed25519_base64", JsonPrimitive(targetEd25519Base64.trim()))
                put("pubkey_ml_dsa_65_base64", JsonPrimitive(targetMlDsa65Base64.trim()))
                put("identity_type", JsonPrimitive(targetIdentityType.trim().ifBlank { "node" }))
            }
            val bodyJson = buildJsonObject {
                put("key_id", JsonPrimitive(holderKeyId.trim()))
                put("mldsa_usb_path", JsonPrimitive(mldsaUsbPath.trim()))
                put("pkcs11", pkcs11)
                put("target", target)
                transportKind?.takeIf { it.isNotBlank() }?.let { put("transport_kind", JsonPrimitive(it.trim())) }
                destination?.takeIf { it.isNotBlank() }?.let { put("destination", JsonPrimitive(it.trim())) }
            }
            val response = client.post("$nodeUrl/v1/accord/canonical/propose") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("propose canonical failed: ${response.status}: ${raw.take(220)}")
            }
            val parsed = jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.ProposeCanonicalResponse.serializer(),
                raw,
            )
            logInfo(method, "proposed ${parsed.targetKeyId} scrubs=${parsed.distinctScrubCount} gossiped_to=${parsed.gossipedTo}")
            parsed
        } catch (e: Exception) {
            val hint = if (e is io.ktor.client.plugins.HttpRequestTimeoutException) {
                " — timed out waiting for the YubiKey touch; touch the key when it blinks and retry"
            } else {
                ""
            }
            logException(method, e, "nodeUrl=$nodeUrl$hint")
            throw RuntimeException("${e.message ?: "propose canonical failed"}$hint", e)
        } finally {
            client.close()
        }
    }

    /**
     * **Cosign a canonical co-scrub** — `POST {nodeUrl}/v1/accord/canonical/cosign`
     * (CIRISServer#174). THIS holder (e.g. B1) RE-OPENS their YubiKey + USB ML-DSA and
     * appends their scrub to the [partial] over the BYTE-IDENTICAL envelope (verify's
     * `append_scrub`). [partial] MUST be the verbatim `SignedKeyRecord` JSON from a
     * [proposeCanonicalServer] / prior cosign (a pending entry's `partial`, or a pasted
     * one) — it is submitted UNCHANGED so the canonical bytes match. At the family
     * m-of-n the record is adopted (`conferred`); else the advanced partial is returned.
     */
    suspend fun cosignCanonicalServer(
        holderKeyId: String,
        mldsaUsbPath: String,
        partial: JsonElement,
        userPin: String? = null,
        pivSlot: String? = null,
        modulePath: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.CosignCanonicalResponse {
        val method = "cosignCanonicalServer"
        logInfo(method, "POST $nodeUrl/v1/accord/canonical/cosign holder=$holderKeyId usb=$mldsaUsbPath")
        logInfo(method, "needs a YubiKey touch (slot 9c is touch-ALWAYS) for the scrub signature; waiting up to ${ceremonyTimeoutMillis / 1000}s")
        val client = federationHttpClient(ceremonyTimeoutMillis)
        return try {
            val pkcs11 = buildJsonObject {
                userPin?.takeIf { it.isNotBlank() }?.let { put("user_pin", JsonPrimitive(it)) }
                pivSlot?.takeIf { it.isNotBlank() }?.let { put("piv_slot", JsonPrimitive(it)) }
                modulePath?.takeIf { it.isNotBlank() }?.let { put("module_path", JsonPrimitive(it)) }
            }
            val bodyJson = buildJsonObject {
                put("key_id", JsonPrimitive(holderKeyId.trim()))
                put("mldsa_usb_path", JsonPrimitive(mldsaUsbPath.trim()))
                put("pkcs11", pkcs11)
                // Submit the partial VERBATIM — never re-encode the signed envelope.
                put("partial", partial)
            }
            val response = client.post("$nodeUrl/v1/accord/canonical/cosign") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("cosign canonical failed: ${response.status}: ${raw.take(220)}")
            }
            val parsed = jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.CosignCanonicalResponse.serializer(),
                raw,
            )
            logInfo(method, "cosigned ${parsed.targetKeyId} scrubs=${parsed.distinctScrubCount} conferred=${parsed.conferred} gossiped_to=${parsed.gossipedTo}")
            parsed
        } catch (e: Exception) {
            val hint = if (e is io.ktor.client.plugins.HttpRequestTimeoutException) {
                " — timed out waiting for the YubiKey touch; touch the key when it blinks and retry"
            } else {
                ""
            }
            logException(method, e, "nodeUrl=$nodeUrl$hint")
            throw RuntimeException("${e.message ?: "cosign canonical failed"}$hint", e)
        } finally {
            client.close()
        }
    }

    /**
     * **Propose a batch of CI-worker keys (co-scrub scrub #1)** —
     * `POST {nodeUrl}/v1/accord/ci-key/propose`. The BATCH twin of
     * [proposeCanonicalServer]: the local accord holder RE-OPENS their YubiKey +
     * USB-wrapped ML-DSA and scrub-signs EVERY [targets] node key in ONE ceremony
     * (roles set `infra:attest` server-side — the app sends no roles). Same hardware
     * inputs; the target list rides as a `targets` ARRAY. Each result is a single
     * co-scrub propose. The app holds NO keys — the YubiKey touch is consent.
     */
    suspend fun proposeCiKeys(
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String? = null,
        targets: List<ai.ciris.mobile.shared.models.federation.CiKeyTargetInput>,
        pivSlot: String? = null,
        modulePath: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.CiKeyProposeResponse {
        val method = "proposeCiKeys"
        logInfo(method, "POST $nodeUrl/v1/accord/ci-key/propose holder=$holderKeyId targets=${targets.size} usb=$mldsaUsbPath")
        logInfo(method, "needs a YubiKey touch (slot 9c is touch-ALWAYS) for the scrub signatures; waiting up to ${ceremonyTimeoutMillis / 1000}s")
        val client = federationHttpClient(ceremonyTimeoutMillis)
        return try {
            val pkcs11 = buildJsonObject {
                userPin?.takeIf { it.isNotBlank() }?.let { put("user_pin", JsonPrimitive(it)) }
                pivSlot?.takeIf { it.isNotBlank() }?.let { put("piv_slot", JsonPrimitive(it)) }
                modulePath?.takeIf { it.isNotBlank() }?.let { put("module_path", JsonPrimitive(it)) }
            }
            val targetsJson = JsonArray(
                targets.map { t ->
                    buildJsonObject {
                        put("key_id", JsonPrimitive(t.keyId.trim()))
                        put("pubkey_ed25519_base64", JsonPrimitive(t.pubkeyEd25519Base64.trim()))
                        put("pubkey_ml_dsa_65_base64", JsonPrimitive(t.pubkeyMlDsa65Base64.trim()))
                        put("identity_type", JsonPrimitive(t.identityType.trim().ifBlank { "node" }))
                    }
                },
            )
            val bodyJson = buildJsonObject {
                put("key_id", JsonPrimitive(holderKeyId.trim()))
                put("mldsa_usb_path", JsonPrimitive(mldsaUsbPath.trim()))
                put("pkcs11", pkcs11)
                put("targets", targetsJson)
            }
            val response = client.post("$nodeUrl/v1/accord/ci-key/propose") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("propose ci-keys failed: ${response.status}: ${raw.take(220)}")
            }
            val parsed = jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.CiKeyProposeResponse.serializer(),
                raw,
            )
            logInfo(method, "proposed ci-keys results=${parsed.results.size}")
            parsed
        } catch (e: Exception) {
            val hint = if (e is io.ktor.client.plugins.HttpRequestTimeoutException) {
                " — timed out waiting for the YubiKey touch; touch the key when it blinks and retry"
            } else {
                ""
            }
            logException(method, e, "nodeUrl=$nodeUrl$hint")
            throw RuntimeException("${e.message ?: "propose ci-keys failed"}$hint", e)
        } finally {
            client.close()
        }
    }

    /**
     * **Cosign a batch of CI-worker co-scrubs** —
     * `POST {nodeUrl}/v1/accord/ci-key/cosign`. The BATCH twin of
     * [cosignCanonicalServer]: THIS holder RE-OPENS their YubiKey + USB ML-DSA and
     * appends their scrub to EVERY [partials] `SignedKeyRecord` over the BYTE-IDENTICAL
     * envelope. Each partial rides as a raw [JsonElement] and is submitted UNCHANGED so
     * the canonical bytes match. Each result is a single co-scrub cosign.
     */
    suspend fun cosignCiKeys(
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String? = null,
        partials: List<JsonElement>,
        pivSlot: String? = null,
        modulePath: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.CiKeyCosignResponse {
        val method = "cosignCiKeys"
        logInfo(method, "POST $nodeUrl/v1/accord/ci-key/cosign holder=$holderKeyId partials=${partials.size} usb=$mldsaUsbPath")
        logInfo(method, "needs a YubiKey touch (slot 9c is touch-ALWAYS) for the scrub signatures; waiting up to ${ceremonyTimeoutMillis / 1000}s")
        val client = federationHttpClient(ceremonyTimeoutMillis)
        return try {
            val pkcs11 = buildJsonObject {
                userPin?.takeIf { it.isNotBlank() }?.let { put("user_pin", JsonPrimitive(it)) }
                pivSlot?.takeIf { it.isNotBlank() }?.let { put("piv_slot", JsonPrimitive(it)) }
                modulePath?.takeIf { it.isNotBlank() }?.let { put("module_path", JsonPrimitive(it)) }
            }
            val bodyJson = buildJsonObject {
                put("key_id", JsonPrimitive(holderKeyId.trim()))
                put("mldsa_usb_path", JsonPrimitive(mldsaUsbPath.trim()))
                put("pkcs11", pkcs11)
                // Submit the partials VERBATIM — never re-encode the signed envelopes.
                put("partials", JsonArray(partials))
            }
            val response = client.post("$nodeUrl/v1/accord/ci-key/cosign") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("cosign ci-keys failed: ${response.status}: ${raw.take(220)}")
            }
            val parsed = jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.CiKeyCosignResponse.serializer(),
                raw,
            )
            logInfo(method, "cosigned ci-keys results=${parsed.results.size} conferred=${parsed.results.count { it.conferred }}")
            parsed
        } catch (e: Exception) {
            val hint = if (e is io.ktor.client.plugins.HttpRequestTimeoutException) {
                " — timed out waiting for the YubiKey touch; touch the key when it blinks and retry"
            } else {
                ""
            }
            logException(method, e, "nodeUrl=$nodeUrl$hint")
            throw RuntimeException("${e.message ?: "cosign ci-keys failed"}$hint", e)
        } finally {
            client.close()
        }
    }

    /**
     * **List pending canonical co-scrubs** —
     * `GET {nodeUrl}/v1/accord/canonical/pending` (CIRISServer#174). The co-scrub
     * partials this node holds that are still short of the family m-of-n (arrived via
     * accord gossip or a local propose). Backs the Trust Root's "Pending co-signs"
     * section. Read-only; never throws (returns empty on any error).
     */
    suspend fun listPendingCoscrubs(
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): List<ai.ciris.mobile.shared.models.federation.PendingCoscrubDto> {
        val method = "listPendingCoscrubs"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/accord/canonical/pending") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("list pending co-scrubs failed: ${response.status}: ${raw.take(220)}")
            }
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.PendingCoscrubsResponse.serializer(),
                raw,
            ).pending
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            emptyList()
        } finally {
            client.close()
        }
    }

    /**
     * **Supersede a canonical server** — `POST {nodeUrl}/v1/accord/canonical/supersede`
     * (CIRISServer#174). DESTRUCTIVE / 2-of-3: admits the successor [newRecord] (a full
     * A1-scrubbed `SignedKeyRecord`, assembled by the add-canonical / co-scrub ceremony)
     * BEFORE tombstoning [oldKeyId] with `superseded_by`, so the canonical set is never
     * momentarily empty. [proposalDigest] names the authorizing accord proposal; persist
     * re-tallies it. [newRecord] rides verbatim (never re-encoded). Mirrors
     * [withdrawCanonical].
     */
    suspend fun supersedeCanonical(
        oldKeyId: String,
        newRecord: JsonElement,
        proposalDigest: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.CanonicalSupersedeResponse {
        val method = "supersedeCanonical"
        logInfo(method, "POST $nodeUrl/v1/accord/canonical/supersede old_key_id=$oldKeyId")
        val client = federationHttpClient()
        return try {
            val bodyJson = buildJsonObject {
                put("old_key_id", JsonPrimitive(oldKeyId.trim()))
                // The successor record VERBATIM — never re-encode the signed envelope.
                put("new_record", newRecord)
                put("proposal_digest", JsonPrimitive(proposalDigest.trim()))
            }
            val response = client.post("$nodeUrl/v1/accord/canonical/supersede") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("supersede canonical failed: ${response.status}: ${raw.take(220)}")
            }
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.CanonicalSupersedeResponse.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw RuntimeException(e.message ?: "supersede canonical failed", e)
        } finally {
            client.close()
        }
    }

    /**
     * **Re-mint source** — `GET {nodeUrl}/v1/accord/genesis/remint-source`
     * (FSD/MESH_GENESIS.md). Everything needed to PRE-FILL a "re-mint existing trust
     * root" ceremony: the full accord holder roster (A1/B1/C1) + the existing
     * canonical server(s) with their pubkeys, transport hints, and whether each
     * record already confers `infra:serve`. C1 need not be present — the family is
     * quorum:2/3, so its record rides here and the roster stays complete. Throws on
     * failure (an empty roster would be misleading, unlike the fail-soft lists).
     */
    suspend fun getGenesisRemintSource(
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.RemintSourceDto {
        val method = "getGenesisRemintSource"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/accord/genesis/remint-source") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            // A refusal keeps its id, so the final-genesis sheet can say which.
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            val parsed = jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.RemintSourceDto.serializer(),
                raw,
            )
            logInfo(method, "remint source holders=${parsed.holders.size} canonicals=${parsed.canonicals.size} quorum=${parsed.quorum}")
            parsed
        } catch (e: NodeRefusal) {
            throw e
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw RuntimeException(e.message ?: "remint source failed", e)
        } finally {
            client.close()
        }
    }

    /**
     * The seed ceremony's refusal text — a non-200 body is `{"error": …}`. Falls back
     * to the raw prefix when the body isn't that shape, so nothing is swallowed.
     */
    private fun genesisSeedError(raw: String): String =
        runCatching {
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.GenesisSeedErrorDto.serializer(),
                raw,
            ).error
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: raw.take(220)

    /**
     * **Propose the portable mesh-genesis seed (authorization #1)** —
     * `POST {nodeUrl}/v1/accord/genesis/propose`. The FIRST accord holder RE-OPENS
     * their YubiKey + USB-wrapped ML-DSA and signs the seed's charter + grant over
     * the existing roster and the [serveKeyId] canonical node. Same hardware inputs
     * as [proposeCanonicalServer] / [proposeCiKeys]; [ip] optionally overrides the
     * serve node's address hint.
     *
     * Returns the (still-partial) bundle VERBATIM plus the running authorization
     * tally — hold the bundle unchanged and hand it to [cosignGenesis]. The app
     * holds NO keys; the YubiKey touch is the human consent.
     */
    suspend fun proposeGenesis(
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String? = null,
        serveKeyId: String,
        ip: String? = null,
        pivSlot: String? = null,
        modulePath: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.GenesisSeedResponse {
        val method = "proposeGenesis"
        logInfo(method, "POST $nodeUrl/v1/accord/genesis/propose holder=$holderKeyId serve=$serveKeyId usb=$mldsaUsbPath")
        logInfo(method, "needs a YubiKey touch (slot 9c is touch-ALWAYS) for the seed signature; waiting up to ${ceremonyTimeoutMillis / 1000}s")
        val client = federationHttpClient(ceremonyTimeoutMillis)
        return try {
            val pkcs11 = buildJsonObject {
                userPin?.takeIf { it.isNotBlank() }?.let { put("user_pin", JsonPrimitive(it)) }
                pivSlot?.takeIf { it.isNotBlank() }?.let { put("piv_slot", JsonPrimitive(it)) }
                modulePath?.takeIf { it.isNotBlank() }?.let { put("module_path", JsonPrimitive(it)) }
            }
            val bodyJson = buildJsonObject {
                put("holder_key_id", JsonPrimitive(holderKeyId.trim()))
                put("mldsa_usb_path", JsonPrimitive(mldsaUsbPath.trim()))
                put("pkcs11", pkcs11)
                put("serve_key_id", JsonPrimitive(serveKeyId.trim()))
                ip?.takeIf { it.isNotBlank() }?.let { put("ip", JsonPrimitive(it.trim())) }
            }
            val response = client.post("$nodeUrl/v1/accord/genesis/propose") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("propose genesis seed failed: ${response.status}: ${genesisSeedError(raw)}")
            }
            val parsed = jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.GenesisSeedResponse.serializer(),
                raw,
            )
            logInfo(method, "proposed seed authorizations=${parsed.authorizationsHave}/${parsed.authorizationsNeeded} complete=${parsed.complete}")
            parsed
        } catch (e: Exception) {
            val hint = if (e is io.ktor.client.plugins.HttpRequestTimeoutException) {
                " — timed out waiting for the YubiKey touch; touch the key when it blinks and retry"
            } else {
                ""
            }
            logException(method, e, "nodeUrl=$nodeUrl$hint")
            throw RuntimeException("${e.message ?: "propose genesis seed failed"}$hint", e)
        } finally {
            client.close()
        }
    }

    /**
     * **Cosign the portable mesh-genesis seed (authorization #2…)** —
     * `POST {nodeUrl}/v1/accord/genesis/cosign`. The SECOND accord holder authorizes
     * the SAME [bundle] on their own YubiKey. [bundle] rides VERBATIM (the raw
     * [JsonElement] returned by [proposeGenesis] / a prior cosign) — never re-encoded
     * through a typed model, so the authorized bytes match and no server field is
     * dropped. `complete` flips true once the tally meets what the server needs; the
     * node REJECTS a holder who has already authorized this bundle.
     */
    suspend fun cosignGenesis(
        holderKeyId: String,
        mldsaUsbPath: String,
        userPin: String? = null,
        bundle: JsonElement,
        pivSlot: String? = null,
        modulePath: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.GenesisSeedResponse {
        val method = "cosignGenesis"
        logInfo(method, "POST $nodeUrl/v1/accord/genesis/cosign holder=$holderKeyId usb=$mldsaUsbPath")
        logInfo(method, "needs a YubiKey touch (slot 9c is touch-ALWAYS) for the seed signature; waiting up to ${ceremonyTimeoutMillis / 1000}s")
        val client = federationHttpClient(ceremonyTimeoutMillis)
        return try {
            val pkcs11 = buildJsonObject {
                userPin?.takeIf { it.isNotBlank() }?.let { put("user_pin", JsonPrimitive(it)) }
                pivSlot?.takeIf { it.isNotBlank() }?.let { put("piv_slot", JsonPrimitive(it)) }
                modulePath?.takeIf { it.isNotBlank() }?.let { put("module_path", JsonPrimitive(it)) }
            }
            val bodyJson = buildJsonObject {
                put("holder_key_id", JsonPrimitive(holderKeyId.trim()))
                put("mldsa_usb_path", JsonPrimitive(mldsaUsbPath.trim()))
                put("pkcs11", pkcs11)
                // The bundle VERBATIM — never re-encode the authorized envelope.
                put("bundle", bundle)
            }
            val response = client.post("$nodeUrl/v1/accord/genesis/cosign") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("cosign genesis seed failed: ${response.status}: ${genesisSeedError(raw)}")
            }
            val parsed = jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.GenesisSeedResponse.serializer(),
                raw,
            )
            logInfo(method, "cosigned seed authorizations=${parsed.authorizationsHave}/${parsed.authorizationsNeeded} complete=${parsed.complete}")
            parsed
        } catch (e: Exception) {
            val hint = if (e is io.ktor.client.plugins.HttpRequestTimeoutException) {
                " — timed out waiting for the YubiKey touch; touch the key when it blinks and retry"
            } else {
                ""
            }
            logException(method, e, "nodeUrl=$nodeUrl$hint")
            throw RuntimeException("${e.message ?: "cosign genesis seed failed"}$hint", e)
        } finally {
            client.close()
        }
    }

    // ── The final genesis (CIRISServer 0.5.220, FSD/FINAL_GENESIS.md) ─────────
    //
    // One ceremony, all three holders, loopback-only. Every refusal is a
    // [NodeRefusal] whose `reason_id` the sheet localizes by id. The PIN rides
    // the body to the node's own loopback and is never logged: [familyCall]
    // logs the verb and path, and a refusal logs the node's answer, which never
    // echoes the request.

    /** The `pkcs11` object every holder-token route reads (`ProvisionPkcs11`, all fields optional). */
    private fun finalGenesisPkcs11(userPin: String?, modulePath: String?, pivSlot: String? = null): JsonObject = buildJsonObject {
        userPin?.takeIf { it.isNotBlank() }?.let { put("user_pin", JsonPrimitive(it)) }
        pivSlot?.takeIf { it.isNotBlank() }?.let { put("piv_slot", JsonPrimitive(it.trim())) }
        modulePath?.takeIf { it.isNotBlank() }?.let { put("module_path", JsonPrimitive(it.trim())) }
    }

    /**
     * `GET /v1/accord/final-genesis` — what is owed, by whom, and what can be
     * signed now. Unplanned → 404 `final_genesis.not_planned`; a node without
     * the route (≤0.5.219) → a bare 404 with no id. Both throw [NodeRefusal].
     */
    suspend fun getFinalGenesisStatus(
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.FinalGenesisStatusDto {
        val raw = familyCall("getFinalGenesisStatus", HttpMethod.Get, nodeUrl, "/v1/accord/final-genesis")
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.FinalGenesisStatusDto.serializer(), raw)
    }

    /**
     * `GET /v1/accord/final-genesis/recovery-keys` — each holder's recovery key
     * as the node will commit to it (id, commitment, `record` | `hardware`),
     * readable before a plan. A 0.5.220 node from before this route answers a
     * bare 404 ([NodeRefusal] with no id).
     */
    suspend fun getFinalGenesisRecoveryKeys(
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.RecoveryKeysDto {
        val raw = familyCall("getFinalGenesisRecoveryKeys", HttpMethod.Get, nodeUrl, "/v1/accord/final-genesis/recovery-keys")
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.RecoveryKeysDto.serializer(), raw)
    }

    /**
     * `POST /v1/accord/final-genesis/recovery-key` — OPTIONAL: read a holder's
     * spare off its token and check it is the key the accord ceremony recorded
     * (`final_genesis.recovery_key_mismatch` when not). Signs nothing.
     */
    suspend fun verifyFinalGenesisRecoveryKey(
        holderKeyId: String,
        recoveryKeyId: String,
        mldsaUsbPath: String,
        userPin: String? = null,
        modulePath: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        pivSlot: String? = null,
    ): ai.ciris.mobile.shared.models.federation.RecoveryKeyResponseDto {
        val body = buildJsonObject {
            put("holder_key_id", JsonPrimitive(holderKeyId.trim()))
            put("recovery_key_id", JsonPrimitive(recoveryKeyId.trim()))
            put("mldsa_usb_path", JsonPrimitive(mldsaUsbPath.trim()))
            put("pkcs11", finalGenesisPkcs11(userPin, modulePath, pivSlot))
        }
        val raw = familyCall(
            "verifyFinalGenesisRecoveryKey", HttpMethod.Post, nodeUrl,
            "/v1/accord/final-genesis/recovery-key", body, requestTimeoutMillis = ceremonyTimeoutMillis,
        )
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.RecoveryKeyResponseDto.serializer(), raw)
    }

    /**
     * `POST /v1/accord/final-genesis/plan` — stamp the ceremony ONCE on the node.
     * [serveNodes] are key ids the node already holds records for, each with the
     * `host:port` peers dial it at. Successor and
     * recovery keys are omitted on purpose: the node defaults both to the spares
     * on record. [clockChecked] only after the operator confirmed NTP;
     * [replace] only after the operator confirmed discarding a planned ceremony.
     */
    suspend fun planFinalGenesis(
        serveNodes: List<ai.ciris.mobile.shared.models.federation.PlanServeNode>,
        clockChecked: Boolean,
        replace: Boolean,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.FinalGenesisStatusDto {
        val body = buildJsonObject {
            // Each with the address peers dial it at (CIRISServer e4cbedeb
            // `ServeNodeSpec::WithHints`): a bare id is serve_node_no_dial_hint.
            put("serve_nodes", kotlinx.serialization.json.JsonArray(serveNodes.map { n ->
                buildJsonObject {
                    put("key_id", JsonPrimitive(n.keyId.trim()))
                    put("transport_hints", kotlinx.serialization.json.JsonArray(listOf(buildJsonObject {
                        put("kind", JsonPrimitive("ip"))
                        put("destination", JsonPrimitive(n.destination.trim()))
                    })))
                }
            }))
            put("clock_checked", JsonPrimitive(clockChecked))
            if (replace) put("replace", JsonPrimitive(true))
        }
        val raw = familyCall("planFinalGenesis", HttpMethod.Post, nodeUrl, "/v1/accord/final-genesis/plan", body)
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.FinalGenesisStatusDto.serializer(), raw)
    }

    /**
     * `POST /v1/accord/final-genesis/sign` — ONE YubiKey + USB session signs
     * everything [keyId] owes now (round one: three rows and one record and one
     * grant per serve node; round two: three). Each item is a touch, so the wait
     * is long. 409 `final_genesis.nothing_to_sign` when that holder owes nothing
     * signable yet.
     */
    suspend fun signFinalGenesis(
        keyId: String,
        mldsaUsbPath: String,
        userPin: String? = null,
        modulePath: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        pivSlot: String? = null,
    ): ai.ciris.mobile.shared.models.federation.FinalGenesisSignResponseDto {
        val body = buildJsonObject {
            put("key_id", JsonPrimitive(keyId.trim()))
            put("mldsa_usb_path", JsonPrimitive(mldsaUsbPath.trim()))
            put("pkcs11", finalGenesisPkcs11(userPin, modulePath, pivSlot))
        }
        val raw = familyCall(
            "signFinalGenesis", HttpMethod.Post, nodeUrl, "/v1/accord/final-genesis/sign", body,
            requestTimeoutMillis = finalGenesisSignTimeoutMillis,
        )
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.FinalGenesisSignResponseDto.serializer(), raw)
    }

    /**
     * `POST /v1/accord/final-genesis/finish` — assemble, verify (the doors a
     * booting node runs) and write the bundle. 409 `ceremony_incomplete` names
     * what is still owed.
     */
    suspend fun finishFinalGenesis(
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.FinalGenesisFinishDto {
        val raw = familyCall(
            "finishFinalGenesis", HttpMethod.Post, nodeUrl, "/v1/accord/final-genesis/finish",
            buildJsonObject { }, requestTimeoutMillis = ceremonyTimeoutMillis,
        )
        // `bundle` is taken from the body as sent, never through the decoder.
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.FinalGenesisFinishDto.serializer(), raw)
            .copy(bundleText = ai.ciris.mobile.shared.models.federation.finalGenesisBundleText(raw))
    }

    // ─── The 2-of-3 trust-root AMEND ("re-scrub", CC 5.3.4; CIRISServer#798) ───
    // Loopback-only, beside final-genesis. The pinned bundle is carried byte for
    // byte; only each seated canonical's signed transit row is added; any
    // holders up to the charter's quorum authorize the new digest.

    /**
     * `GET /v1/accord/final-genesis/amend` — the amend's status. Nothing planned
     * → 409 `final_genesis.amend_not_planned`; a node older than the routes → a
     * bare 404. Both throw [NodeRefusal].
     */
    suspend fun getFinalGenesisAmendStatus(
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.FinalGenesisAmendStatusDto {
        val raw = familyCall("getFinalGenesisAmendStatus", HttpMethod.Get, nodeUrl, "/v1/accord/final-genesis/amend")
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.FinalGenesisAmendStatusDto.serializer(), raw)
    }

    /**
     * `POST /v1/accord/final-genesis/amend/plan {pinned_bundle?, serve_transport_destinations?, replace?}`.
     * [pinnedBundle] null = the bundle this node runs on; [rows] empty = the
     * node reads each canonical's row from its own directory. Each row is a
     * signed transport_destination object, sent as given. [replace] only after
     * the operator confirmed discarding a planned amend.
     */
    suspend fun planFinalGenesisAmend(
        rows: List<JsonObject>,
        replace: Boolean,
        pinnedBundle: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.FinalGenesisAmendStatusDto {
        val body = buildJsonObject {
            pinnedBundle?.let { put("pinned_bundle", JsonPrimitive(it)) }
            if (rows.isNotEmpty()) put("serve_transport_destinations", kotlinx.serialization.json.JsonArray(rows))
            if (replace) put("replace", JsonPrimitive(true))
        }
        val raw = familyCall("planFinalGenesisAmend", HttpMethod.Post, nodeUrl, "/v1/accord/final-genesis/amend/plan", body)
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.FinalGenesisAmendStatusDto.serializer(), raw)
    }

    /**
     * `POST /v1/accord/final-genesis/amend/sign` — the final-genesis sign body
     * (`SignRequest`): ONE YubiKey + USB authorization by [keyId] over the
     * amended digest. Answers the status body.
     */
    suspend fun signFinalGenesisAmend(
        keyId: String,
        mldsaUsbPath: String,
        userPin: String? = null,
        modulePath: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        pivSlot: String? = null,
    ): ai.ciris.mobile.shared.models.federation.FinalGenesisAmendStatusDto {
        val body = buildJsonObject {
            put("key_id", JsonPrimitive(keyId.trim()))
            put("mldsa_usb_path", JsonPrimitive(mldsaUsbPath.trim()))
            put("pkcs11", finalGenesisPkcs11(userPin, modulePath, pivSlot))
        }
        val raw = familyCall(
            "signFinalGenesisAmend", HttpMethod.Post, nodeUrl, "/v1/accord/final-genesis/amend/sign", body,
            requestTimeoutMillis = ceremonyTimeoutMillis,
        )
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.FinalGenesisAmendStatusDto.serializer(), raw)
    }

    /**
     * `POST /v1/accord/final-genesis/amend/finish` — assemble at the quorum,
     * verify, write the v4 bundle. 409 `final_genesis.amend_quorum_not_met`
     * below quorum. `bundle_json` is taken from the body as sent.
     */
    suspend fun finishFinalGenesisAmend(
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.FinalGenesisFinishDto {
        val raw = familyCall(
            "finishFinalGenesisAmend", HttpMethod.Post, nodeUrl, "/v1/accord/final-genesis/amend/finish",
            buildJsonObject { }, requestTimeoutMillis = ceremonyTimeoutMillis,
        )
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.FinalGenesisFinishDto.serializer(), raw)
            .copy(bundleText = ai.ciris.mobile.shared.models.federation.finalGenesisBundleText(raw))
    }

    /**
     * `GET <canonicalBaseUrl>/v1/trust-root/transit-row` — the CANONICAL's
     * signed transport_destination row with its transit pair (CIRISServer#798
     * @ 76e16ccf, `src/trust_root_api.rs:615`, PUBLIC). A different host from
     * the local node: no bearer is sent. Refusals by id: 404
     * `trust_root.not_a_serve_node`, 404 `trust_root.no_transit_row`, 500
     * `trust_root.store_unavailable`; a bare 404 is a node older than the route.
     */
    suspend fun fetchCanonicalTransitRow(
        canonicalBaseUrl: String,
    ): ai.ciris.mobile.shared.models.federation.CanonicalTransitRow {
        val method = "fetchCanonicalTransitRow"
        val base = canonicalBaseUrl.trim().trimEnd('/')
        logInfo(method, "GET $base/v1/trust-root/transit-row")
        val client = federationHttpClient()
        return try {
            val response = client.get("$base/v1/trust-root/transit-row")
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            val row = kotlinx.serialization.json.Json.parseToJsonElement(raw) as? JsonObject
                ?: throw NodeRefusal(null, "the transit row is not a JSON object", response.status.value, raw)
            ai.ciris.mobile.shared.models.federation.canonicalTransitRow(row)
        } catch (e: Exception) {
            logException(method, e, "canonical=$base")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **YubiKey readiness** — `GET {nodeUrl}/v1/accord/yubikey-status` (loopback).
     * Reports whether an inserted YubiKey is ready for accord provisioning (detected,
     * FIPS-approved, slot 9C key + certificate) + the PIN/PUK tries remaining, so the
     * ceremony UI can say whether one can be used here and what it lacks.
     * Never throws on a missing token — returns `detected=false` with a hint.
     */

    /**
     * **Propose a moderation-duty conferral (scrub #1)** —
     * `POST {nodeUrl}/v1/accord/duty/propose`. The local accord holder confers
     * [duty] (`slash` | `moderate` | `review`) on [subjectKeyId], stating whether the
     * subject may pass the duty on ([subDelegation]) and how far
     * ([subDelegationDepth]; null = bounded only by the global rail of 5).
     *
     * The returned `partial` does NOT yet confer the duty — hand it to the next
     * holder's [cosignDutyConferral] unchanged. The app holds NO keys: the node
     * opens the holder's YubiKey + USB ML-DSA and signs (a touch is the consent).
     */
    suspend fun proposeDutyConferral(
        holderKeyId: String,
        mldsaUsbPath: String,
        subjectKeyId: String,
        /** The duties to confer — a SET; the wire field is `duties`. */
        duties: List<String>,
        subDelegation: Boolean,
        subDelegationDepth: Int? = null,
        /** PIV user PIN — the holder's YubiKey cannot be opened without it. */
        userPin: String? = null,
        pivSlot: String? = null,
        modulePath: String? = null,
        pkcs11: JsonElement? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.DutyConferralResponse {
        val method = "proposeDutyConferral"
        logInfo(
            method,
            "POST $nodeUrl/v1/accord/duty/propose holder=$holderKeyId subject=$subjectKeyId " +
                "duties=${duties.joinToString("+")} sub_delegation=$subDelegation " +
                    "depth=${subDelegationDepth ?: "(rail)"}",
        )
        logInfo(method, "needs a YubiKey touch for the scrub signature; waiting up to ${ceremonyTimeoutMillis / 1000}s")
        val client = federationHttpClient(ceremonyTimeoutMillis)
        return try {
            val bodyText = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.federation.DutyProposeRequest.serializer(),
                ai.ciris.mobile.shared.models.federation.DutyProposeRequest(
                    holder = ai.ciris.mobile.shared.models.federation.DutyHolder(
                        keyId = holderKeyId.trim(),
                        mldsaUsbPath = mldsaUsbPath.trim(),
                        pkcs11 = pkcs11 ?: buildJsonObject {
                            userPin?.takeIf { it.isNotBlank() }
                                ?.let { put("user_pin", JsonPrimitive(it)) }
                            pivSlot?.takeIf { it.isNotBlank() }
                                ?.let { put("piv_slot", JsonPrimitive(it)) }
                            modulePath?.takeIf { it.isNotBlank() }
                                ?.let { put("module_path", JsonPrimitive(it)) }
                        },
                    ),
                    subjectKeyId = subjectKeyId.trim(),
                    duties = duties.map { it.trim() }.filter { it.isNotEmpty() }.sorted(),
                    subDelegation = subDelegation,
                    subDelegationDepth = subDelegationDepth,
                ),
            )
            val response = client.post("$nodeUrl/v1/accord/duty/propose") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("propose duty conferral failed: ${response.status}: ${raw.take(200)}")
            }
            decodeFederationEnvelope(
                raw,
                ai.ciris.mobile.shared.models.federation.DutyConferralResponse.serializer(),
            )
        } catch (e: Exception) {
            logException(
                method,
                e,
                "nodeUrl=$nodeUrl, subject=$subjectKeyId, duties=${duties.joinToString("+")}",
            )
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **Cosign a moderation-duty conferral** —
     * `POST {nodeUrl}/v1/accord/duty/cosign`. THIS holder appends their scrub to
     * [partial] over the BYTE-IDENTICAL envelope. [partial] MUST be the verbatim
     * blob a prior propose / cosign returned — it is submitted UNCHANGED. At the
     * family m-of-n the conferral is adopted; otherwise the advanced partial comes
     * back for the next holder.
     */
    suspend fun cosignDutyConferral(
        holderKeyId: String,
        mldsaUsbPath: String,
        partial: JsonElement,
        userPin: String? = null,
        pivSlot: String? = null,
        modulePath: String? = null,
        pkcs11: JsonElement? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.DutyConferralResponse {
        val method = "cosignDutyConferral"
        logInfo(method, "POST $nodeUrl/v1/accord/duty/cosign holder=$holderKeyId usb=$mldsaUsbPath")
        logInfo(method, "needs a YubiKey touch for the scrub signature; waiting up to ${ceremonyTimeoutMillis / 1000}s")
        val client = federationHttpClient(ceremonyTimeoutMillis)
        return try {
            val bodyText = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.federation.DutyCosignRequest.serializer(),
                ai.ciris.mobile.shared.models.federation.DutyCosignRequest(
                    holder = ai.ciris.mobile.shared.models.federation.DutyHolder(
                        keyId = holderKeyId.trim(),
                        mldsaUsbPath = mldsaUsbPath.trim(),
                        pkcs11 = pkcs11 ?: buildJsonObject {
                            userPin?.takeIf { it.isNotBlank() }
                                ?.let { put("user_pin", JsonPrimitive(it)) }
                            pivSlot?.takeIf { it.isNotBlank() }
                                ?.let { put("piv_slot", JsonPrimitive(it)) }
                            modulePath?.takeIf { it.isNotBlank() }
                                ?.let { put("module_path", JsonPrimitive(it)) }
                        },
                    ),
                    // Submit the partial VERBATIM — never re-encode the signed envelope.
                    partial = partial,
                ),
            )
            val response = client.post("$nodeUrl/v1/accord/duty/cosign") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("cosign duty conferral failed: ${response.status}: ${raw.take(200)}")
            }
            decodeFederationEnvelope(
                raw,
                ai.ciris.mobile.shared.models.federation.DutyConferralResponse.serializer(),
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, holder=$holderKeyId")
            throw e
        } finally {
            client.close()
        }
    }

    suspend fun getYubiKeyStatus(
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.YubiKeyStatus {
        val method = "getYubiKeyStatus"
        val client = federationHttpClient()
        // A probe that did not answer THROWS: it is not "no token detected".
        // A 404 is a node without the probe route (RouteNotOnThisHost); every
        // other failure is a failed read the banner says with its reason.
        return try {
            val response = client.get("$nodeUrl/v1/accord/yubikey-status")
            if (response.status == HttpStatusCode.NotFound) throw RouteNotOnThisHost("/v1/accord/yubikey-status")
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("HTTP ${response.status.value}: ${raw.take(200)}")
            }
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.YubiKeyStatus.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Who the current session is on [nodeUrl]: `GET /v1/auth/me`, the `wa_id` (else `user_id`) of
     * the answer, with or without a `data` wrapper. Null when it cannot be read.
     */
    suspend fun getSessionUserId(nodeUrl: String = baseUrl, token: String? = accessToken): String? =
        sessionSelf("getSessionUserId", nodeUrl, token)?.let { it.said("wa_id") ?: it.said("user_id") }

    /** What the current session may do on [nodeUrl], from the same read: `OBSERVER` … `SYSTEM_ADMIN`. Null when it cannot be read. */
    suspend fun getSessionRole(nodeUrl: String = baseUrl, token: String? = accessToken): String? =
        sessionSelf("getSessionRole", nodeUrl, token)?.said("role")

    private fun JsonObject.said(name: String): String? =
        (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

    private suspend fun sessionSelf(method: String, nodeUrl: String, token: String?): JsonObject? {
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/auth/me") { token?.let { header("Authorization", "Bearer $it") } }
            if (!response.status.isSuccess()) return null
            val root = Json.parseToJsonElement(response.bodyAsText()) as? JsonObject ?: return null
            (root["data"] as? JsonObject) ?: root
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logInfo(method, "session user not read (${e::class.simpleName})")
            null
        } finally {
            client.close()
        }
    }

    /**
     * Is [token] a LIVE user-account session on the node? Probes `GET /v1/auth/me`
     * (HTTP 200 ⇒ the opaque `sess:` token resolves to an active `wa_cert` row;
     * 401 ⇒ unknown/expired/revoked). This is the gate behind "sign in as <fedID>":
     * the founder's federation identity is accessible ONLY via the associated
     * user-account session, never as a credential-less door. The node separately
     * refuses to SIGN with the fedID without a live owner session (server-side
     * `resolve_user_signer` choke point), so this client check mirrors that.
     */
    suspend fun hasLiveSession(
        token: String,
        nodeUrl: String = baseUrl,
    ): Boolean {
        val method = "hasLiveSession"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/auth/me") {
                header("Authorization", "Bearer $token")
            }
            val ok = response.status.value == 200
            logInfo(method, "session probe → HTTP ${response.status.value} (live=$ok)")
            ok
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            false
        } finally {
            client.close()
        }
    }

    /**
     * [hasLiveSession] with its third answer kept: true live, false refused
     * (401/403), null could not tell (no answer, another status). TokenManager
     * asks this before believing a 401 (CIRISClient#386), and "the node did not
     * answer" must not read as "the node ended your session".
     */
    suspend fun sessionLiveness(token: String, nodeUrl: String = baseUrl): Boolean? {
        val method = "sessionLiveness"
        val client = federationHttpClient(requestTimeoutMillis = 10_000)
        return try {
            val status = client.get("$nodeUrl/v1/auth/me") {
                header("Authorization", "Bearer $token")
            }.status.value
            ai.ciris.mobile.shared.auth.sessionLivenessFromStatus(status)
                .also { logInfo(method, "session probe → HTTP $status (live=$it)") }
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            null
        } finally {
            client.close()
        }
    }

    /**
     * `POST {nodeUrl}/v1/auth/refresh` — swap a LIVE session for a new one; the
     * node revokes the one presented (CIRISServer `src/auth/session.rs`
     * `refresh`). See `auth/SessionRenewal`.
     */
    suspend fun refreshSession(token: String, nodeUrl: String = baseUrl): ai.ciris.mobile.shared.auth.SessionRefreshAnswer {
        val method = "refreshSession"
        val client = federationHttpClient(requestTimeoutMillis = 15_000)
        return try {
            val response = client.post("$nodeUrl/v1/auth/refresh") {
                header("Authorization", "Bearer $token")
            }
            val status = response.status.value
            val access = if (status == 200) {
                runCatching {
                    Json.parseToJsonElement(response.bodyAsText()).jsonObject["access_token"]?.jsonPrimitive?.contentOrNull
                }.getOrNull()
            } else null
            ai.ciris.mobile.shared.auth.sessionRefreshAnswer(status, access)
                .also { logInfo(method, "refresh → HTTP $status (${it::class.simpleName})") }
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            ai.ciris.mobile.shared.auth.SessionRefreshAnswer.Unanswered
        } finally {
            client.close()
        }
    }

    // ── Stay signed in, and the sign-in linked to the owner (CIRISClient#436, CIRISServer#992) ──────
    // Loopback only on the node, advertised as `auth_remember` / `auth_link`; 404 on an older node, which each
    // classifier reads as NotServed. Tokens are never logged.

    /** One POST to an auth route: (status, body), or null when there was no answer. */
    private suspend fun authPost(method: String, url: String, bearer: String?, body: String?): Pair<Int, String>? {
        val client = federationHttpClient(requestTimeoutMillis = 15_000)
        return try {
            val response = client.post(url) {
                bearer?.let { header("Authorization", "Bearer $it") }
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            }
            val raw = response.bodyAsText()
            logInfo(method, "POST $url → HTTP ${response.status.value} reason_id=${ai.ciris.mobile.shared.auth.authReasonId(raw) ?: "<none>"}")
            response.status.value to raw
        } catch (e: Exception) {
            logException(method, e, "url=$url")
            null
        } finally {
            client.close()
        }
    }

    /** `POST {nodeUrl}/v1/auth/remember` (Bearer = the session) → a 90-day remember token. */
    suspend fun issueRememberToken(session: String, nodeUrl: String = baseUrl): ai.ciris.mobile.shared.auth.RememberIssue =
        authPost("issueRememberToken", "$nodeUrl/v1/auth/remember", session, null)
            ?.let { (s, b) -> ai.ciris.mobile.shared.auth.rememberIssueFrom(s, b) }
            ?: ai.ciris.mobile.shared.auth.RememberIssue.Unanswered

    /** `POST {nodeUrl}/v1/auth/remember/session {remember_token}` → a session and a NEW remember token. */
    suspend fun sessionFromRememberToken(rememberToken: String, nodeUrl: String = baseUrl): ai.ciris.mobile.shared.auth.RememberedSessionAnswer =
        authPost("sessionFromRememberToken", "$nodeUrl/v1/auth/remember/session", null, buildJsonObject { put("remember_token", rememberToken) }.toString())
            ?.let { (s, b) -> ai.ciris.mobile.shared.auth.rememberedSessionFrom(s, b) }
            ?: ai.ciris.mobile.shared.auth.RememberedSessionAnswer.Unanswered

    /** `POST {nodeUrl}/v1/auth/remember/forget {remember_token}`. Best effort. */
    suspend fun forgetRememberToken(rememberToken: String, bearer: String?, nodeUrl: String = baseUrl) {
        authPost("forgetRememberToken", "$nodeUrl/v1/auth/remember/forget", bearer, buildJsonObject { put("remember_token", rememberToken) }.toString())
    }

    /**
     * `POST {nodeUrl}/v1/auth/oauth/link`, Bearer = the owner session: `{provider, hold}` or `{provider, id_token}`.
     * Exactly one of [hold] and [idToken] is sent (the hold when there is one).
     */
    suspend fun linkSignInToOwner(
        ownerSession: String,
        provider: String,
        hold: String?,
        idToken: String?,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.auth.OwnerLinkAnswer {
        val body = buildJsonObject {
            put("provider", provider)
            if (!hold.isNullOrBlank()) put("hold", hold) else if (!idToken.isNullOrBlank()) put("id_token", idToken)
        }.toString()
        return authPost("linkSignInToOwner", "$nodeUrl/v1/auth/oauth/link", ownerSession, body)
            ?.let { (s, b) -> ai.ciris.mobile.shared.auth.ownerLinkAnswerFrom(s, b) }
            ?: ai.ciris.mobile.shared.auth.OwnerLinkAnswer.Unanswered
    }

    /** `POST {nodeUrl}/v1/auth/owner/password`, Bearer = the owner session: `{password, username?}`. */
    suspend fun setOwnerPassword(
        ownerSession: String,
        password: String,
        username: String?,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.auth.OwnerLinkAnswer {
        val body = buildJsonObject {
            put("password", password)
            if (!username.isNullOrBlank()) put("username", username)
        }.toString()
        return authPost("setOwnerPassword", "$nodeUrl/v1/auth/owner/password", ownerSession, body)
            ?.let { (s, b) -> ai.ciris.mobile.shared.auth.ownerLinkAnswerFrom(s, b) }
            ?: ai.ciris.mobile.shared.auth.OwnerLinkAnswer.Unanswered
    }

    /**
     * **Register an accord holder** — `POST {nodeUrl}/v1/accord/holder`
     * (owner-session-gated). Admits a holder's self-signed `accord_holder`
     * [holderRecord] (+ the optional `portable_2fa` [custodyAttestation] from
     * provisioning, verified against the pinned Yubico root). The two artifacts
     * are the verbatim ones [provisionAccordHolder] returned; the app never
     * inspects them. Used by the genesis ceremony to register each of the 6 keys.
     */
    suspend fun registerAccordHolder(
        holderRecord: kotlinx.serialization.json.JsonElement,
        custodyAttestation: kotlinx.serialization.json.JsonElement? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ) {
        val method = "registerAccordHolder"
        logInfo(method, "POST $nodeUrl/v1/accord/holder")
        val client = federationHttpClient()
        try {
            val bodyJson = buildJsonObject {
                put("key_record", holderRecord)
                custodyAttestation?.let { put("custody_attestation", it) }
            }
            val response = client.post("$nodeUrl/v1/accord/holder") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("register holder failed: ${response.status}: ${raw.take(220)}")
            }
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **Build the genesis family envelope** —
     * `POST {nodeUrl}/v1/accord/genesis/envelope` (owner-gated). Returns the
     * canonical, JCS-significant envelope over the PRIMARY [memberKeyIds] (fixed
     * order). The holders co-sign it byte-for-byte; the app NEVER rebuilds it.
     */
    suspend fun genesisEnvelope(
        memberKeyIds: List<String>,
        familyName: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.GenesisEnvelopeResponse {
        val method = "genesisEnvelope"
        logInfo(method, "POST $nodeUrl/v1/accord/genesis/envelope members=${memberKeyIds.size}")
        val client = federationHttpClient()
        return try {
            val bodyJson = buildJsonObject {
                familyName?.takeIf { it.isNotBlank() }?.let { put("family_name", JsonPrimitive(it)) }
                put("member_key_ids", JsonArray(memberKeyIds.map { JsonPrimitive(it.trim()) }))
            }
            val response = client.post("$nodeUrl/v1/accord/genesis/envelope") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("genesis envelope failed: ${response.status}: ${raw.take(220)}")
            }
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.GenesisEnvelopeResponse.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **Cosign the genesis family envelope** —
     * `POST {nodeUrl}/v1/accord/family/cosign` (loopback-only, `pkcs11`-gated).
     * One PRIMARY holder RE-INSERTS their YubiKey; the node re-opens it + the
     * USB-wrapped ML-DSA half and cosigns the verbatim [envelope]. The physical
     * touch IS the holder's consent. Returns `{ signature, member }` — the app
     * collects them and relays them to [genesisAssemble]. The app does NO crypto.
     */
    suspend fun cosignAccordFamily(
        keyId: String,
        mldsaUsbPath: String,
        envelope: kotlinx.serialization.json.JsonElement,
        userPin: String? = null,
        pivSlot: String? = null,
        modulePath: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.CosignFamilyResponse {
        val method = "cosignAccordFamily"
        logInfo(method, "POST $nodeUrl/v1/accord/family/cosign key_id=$keyId usb=$mldsaUsbPath")
        // Touch-gated like provisioning: re-opens the YubiKey + signs the envelope
        // (slot 9c touch-ALWAYS). Long timeout + touch-each-blink prompt.
        logInfo(method, "this needs YubiKey touch(es) (slot 9c is touch-ALWAYS); waiting up to ${ceremonyTimeoutMillis / 1000}s")
        val client = federationHttpClient(ceremonyTimeoutMillis)
        return try {
            val pkcs11 = buildJsonObject {
                userPin?.takeIf { it.isNotBlank() }?.let { put("user_pin", JsonPrimitive(it)) }
                pivSlot?.takeIf { it.isNotBlank() }?.let { put("piv_slot", JsonPrimitive(it)) }
                modulePath?.takeIf { it.isNotBlank() }?.let { put("module_path", JsonPrimitive(it)) }
            }
            val bodyJson = buildJsonObject {
                put("key_id", JsonPrimitive(keyId.trim()))
                put("mldsa_usb_path", JsonPrimitive(mldsaUsbPath.trim()))
                put("envelope", envelope)
                put("pkcs11", pkcs11)
            }
            val response = client.post("$nodeUrl/v1/accord/family/cosign") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("cosign family failed: ${response.status}: ${raw.take(220)}")
            }
            logInfo(method, "cosigned key_id=$keyId")
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.CosignFamilyResponse.serializer(),
                raw,
            )
        } catch (e: Exception) {
            val hint = if (e is io.ktor.client.plugins.HttpRequestTimeoutException) {
                " — timed out waiting for YubiKey touch; touch the key EACH time it blinks and retry"
            } else {
                ""
            }
            logException(method, e, "nodeUrl=$nodeUrl$hint")
            throw RuntimeException("${e.message ?: "cosign failed"}$hint", e)
        } finally {
            client.close()
        }
    }

    /**
     * **Assemble the genesis** — `POST {nodeUrl}/v1/accord/genesis/assemble`
     * (owner-gated). Verifies the 2-of-3 founder quorum over the verbatim
     * [envelope] using the collected [founders] (`ThresholdMember`s) + [signatures]
     * (`ThresholdSignature`s) from [cosignAccordFamily], then returns the assembled
     * genesis — the cold-start bake artifact (CIRISVerify#107) the operator SAVES.
     */
    suspend fun genesisAssemble(
        envelope: kotlinx.serialization.json.JsonElement,
        founders: List<kotlinx.serialization.json.JsonElement>,
        signatures: List<kotlinx.serialization.json.JsonElement>,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.GenesisAssembleResponse {
        val method = "genesisAssemble"
        logInfo(method, "POST $nodeUrl/v1/accord/genesis/assemble founders=${founders.size} sigs=${signatures.size}")
        val client = federationHttpClient()
        return try {
            val bodyJson = buildJsonObject {
                put("envelope", envelope)
                put("founders", JsonArray(founders))
                put("signatures", JsonArray(signatures))
            }
            val response = client.post("$nodeUrl/v1/accord/genesis/assemble") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("genesis assemble failed: ${response.status}: ${raw.take(220)}")
            }
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.GenesisAssembleResponse.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    // ─── THIS NODE'S TRUST ROOT (card: Accord › trust root) — CIRISServer#400 ──
    //
    // `src/trust_root_api.rs`. All but the two public reads are LOOPBACK-ONLY (`:422-424`,
    // CIRISServer#652): a caller off the node's machine gets a 403, bare on 0.5 and
    // `auth.loopback_only` since. Every non-2xx raises a typed [NodeRefusal] so the screen can tell
    // "not on this machine" from "this node predates the route" from a typed
    // refusal (`trustRootFailure`); none of them returns an empty listing.
    // Node-owned: always the NODE url, never `$baseUrl` (CIRISAgent#1213).

    /** `GET {nodeUrl}/v1/trust-root` — which roots this node accepts, and its genesis posture. */
    suspend fun getTrustRoots(
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.TrustRootListingDto {
        val method = "getTrustRoots"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/trust-root") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.TrustRootListingDto.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * `GET {nodeUrl}/v1/trust-root/bundle` — the genesis bundle a node before 0.7 runs
     * on (ciris-server 0.5.220, CIRISServer#726); see [getTrustRootLineage]. PUBLIC: no loopback gate, no
     * session. A node without the route answers a bare 404 ([NodeRefusal]).
     */
    suspend fun getTrustRootBundle(
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.TrustRootBundleDto {
        val method = "getTrustRootBundle"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/trust-root/bundle")
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.TrustRootBundleDto.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * `GET {nodeUrl}/v1/trust-root/lineage-head` — the genesis this device runs on, by its object id, and the head of its
     * lineage (0.7.0). PUBLIC, as the bundle was. The older route serves the registry's frozen body since then, the same
     * on every node, so [getTrustRootBundle] is for a server that has no such route (a bare 404).
     */
    suspend fun getTrustRootLineage(
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.TrustRootLineageDto {
        val method = "getTrustRootLineage"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/trust-root/lineage-head")
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.TrustRootLineageDto.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * `POST {nodeUrl}/v1/trust-root/import` — adopt a portable seed: its signed statements as they came, or the whole
     * bundle where the seed is of the 0.5 form (`trustRootImportBody`). [allegianceFrom] is the source node's read-API
     * base URL, optional, and read by a 0.5 node only (`trust_root_api.rs:207-212`).
     */
    suspend fun importTrustRoot(
        bundle: kotlinx.serialization.json.JsonElement,
        allegianceFrom: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.TrustRootImportResult {
        val method = "importTrustRoot"
        logInfo(method, "POST $nodeUrl/v1/trust-root/import allegiance_from=${allegianceFrom ?: "(none)"}")
        val client = federationHttpClient()
        return try {
            val bodyJson = ai.ciris.mobile.shared.models.federation.trustRootImportBody(bundle, allegianceFrom)
            val response = client.post("$nodeUrl/v1/trust-root/import") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyJson.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.TrustRootImportResult.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /** `DELETE {nodeUrl}/v1/trust-root/{root_key_id}` — withdraw this node's acceptance (records are kept). */
    suspend fun untrustRoot(
        rootKeyId: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.TrustRootUntrustResult {
        val method = "untrustRoot"
        logInfo(method, "DELETE $nodeUrl/v1/trust-root/$rootKeyId")
        val client = federationHttpClient()
        return try {
            val response = client.delete("$nodeUrl/v1/trust-root/${rootKeyId.encodeURLPathPart()}") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.TrustRootUntrustResult.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * `POST {nodeUrl}/v1/trust-root/{root_key_id}/accept` — the owner trusts a root again that this device holds
     * (0.7.7, `src/trust_root_api.rs:225-277`): the way back from [untrustRoot]. The device signs with the owner's key.
     */
    suspend fun acceptTrustRoot(
        rootKeyId: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.TrustRootAcceptResult {
        val method = "acceptTrustRoot"
        logInfo(method, "POST $nodeUrl/v1/trust-root/$rootKeyId/accept")
        val client = federationHttpClient()
        return try {
            val response = client.post("$nodeUrl/v1/trust-root/${rootKeyId.encodeURLPathPart()}/accept") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.TrustRootAcceptResult.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /** `GET {nodeUrl}/v1/accord/family/history` — the accord family's version chain (`src/accord.rs:2355`). */
    suspend fun getAccordFamilyHistory(
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.federation.FamilyHistoryResponse {
        val method = "getAccordFamilyHistory"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/accord/family/history") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.federation.FamilyHistoryResponse.serializer(),
                raw,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    // ─── Tier S (self-directed) + tier R (per-reader) — CIRISServer#345 ───────
    //
    // `src/admin_ops.rs`, the two rungs that act on NOBODY else: tier S is this
    // node's own three standings (shed load / stop accepting / legal
    // compulsion), tier R is what THIS reader makes of judgements other parties
    // issued. Owner session only (Bearer), and every act carries the owner's own
    // `delegation_id` + a free-text `reason`.
    //
    // Three properties this block is written to preserve:
    //
    //  1. **A failed read is never a clean one.** `GET /v1/admin/self` answers
    //     503 *with the standings still in the body* when an axis is unreadable,
    //     and `POST /v1/admin/reader/fold` does the same, precisely so a client
    //     reading only one half cannot conclude "nothing in force". Both halves
    //     are decoded here; neither is thrown away.
    //  2. **Unreachable is an answer.** Tier S is the only rung available under
    //     partition, so a transport failure returns `Unreachable` rather than
    //     throwing — the operator wants these controls exactly when the network
    //     is gone, and "could not reach the node" is not "nothing in force".
    //  3. **`compelled_by` rides on the compulsion alone.** Only
    //     [selfDeclareCompelled] takes it; the other five acts have no parameter
    //     that could carry it, so a voluntary stop cannot wear a compelled one's
    //     marks.

    /** The one refusal shape `refusal()` / `err()` emit, or null if this body is
     *  not one (e.g. the 503 that still carries standings). */
    private fun adminRefusalOrNull(
        raw: String,
    ): ai.ciris.mobile.shared.models.selfreader.AdminRefusalDto? = try {
        val obj = jsonConfig.parseToJsonElement(raw).jsonObject
        if (obj["refused"]?.jsonPrimitive?.booleanOrNull == true) {
            jsonConfig.decodeFromString(
                ai.ciris.mobile.shared.models.selfreader.AdminRefusalDto.serializer(),
                raw,
            )
        } else {
            null
        }
    } catch (_: Exception) {
        null
    }

    /** A body we could not read at all. Carries no `id`, so the UI falls back to
     *  the raw text — and, being a refusal, is never rendered as a clean state. */
    private fun adminOpaqueRefusal(
        raw: String,
    ): ai.ciris.mobile.shared.models.selfreader.AdminRefusalDto =
        ai.ciris.mobile.shared.models.selfreader.AdminRefusalDto(
            refused = true,
            refusal = "unreadable_response",
            message = ai.ciris.mobile.shared.models.selfreader.AdminMessage(
                id = "",
                text = raw.take(240).ifBlank { "The node returned no body." },
            ),
        )

    /** Does this body carry the named object? Used to tell the tier S / tier R
     *  503-with-content halves from a plain refusal at the same status. */
    private fun bodyHasKey(raw: String, key: String): Boolean = try {
        jsonConfig.parseToJsonElement(raw).jsonObject[key] != null
    } catch (_: Exception) {
        false
    }

    /**
     * The three self-directed standings, side by side —
     * `GET {nodeUrl}/v1/admin/self`.
     *
     * A 503 whose body still carries `standings` is a READ, flagged
     * [ai.ciris.mobile.shared.models.selfreader.SelfStandingOutcome.Read.partiallyUnreadable]:
     * the unreadable axes are present and marked `unreadable`, and must not be
     * shown as "nothing in force".
     */
    suspend fun getSelfStanding(
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.selfreader.SelfStandingOutcome {
        val method = "getSelfStanding"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/admin/self") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            val carriesStandings = bodyHasKey(raw, "standings")
            if (response.status.isSuccess() || carriesStandings) {
                val decoded = jsonConfig.decodeFromString(
                    ai.ciris.mobile.shared.models.selfreader.SelfStandingResponse.serializer(),
                    raw,
                )
                ai.ciris.mobile.shared.models.selfreader.SelfStandingOutcome.Read(
                    response = decoded,
                    partiallyUnreadable = !response.status.isSuccess() ||
                        !decoded.unreadableAxes.isNullOrEmpty(),
                )
            } else {
                val refusal = adminRefusalOrNull(raw)
                if (response.status.value == 404 && refusal == null) {
                    // An id-less 404 is the route not mounted (every edition-2 node), not a refusal.
                    ai.ciris.mobile.shared.models.selfreader.SelfStandingOutcome.NotMounted(response.status.value)
                } else {
                    ai.ciris.mobile.shared.models.selfreader.SelfStandingOutcome.Refused(
                        refusal = refusal ?: adminOpaqueRefusal(raw),
                        httpStatus = response.status.value,
                    )
                }
            }
        } catch (e: Exception) {
            // Deliberately NOT rethrown: see property 2 above.
            logException(method, e, "nodeUrl=$nodeUrl")
            ai.ciris.mobile.shared.models.selfreader.SelfStandingOutcome.Unreachable(
                e.message ?: e::class.simpleName ?: "unreachable",
            )
        } finally {
            client.close()
        }
    }

    /**
     * Owner login against the LOCAL NODE — `POST {localNodeUrl}/v1/auth/login`.
     *
     * The post-claim owner session MUST come from the node: the self-claim writes
     * the owner ROOT cert into the node's substrate and ROTATES the setup session
     * (FSD/FIRST_RUN_STATECHART.md, axis S), while the brain (:8080) is still in
     * setup mode with no auth routes mounted — `login()` (SDK, brain-bound) can
     * never succeed at that point (its 404 body fails LoginResponse parsing,
     * which is exactly the E6x failure the first conformance runs captured).
     * Accepts the friendly username OR the wa_id. Response shape verified live
     * on ciris-server 0.5.122:
     * {"access_token","token_type","expires_in","role","user_id"}.
     *
     * Returns the bearer token; does NOT mutate [accessToken] — callers decide.
     */
    suspend fun loginToNode(
        username: String,
        password: String,
        localNodeUrl: String = LOCAL_NODE_URL,
    ): String {
        val method = "loginToNode"
        logInfo(method, "POST $localNodeUrl/v1/auth/login")
        val client = federationHttpClient()
        return try {
            val response = client.post("$localNodeUrl/v1/auth/login") {
                contentType(ContentType.Application.Json)
                setBody(
                    buildJsonObject {
                        put("username", username)
                        put("password", password)
                    }.toString()
                )
            }
            val raw = response.bodyAsText()
            // Kept whole: a wrong password is the node's no, by its reason id, and not a missing answer (CIRISClient#724).
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw, response.headers["Retry-After"])
            val obj = Json.parseToJsonElement(raw).jsonObject
            val tokenValue = obj["access_token"]?.jsonPrimitive?.content
            if (tokenValue.isNullOrBlank()) {
                throw RuntimeException("node login: no access_token in response: ${raw.take(200)}")
            }
            logInfo(
                method,
                "node owner session established (role=${obj["role"]?.jsonPrimitive?.content} " +
                    "user_id=${obj["user_id"]?.jsonPrimitive?.content})",
            )
            tokenValue
        } catch (e: Exception) {
            logException(method, e, "localNodeUrl=$localNodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **Author the explicit trace-sharing consent** —
     * `POST {localNodeUrl}/v1/federation/consent` (owner-gated; ciris-server
     * >= the explicit-consent cut). Consent is NO LONGER auto-authored at node
     * boot: when the user opts into "Send traces to CIRIS L3C", the wizard (or
     * the Manage Consent card) must author `consent:replication` explicitly,
     * once, AFTER the owner claim (pre-claim the route 403s). Idempotent —
     * re-POST is a no-op.
     *
     * When [peerKeyId] is null, the method resolves the canonical the node is
     * rooted to via `GET {localNodeUrl}/v1/accord/canonical/servers` (first
     * entry). [attestationPrefixes] is the explicit scope the user consented
     * to (empty ⇒ the node 400s — pass what was actually consented).
     *
     * [analyze] is CC#46's be-scored dimension and is the OWNER'S ANSWER —
     * pass what they chose. The substrate marks it `required: false` with named
     * costs, so a caller that always sends true grants a dimension the user was
     * never asked about. The default exists only for callers acting on a
     * standing opt-in with no fresh answer to hand.
     *
     * @return the raw response body (carries `grant_attestation_id`).
     */
    suspend fun authorFederationConsent(
        peerKeyId: String? = null,
        attestationPrefixes: List<String> = FederationConsentScopes.TO_CANONICAL,
        analyze: Boolean = true,
        localNodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): String {
        val method = "authorFederationConsent"
        val client = federationHttpClient()
        return try {
            val peer = peerKeyId ?: run {
                // `canonical/servers`, NOT `canonical-servers`. The route is
                // `/v1/accord/canonical/servers` (accord_provision.rs:3458); the
                // hyphenated spelling 404s and there is no redirect. Verified live:
                //   :4243 /v1/accord/canonical-servers  -> 404
                //   :4243 /v1/accord/canonical/servers  -> 200 {"servers":[...]}
                //
                // The cost of the typo was the whole trace plane. Consent WAS
                // requested and the owner session WAS valid; this lookup threw, the
                // catch is non-fatal by design, and setup completed reporting
                // success while `consent:replication` was never authored — so
                // sealed traces strand at (self, local) forever. A first-run wizard
                // that says it consented and did not is exactly the failure the
                // [ORDER] saga logging exists to make visible.
                val resp = client.get("$localNodeUrl/v1/accord/canonical/servers") {
                    token?.let { header("Authorization", "Bearer $it") }
                }
                val raw = resp.bodyAsText()
                if (!resp.status.isSuccess()) {
                    throw NodeRefusal.fromBody(resp.status.value, raw)
                }
                // Envelope-tolerant first-key extraction: [{"key_id": ...}] or {"data":[...]}
                Regex("\"key_id\"\\s*:\\s*\"([^\"]+)\"").find(raw)?.groupValues?.get(1)
                    ?: throw RuntimeException("no canonical server in: ${raw.take(200)}")
            }
            val prefixesJson = attestationPrefixes.joinToString(",") { "\"$it\"" }
            logInfo(method, "POST $localNodeUrl/v1/federation/consent peer=$peer scope=$attestationPrefixes")
            val response = client.post("$localNodeUrl/v1/federation/consent") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                // `analyze`: CC#46 (persist v22) — the subject's consent to BE SCORED
                // (consent:state:granted:v1, scope analyze, naming the recipient's
                // DERIVED key). Forward-compat: servers without the field ignore it;
                // the CIRISServer ask extends the route to author it atomically.
                setBody("""{"peer_key_id":"$peer","attestation_prefixes":[$prefixesJson],"analyze":$analyze}""")
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                logException(method, RuntimeException("status=${response.status} answer=${answerForLog(raw)}"), "localNodeUrl=$localNodeUrl")
                // A NodeRefusal, so setup keeps the node's reason id for the trace answer.
                throw NodeRefusal.fromBody(response.status.value, raw)
            }
            raw
        } catch (e: Exception) {
            logException(method, e, "localNodeUrl=$localNodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /** Shared body for all six tier S acts. */
    private suspend fun postSelfAct(
        method: String,
        path: String,
        request: ai.ciris.mobile.shared.models.selfreader.SelfCommitRequest,
        nodeUrl: String,
        token: String?,
    ): ai.ciris.mobile.shared.models.selfreader.SelfActOutcome {
        val client = federationHttpClient()
        return try {
            val bodyText = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.selfreader.SelfCommitRequest.serializer(),
                request,
            )
            val response = client.post("$nodeUrl$path") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            val raw = response.bodyAsText()
            if (response.status.isSuccess()) {
                ai.ciris.mobile.shared.models.selfreader.SelfActOutcome.Recorded(
                    jsonConfig.decodeFromString(
                        ai.ciris.mobile.shared.models.selfreader.SelfActResponse.serializer(),
                        raw,
                    ),
                )
            } else {
                ai.ciris.mobile.shared.models.selfreader.SelfActOutcome.Refused(
                    refusal = adminRefusalOrNull(raw) ?: adminOpaqueRefusal(raw),
                    httpStatus = response.status.value,
                )
            }
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, path=$path")
            ai.ciris.mobile.shared.models.selfreader.SelfActOutcome.Unreachable(
                e.message ?: e::class.simpleName ?: "unreachable",
            )
        } finally {
            client.close()
        }
    }

    /** Shed my own load — `POST {nodeUrl}/v1/admin/self/shed`. Axis `load_shed`. */
    suspend fun selfShedLoad(
        delegationId: String,
        reason: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.selfreader.SelfActOutcome = postSelfAct(
        method = "selfShedLoad",
        path = "/v1/admin/self/shed",
        request = ai.ciris.mobile.shared.models.selfreader.SelfCommitRequest(
            delegationId = delegationId,
            reason = reason,
        ),
        nodeUrl = nodeUrl,
        token = token,
    )

    /** Carry a full load again — `POST {nodeUrl}/v1/admin/self/resume-load`. */
    suspend fun selfResumeLoad(
        delegationId: String,
        reason: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.selfreader.SelfActOutcome = postSelfAct(
        method = "selfResumeLoad",
        path = "/v1/admin/self/resume-load",
        request = ai.ciris.mobile.shared.models.selfreader.SelfCommitRequest(
            delegationId = delegationId,
            reason = reason,
        ),
        nodeUrl = nodeUrl,
        token = token,
    )

    /**
     * Take on nothing new — `POST {nodeUrl}/v1/admin/self/stop-accepting`.
     * Axis `accepting`. **A CHOICE this node made**, and never a flavour of
     * compulsion: it takes no `compelled_by`.
     */
    suspend fun selfStopAccepting(
        delegationId: String,
        reason: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.selfreader.SelfActOutcome = postSelfAct(
        method = "selfStopAccepting",
        path = "/v1/admin/self/stop-accepting",
        request = ai.ciris.mobile.shared.models.selfreader.SelfCommitRequest(
            delegationId = delegationId,
            reason = reason,
        ),
        nodeUrl = nodeUrl,
        token = token,
    )

    /** Accept again — `POST {nodeUrl}/v1/admin/self/resume-accepting`. */
    suspend fun selfResumeAccepting(
        delegationId: String,
        reason: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.selfreader.SelfActOutcome = postSelfAct(
        method = "selfResumeAccepting",
        path = "/v1/admin/self/resume-accepting",
        request = ai.ciris.mobile.shared.models.selfreader.SelfCommitRequest(
            delegationId = delegationId,
            reason = reason,
        ),
        nodeUrl = nodeUrl,
        token = token,
    )

    /**
     * Declare legal compulsion — `POST {nodeUrl}/v1/admin/self/compelled`.
     * Axis `legal_compulsion`, and its own act: force applied from OUTSIDE the
     * mesh, never recorded as a choice.
     *
     * @param compelledBy optional, and the ONLY act that carries it. Blank is a
     *   real answer — an operator under a gag order may be unable to name the
     *   authority, and a compulsion nobody can attribute still deserves a trace.
     */
    suspend fun selfDeclareCompelled(
        delegationId: String,
        reason: String,
        compelledBy: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.selfreader.SelfActOutcome = postSelfAct(
        method = "selfDeclareCompelled",
        path = "/v1/admin/self/compelled",
        request = ai.ciris.mobile.shared.models.selfreader.SelfCommitRequest(
            delegationId = delegationId,
            reason = reason,
            compelledBy = compelledBy?.trim()?.takeIf { it.isNotEmpty() },
        ),
        nodeUrl = nodeUrl,
        token = token,
    )

    /**
     * The compulsion ended — `POST {nodeUrl}/v1/admin/self/compulsion-lifted`.
     * A distinct act: a compulsion that ENDED is not a compulsion that never
     * happened, and both rows survive.
     */
    suspend fun selfCompulsionLifted(
        delegationId: String,
        reason: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.selfreader.SelfActOutcome = postSelfAct(
        method = "selfCompulsionLifted",
        path = "/v1/admin/self/compulsion-lifted",
        request = ai.ciris.mobile.shared.models.selfreader.SelfCommitRequest(
            delegationId = delegationId,
            reason = reason,
        ),
        nodeUrl = nodeUrl,
        token = token,
    )

    /**
     * What THIS reader makes of the judgements it holds about one subject —
     * `POST {nodeUrl}/v1/admin/reader/fold`. Read-only.
     *
     * The 503 half is decoded too, as
     * [ai.ciris.mobile.shared.models.selfreader.ReaderFoldOutcome.Unreadable]:
     * an unreadable policy rendered as an empty one silently drops every
     * restriction it carried.
     */
    suspend fun readerFold(
        subjectKeyId: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.selfreader.ReaderFoldOutcome {
        val method = "readerFold"
        val client = federationHttpClient()
        return try {
            val bodyText = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.selfreader.ReaderFoldRequest.serializer(),
                ai.ciris.mobile.shared.models.selfreader.ReaderFoldRequest(
                    subjectKeyId = subjectKeyId,
                ),
            )
            val response = client.post("$nodeUrl/v1/admin/reader/fold") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            val raw = response.bodyAsText()
            val decodeFold = {
                jsonConfig.decodeFromString(
                    ai.ciris.mobile.shared.models.selfreader.ReaderFoldResponse.serializer(),
                    raw,
                )
            }
            when {
                response.status.isSuccess() ->
                    ai.ciris.mobile.shared.models.selfreader.ReaderFoldOutcome.Read(decodeFold())
                // The unreadable standing rendered on BOTH halves.
                bodyHasKey(raw, "standing") && adminRefusalOrNull(raw) == null ->
                    ai.ciris.mobile.shared.models.selfreader.ReaderFoldOutcome.Unreadable(decodeFold())
                else -> ai.ciris.mobile.shared.models.selfreader.ReaderFoldOutcome.Refused(
                    refusal = adminRefusalOrNull(raw) ?: adminOpaqueRefusal(raw),
                    httpStatus = response.status.value,
                )
            }
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, subject=$subjectKeyId")
            ai.ciris.mobile.shared.models.selfreader.ReaderFoldOutcome.Unreachable(
                e.message ?: e::class.simpleName ?: "unreachable",
            )
        } finally {
            client.close()
        }
    }

    /** Shared body for honour + decline: same gates, opposite decision, SAME
     *  success shape — a decline is not an error path. */
    private suspend fun postReaderDecision(
        method: String,
        path: String,
        request: ai.ciris.mobile.shared.models.selfreader.ReaderCommitRequest,
        nodeUrl: String,
        token: String?,
    ): ai.ciris.mobile.shared.models.selfreader.ReaderDecisionOutcome {
        val client = federationHttpClient()
        return try {
            val bodyText = jsonConfig.encodeToString(
                ai.ciris.mobile.shared.models.selfreader.ReaderCommitRequest.serializer(),
                request,
            )
            val response = client.post("$nodeUrl$path") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(bodyText)
            }
            val raw = response.bodyAsText()
            if (response.status.isSuccess()) {
                ai.ciris.mobile.shared.models.selfreader.ReaderDecisionOutcome.Recorded(
                    jsonConfig.decodeFromString(
                        ai.ciris.mobile.shared.models.selfreader.ReaderDecisionResponse.serializer(),
                        raw,
                    ),
                )
            } else {
                ai.ciris.mobile.shared.models.selfreader.ReaderDecisionOutcome.Refused(
                    refusal = adminRefusalOrNull(raw) ?: adminOpaqueRefusal(raw),
                    httpStatus = response.status.value,
                )
            }
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl, path=$path")
            ai.ciris.mobile.shared.models.selfreader.ReaderDecisionOutcome.Unreachable(
                e.message ?: e::class.simpleName ?: "unreachable",
            )
        } finally {
            client.close()
        }
    }

    /** Adopt one judgement — `POST {nodeUrl}/v1/admin/reader/honour`. */
    suspend fun readerHonour(
        judgementId: String,
        delegationId: String,
        reason: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.selfreader.ReaderDecisionOutcome = postReaderDecision(
        method = "readerHonour",
        path = "/v1/admin/reader/honour",
        request = ai.ciris.mobile.shared.models.selfreader.ReaderCommitRequest(
            judgementId = judgementId,
            delegationId = delegationId,
            reason = reason,
        ),
        nodeUrl = nodeUrl,
        token = token,
    )

    /**
     * Refuse one judgement — `POST {nodeUrl}/v1/admin/reader/decline`.
     *
     * **A normal outcome, not an error.** An issued judgement is advisory to
     * each reader; two readers with different policies reaching different,
     * both-valid states from the same judgement is the design working. This
     * returns the same
     * [Recorded][ai.ciris.mobile.shared.models.selfreader.ReaderDecisionOutcome.Recorded]
     * a honour does.
     */
    suspend fun readerDecline(
        judgementId: String,
        delegationId: String,
        reason: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.selfreader.ReaderDecisionOutcome = postReaderDecision(
        method = "readerDecline",
        path = "/v1/admin/reader/decline",
        request = ai.ciris.mobile.shared.models.selfreader.ReaderCommitRequest(
            judgementId = judgementId,
            delegationId = delegationId,
            reason = reason,
        ),
        nodeUrl = nodeUrl,
        token = token,
    )

    // ─── Holistic SAFETY surface (/v1/safety/*) — CIRISServer v0.4.6 ──────────
    //
    // The safety cards drive THIS device's local node only. The app holds NO
    // keys and performs NO crypto: every signing / admission decision is made by
    // the node's substrate. These are plain localhost requests (Bearer [token]
    // for the owner session); there is no x-ciris signing in Kotlin.
    //
    // Mirrors CIRISServer/src/safety/{age,moderation,named,watchlist}.rs exactly.
    // Hand-written direct HTTP (not in the generated SDK).

    /**
     * **Set the caller's self-declared age band** — the onboarding "state your
     * age range" step. `POST {localNodeUrl}/v1/safety/age-assurance`.
     *
     * Mirrors `age.rs::set_age` (`SetAgeRequest { subject_key_id, band, level? }`).
     * Only the `self` level is settable here — the node rejects provider/
     * government with 400 (a subject cannot self-mint verified adulthood). The
     * node signs + promotes the assurance; the subject controls their own level
     * and misdeclaration NEVER slashes (it routes to adjudication).
     */
    suspend fun setAgeAssurance(
        subjectKeyId: String,
        band: AgeBand,
        level: AssuranceLevel? = null,
        localNodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): SetAgeResponse {
        val method = "setAgeAssurance"
        logInfo(method, "POST $localNodeUrl/v1/safety/age-assurance subject=${subjectKeyId.take(16)}…")
        val client = federationHttpClient()
        return try {
            val request = SetAgeRequest(subjectKeyId = subjectKeyId, band = band, level = level)
            val response = client.post("$localNodeUrl/v1/safety/age-assurance") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(jsonConfig.encodeToString(SetAgeRequest.serializer(), request))
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw RuntimeException("set age-assurance failed: ${response.status}: ${raw.take(200)}")
            }
            decodeFederationEnvelope(raw, SetAgeResponse.serializer())
        } catch (e: Exception) {
            logException(method, e, "localNodeUrl=$localNodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **Read an identity's current age assurance** —
     * `GET {nodeUrl}/v1/safety/age-assurance/{key_id}`. Mirrors `age.rs::get_age`
     * (`AgeStatusResponse { key_id, assurance? }`). `assurance` is null when none
     * is on record — callers MUST treat null PROTECTIVELY (default to minor).
     */
    suspend fun getAgeAssurance(
        keyId: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): AgeStatusResponse {
        val method = "getAgeAssurance"
        logDebug(method, "GET $nodeUrl/v1/safety/age-assurance/$keyId")
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/safety/age-assurance/$keyId") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "get age-assurance failed: ${response.status} for $keyId")
            }
            decodeFederationEnvelope(response.bodyAsText(), AgeStatusResponse.serializer())
        } catch (e: Exception) {
            logException(method, e, "keyId=$keyId")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **The aggregate protective posture/status** for an identity —
     * `GET {nodeUrl}/v1/safety/status/{key_id}`. Mirrors `age.rs::safety_status`
     * (`{ key_id, age_assurance?, honesty{…} }`). The honesty block is kept TRUE
     * by the server and surfaced verbatim by the child-safety card.
     */
    suspend fun getSafetyStatus(
        keyId: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): SafetyStatusResponse {
        val method = "getSafetyStatus"
        logDebug(method, "GET $nodeUrl/v1/safety/status/$keyId")
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/safety/status/$keyId") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "get safety status failed: ${response.status} for $keyId")
            }
            decodeFederationEnvelope(response.bodyAsText(), SafetyStatusResponse.serializer())
        } catch (e: Exception) {
            logException(method, e, "keyId=$keyId")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **File a ModerationEvent** — `POST {nodeUrl}/v1/safety/moderation`. Mirrors
     * `moderation.rs::moderation` (`ModerationRequest { signer_key_id,
     * community_key_id, duty, allegation_type, target_key_ids[], payload }`).
     *
     * Admitted IFF the signer holds the duty (`moderate`/`takedown`/`review`) or
     * sits on a live delegated chain (the §11.10 gate, enforced by the node).
     * Non-holders get 403 — "the duty is held or delegated, never assumed". The
     * app does no crypto; the node decides authority.
     */
    suspend fun fileModeration(
        signerKeyId: String,
        communityKeyId: String,
        duty: ModerationDuty,
        allegationType: String,
        targetKeyIds: List<String> = emptyList(),
        note: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ModerationResponse {
        val method = "fileModeration"
        logInfo(method, "POST $nodeUrl/v1/safety/moderation community=${communityKeyId.take(16)}… duty=$duty allegation=$allegationType")
        val client = federationHttpClient()
        return try {
            val request = ModerationRequest(
                signerKeyId = signerKeyId,
                communityKeyId = communityKeyId,
                duty = duty,
                allegationType = allegationType,
                targetKeyIds = targetKeyIds,
                payload = note?.let { ModerationPayload(note = it) },
            )
            val response = client.post("$nodeUrl/v1/safety/moderation") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(jsonConfig.encodeToString(ModerationRequest.serializer(), request))
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                throw nodeRefusal(method, response.status, raw)
            }
            decodeFederationEnvelope(raw, ModerationResponse.serializer())
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **The named-moderator existence status** for a community —
     * `GET {nodeUrl}/v1/safety/named-moderator/{community_key_id}`. Mirrors
     * `named.rs::named_status` (`{ community_key_id, existence{verdict…},
     * fails_secure }`). The verdict is one of `operate` / `auto_promote` /
     * `quiesce` (FAIL SECURE — better no group than an unmoderated one).
     */
    /**
     * Flag (or clear) a subject in a community — `POST /v1/safety/flag
     * {signer_key_id, community_key_id, subject_key_id, content_class, action}`
     * (CC 4.5.13). Duty-gated: a caller without `moderate` there is refused
     * 403. [contentClass] is `infohazard` | `reported`; [action] `flag` | `clear`.
     * Returns the emitted attestation id.
     */
    suspend fun flagSubject(
        signerKeyId: String,
        communityKeyId: String,
        subjectKeyId: String,
        contentClass: String,
        action: String = "flag",
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): String {
        val method = "flagSubject"
        logInfo(method, "POST $nodeUrl/v1/safety/flag community=${communityKeyId.take(16)}… class=$contentClass action=$action")
        val client = federationHttpClient()
        return try {
            val response = client.post("$nodeUrl/v1/safety/flag") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("signer_key_id", signerKeyId)
                    put("community_key_id", communityKeyId)
                    put("subject_key_id", subjectKeyId)
                    put("content_class", contentClass)
                    put("action", action)
                }.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            jsonConfig.parseToJsonElement(raw).jsonObject["attestation_id"]?.jsonPrimitive?.contentOrNull ?: ""
        } catch (e: Exception) {
            logException(method, e, "url=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    suspend fun getNamedModerator(
        communityKeyId: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): NamedModeratorResponse {
        val method = "getNamedModerator"
        logDebug(method, "GET $nodeUrl/v1/safety/named-moderator/$communityKeyId")
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/safety/named-moderator/$communityKeyId") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "named-moderator fetch failed: ${response.status} for $communityKeyId")
            }
            decodeFederationEnvelope(response.bodyAsText(), NamedModeratorResponse.serializer())
        } catch (e: Exception) {
            logException(method, e, "communityKeyId=$communityKeyId")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **The current watchlist enables for a group** —
     * `GET {nodeUrl}/v1/safety/watchlist/{group_key_id}`. Mirrors
     * `watchlist.rs::list_enables` (`{ group_key_id, enables[], honesty{…} }`).
     * The honesty block (per-group/never-global, cannot reach private content,
     * hashes operator-provisioned) is surfaced verbatim by the child-safety card.
     */
    suspend fun getWatchlist(
        groupKeyId: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): WatchlistListResponse {
        val method = "getWatchlist"
        logDebug(method, "GET $nodeUrl/v1/safety/watchlist/$groupKeyId")
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/safety/watchlist/$groupKeyId") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "watchlist fetch failed: ${response.status} for $groupKeyId")
            }
            decodeFederationEnvelope(response.bodyAsText(), WatchlistListResponse.serializer())
        } catch (e: Exception) {
            logException(method, e, "groupKeyId=$groupKeyId")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **Enable or disable a per-group content watchlist** —
     * `POST {nodeUrl}/v1/safety/watchlist`. Mirrors `watchlist.rs::watchlist`'s
     * flattened body (`signer_key_id` + the flattened `WatchlistEnable`).
     *
     * Opt-in, default OFF, per-group, NEVER global. `moderate`-gated; CSAM
     * additionally `takedown`-gated (a CSAM match auto-files a takedown). Pass
     * `enabled=false` to turn a watchlist OFF (the node emits a `withdraws` —
     * consent requires revocability). Non-authorized signers get 403.
     */
    suspend fun setWatchlist(
        signerKeyId: String,
        groupKeyId: String,
        watchlistId: String,
        watchlistClass: WatchlistClass,
        enabled: Boolean,
        mode: WatchlistMode,
        routeToModerator: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): WatchlistResponse {
        val method = "setWatchlist"
        logInfo(method, "POST $nodeUrl/v1/safety/watchlist group=${groupKeyId.take(16)}… id=$watchlistId enabled=$enabled class=$watchlistClass")
        val client = federationHttpClient()
        return try {
            val request = WatchlistRequest(
                signerKeyId = signerKeyId,
                groupKeyId = groupKeyId,
                watchlistId = watchlistId,
                watchlistClass = watchlistClass,
                enabled = enabled,
                mode = mode,
                routeToModerator = routeToModerator,
            )
            val response = client.post("$nodeUrl/v1/safety/watchlist") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(jsonConfig.encodeToString(WatchlistRequest.serializer(), request))
            }
            val raw = response.bodyAsText()
            // A typed refusal, so the Safety card can tell the node's 401 (the
            // route wants the moderate-holder's request signature, which this
            // app does not produce — CSD-066 §3) from a 403 (not a holder).
            if (!response.status.isSuccess()) throw NodeRefusal.fromBody(response.status.value, raw)
            decodeFederationEnvelope(raw, WatchlistResponse.serializer())
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    // System Status (from /v1/system/health)
    // Uses direct HTTP to support dynamic baseUrl changes
    override suspend fun getSystemStatus(): SystemStatus {
        val method = "getSystemStatus"
        logDebug(method, "Fetching system health from $baseUrl")

        val client = agentHttpClient {
            install(io.ktor.client.plugins.contentnegotiation.ContentNegotiation) { json(jsonConfig) }
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 10000
                connectTimeoutMillis = 5000
            }
        }

        return try {
            val response = client.get("$baseUrl/v1/system/health") {
                authHeader()?.let { header("Authorization", it) }
            }

            if (!response.status.isSuccess()) {
                throw answered(response, "Health check failed: ${response.status}")
            }

            val body = response.bodyAsText()
            logDebug(method, "Response body: ${body.length} characters")

            // Parse JSON response
            val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            val parsed = json.parseToJsonElement(body).jsonObject
            val data = parsed["data"]?.jsonObject

            val status = data?.get("status")?.jsonPrimitive?.contentOrNull ?: "unknown"
            val role = data?.get("role")?.jsonPrimitive?.contentOrNull
            val cognitiveState = data?.get("cognitive_state")?.jsonPrimitive?.contentOrNull

            // Parse services for counts
            var healthyCount = 0
            var totalCount = 0
            data?.get("services")?.jsonObject?.forEach { (_, info) ->
                val svcInfo = info.jsonObject
                val svcHealthy = svcInfo["healthy"]?.jsonPrimitive?.intOrNull ?: 0
                val svcAvailable = svcInfo["available"]?.jsonPrimitive?.intOrNull ?: 0
                healthyCount += svcHealthy
                totalCount += svcAvailable
            }

            logDebug(method, "System status: $status, cognitive_state: $cognitiveState, services: $healthyCount/$totalCount")

            SystemStatus(
                status = status,
                role = role,
                cognitive_state = cognitiveState,
                services_online = healthyCount,
                services_total = totalCount,
                services = emptyMap()
            )
        } catch (e: Exception) {
            logException(method, e, "url=$baseUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * NODE VENDOR DRIFT #26 (restored after the 2.9.28 re-vendor dropped it):
     * probe the node's MERGED health at `/v1/system/health` (unauthenticated —
     * liveness is public). Returns the [NodeHealth] facts that drive the universal
     * client's node-vs-agent gate ([ai.ciris.mobile.shared.models.ClientMode]) and
     * the version-mismatch banner: the node `version`, its `role`
     * (`"fabric-node"` for a bare node), the optional `cognitive_state`, and the
     * three-state `data.agent.{folded,reachable}` verdict.
     *
     * `/v1/system/health` (not `/v1/health`) since server 0.5.168 (CIRISServer#390):
     * that endpoint is the node's own health enriched with the folded brain's
     * `cognitive_state`/`services` plus `agent.{folded,reachable}` — a strict
     * superset of `/v1/health` (`version` still arrives for the mismatch banner),
     * and the ONLY surface where a folded agent does not read as a bare node.
     * The re-vendor pointed this back at `/v1/health`, which cannot answer the
     * folded question at all, so every folded agent read as a bare node.
     * Still served natively by the NODE on :4243; callers must pass the NODE base
     * URL — the [baseUrl] default is kept only for clients already constructed
     * against the node.
     *
     * [withSession] false sends no session: the answer is the same without one but for the wording of the assistant's
     * warnings, and the connection screen asks addresses a person has just typed (CSD-084).
     */
    suspend fun getNodeHealth(nodeUrl: String = baseUrl, withSession: Boolean = true): NodeHealth {
        val method = "getNodeHealth"
        logDebug(method, "Probing node health at $nodeUrl/v1/system/health")

        val client = agentHttpClient {
            install(io.ktor.client.plugins.contentnegotiation.ContentNegotiation) { json(jsonConfig) }
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 10000
                connectTimeoutMillis = 5000
            }
        }

        return try {
            val response = client.get("$nodeUrl/v1/system/health") {
                if (withSession) authHeader()?.let { header("Authorization", it) }
            }

            if (!response.status.isSuccess()) {
                throw answered(response, "Node health failed: ${response.status}")
            }

            parseNodeHealth(response.bodyAsText())
        } finally {
            client.close()
        }
    }

    override suspend fun getTelemetry(): TelemetryResponse {
        val method = "getTelemetry"
        logDebug(method, "Fetching telemetry overview")

        return try {
            val response = telemetryApi.getTelemetryOverviewV1TelemetryOverviewGet(authHeader())
            logDebug(method, "Response: status=${response.status}")

            // Say the status. Without this a node's 404 surfaced as a body
            // decode failure, which a screen cannot tell from a broken agent.
            if (!response.success) {
                throw answered(response, "API error: HTTP ${response.status}")
            }

            // From the body itself: a member that was not sent stays null, never a 0.
            val data = ai.ciris.mobile.shared.models.parseTelemetryOverview(response.response.bodyAsText())

            logInfo(method, "Telemetry: uptime=${data.uptimeSeconds}s, state=${data.cognitiveState}, " +
                    "services=${data.healthyServices}/${data.totalServices}, " +
                    "cpu=${data.cpuPercent}%, memory=${data.memoryMb}MB")

            TelemetryResponse(
                data = TelemetryData(
                    agent_id = "",
                    uptime_seconds = data.uptimeSeconds,
                    cognitive_state = data.stateRead,
                    services_online = data.healthyServices,
                    services_total = data.totalServices,
                    services = emptyMap(),
                    cpu_percent = data.cpuPercent,
                    memory_mb = data.memoryMb,
                    disk_used_mb = data.diskUsedMb,
                    messages_processed_24h = data.messagesProcessed24h,
                    tasks_completed_24h = data.tasksCompleted24h,
                    errors_24h = data.errors24h,
                    tokens_24h = data.tokens24h
                )
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    // Authentication
    /**
     * The body of an answer to a sign-in. One this client cannot read is said without repeating it: the decoder's own
     * message holds a piece of what came, which is a session, and the message of a failure goes to the log.
     */
    private inline fun <T> readSession(read: () -> T): T = try {
        read()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        throw IllegalStateException("the answer to the sign-in could not be read: ${e::class.simpleName}")
    }

    override suspend fun login(username: String, password: String): AuthResponse {
        val method = "login"
        logInfo(method, "Signing in with a name and a password")

        return try {
            val request = SdkLoginRequest(username = username, password = password)
            val response = authApi.loginV1AuthLoginPost(request)
            logDebug(method, "Response: status=${response.status}")

            // STATUS BEFORE BODY (CIRISClient#70). A refusal carries
            // `{error, reason_id}`, not a LoginResponse, so binding it threw a
            // JsonConvertException and the person read "Token exchange failed"
            // while the node had said exactly what was wrong — e.g.
            // `auth.login.ambiguous_name`, which has a translation in every
            // bundle. Throw the refusal the node typed instead.
            if (!response.success) {
                val raw = runCatching { response.response.bodyAsText() }.getOrDefault("")
                throw nodeRefusal(method, response.response.status, raw)
            }

            val body = readSession { response.body() }
            logInfo(method, "Login successful: userId=${body.userId}, role=${body.role}")

            AuthResponse(
                access_token = body.accessToken,
                token_type = "bearer",
                user = UserInfo(
                    user_id = body.userId,
                    email = "",
                    name = null,
                    photo_url = null,
                    role = body.role.value
                )
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Who owns the node at [nodeUrl], as it says to somebody who is not signed in: `GET /v1/auth/owner-hint`. A node that
     * names nobody answers 200 with a null hint. Anything else (no answer, a refusal, a body this client cannot read) is
     * thrown: a node that said nothing has not said "nobody" (CSD-081 `hint`).
     */
    suspend fun readOwnerHint(nodeUrl: String? = null): ai.ciris.mobile.shared.auth.OwnerSaid {
        val method = "readOwnerHint"
        val hintUrl = nodeUrl ?: baseUrl
        val client = agentHttpClient {
            install(ContentNegotiation) {
                json(Json {
                    ignoreUnknownKeys = true
                    isLenient = true
                })
            }
        }
        try {
            val response: HttpResponse = client.get("$hintUrl/v1/auth/owner-hint")
            if (response.status.value !in 200..299) throw answered(response, "API error: HTTP ${response.status}")
            val hint = response.body<OwnerHintResponse>().owner_hint
            logInfo(method, if (hint == null) "the node names no owner" else "owner-hint: provider=${hint.oauth_provider} authType=${hint.auth_type}")
            return ai.ciris.mobile.shared.auth.OwnerSaid(hint)
        } finally {
            client.close()
        }
    }

    /** The owner's hint for a page that only needs it where there is one: null for nobody and for no answer alike. */
    override suspend fun getOwnerHint(nodeUrl: String?): OwnerHint? = try {
        readOwnerHint(nodeUrl).hint
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        logDebug("getOwnerHint", "no owner hint (${e::class.simpleName}: ${e.message?.take(60)})")
        null
    }

    override suspend fun googleAuth(idToken: String, userId: String?): AuthResponse {
        val method = "googleAuth"
        logInfo(method, "Attempting Google auth: userId=$userId, idToken=${maskToken(idToken)}")

        return try {
            val request = SdkNativeTokenRequest(
                idToken = idToken,
                provider = "google"
            )
            logDebug(method, "Calling nativeGoogleTokenExchangeV1AuthNativeGooglePost")

            val response = authApi.nativeGoogleTokenExchangeV1AuthNativeGooglePost(request)
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                // Typed: which refusal it was is in the reason id, and a sign-in the node could not check is none (CIRISClient#699).
                val said = answered(response, "Google auth failed: HTTP ${response.status}")
                logError(method, "Server returned ${response.status}: ${said.refusal.reasonId ?: "no reason id"} ${said.refusal.detail.orEmpty()}")
                throw said
            }

            // DECODE FAILURES MUST SAY WHAT CAME BACK (CIRISAgent#1056).
            //
            // A 2xx whose body does not match NativeTokenResponse used to escape
            // as ktor's own message:
            //
            //   NoTransformationFoundException: Expected response body of the type
            //   ai.ciris.api.models.NativeTokenResponse but was SourceByteReadChannel
            //
            // On Android that left the user staring at the Login screen after a
            // SUCCESSFUL Google sign-in, with nothing in the log naming the
            // endpoint, the status, the content type, or a single byte of what the
            // server actually sent. The `!response.success` branch above builds a
            // good diagnostic and is simply never reached in this case.
            val body = try {
                response.body()
            } catch (e: Exception) {
                val contentType = try {
                    response.response.headers["Content-Type"] ?: "(none)"
                } catch (_: Exception) { "(unreadable)" }
                // Whole: a held answer carries the provider's ID token and is long.
                val raw = try {
                    response.response.bodyAsText()
                } catch (_: Exception) { "(body unreadable)" }
                ai.ciris.mobile.shared.auth.heldInsteadOfSession(raw)?.let { throw it }
                // By its members and its length: its values are a session, a token and what somebody is called.
                val members = runCatching { jsonConfig.parseToJsonElement(raw).jsonObject.keys.joinToString() }.getOrDefault("no JSON object")
                logError(
                    method,
                    "Token exchange returned ${response.status} but the body could not be decoded as " +
                        "NativeTokenResponse. content-type=$contentType members=[$members] length=${raw.length}",
                )
                throw Exception(
                    "Token exchange returned ${response.status} with a body this client cannot read (content-type=$contentType)",
                )
            }
            logInfo(method, "Google auth successful: userId=${body.userId}, role=${body.role}")

            AuthResponse(
                access_token = body.accessToken,
                token_type = "bearer",
                user = UserInfo(
                    user_id = body.userId,
                    email = "",
                    name = null,
                    photo_url = null,
                    role = body.role
                )
            )
        } catch (e: Exception) {
            logException(method, e, "userId=$userId")
            throw e
        }
    }

    override suspend fun appleAuth(idToken: String, userId: String?): AuthResponse {
        val method = "appleAuth"
        logInfo(method, "Attempting Apple auth: userId=$userId, idToken=${maskToken(idToken)}")

        return try {
            // Use manual HTTP request since generated SDK doesn't include Apple auth endpoint
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                install(Logging) {
                    level = LogLevel.INFO
                }
            }

            val requestBody = mapOf(
                "id_token" to idToken,
                "provider" to "apple"
            )

            logDebug(method, "POST $baseUrl/v1/auth/native/apple")
            val response: HttpResponse = client.post("$baseUrl/v1/auth/native/apple") {
                contentType(ContentType.Application.Json)
                setBody(requestBody)
            }

            logDebug(method, "Response status: ${response.status}")

            if (response.status.value !in 200..299) {
                val errorBody = response.body<String>()
                logError(method, "Apple auth failed: ${response.status} - ${answerForLog(errorBody)}")
                throw answered(response, "Apple auth failed: ${response.status}")
            }

            val rawApple = response.body<String>()
            ai.ciris.mobile.shared.auth.heldInsteadOfSession(rawApple)?.let { throw it }
            val body: NativeTokenResponseBody = readSession {
                Json { ignoreUnknownKeys = true; isLenient = true }.decodeFromString(NativeTokenResponseBody.serializer(), rawApple)
            }
            logInfo(method, "Apple auth successful: userId=${body.userId}, role=${body.role}")

            client.close()

            AuthResponse(
                access_token = body.accessToken,
                token_type = "bearer",
                user = UserInfo(
                    user_id = body.userId,
                    email = body.email ?: "",
                    name = body.name,
                    photo_url = null,
                    role = body.role
                )
            )
        } catch (e: Exception) {
            logException(method, e, "userId=$userId")
            throw e
        }
    }

    @Serializable
    private data class NativeTokenResponseBody(
        @SerialName("access_token") val accessToken: String,
        @SerialName("token_type") val tokenType: String,
        @SerialName("expires_in") val expiresIn: Int,
        @SerialName("user_id") val userId: String,
        val role: String,
        val email: String? = null,
        val name: String? = null
    )

    override suspend fun nativeAuth(idToken: String, userId: String?, provider: String): AuthResponse {
        val method = "nativeAuth"
        logInfo(method, "Attempting native auth: provider=$provider, userId=$userId")

        return when (provider.lowercase()) {
            "google" -> googleAuth(idToken, userId)
            "apple" -> appleAuth(idToken, userId)
            else -> throw IllegalArgumentException("Unknown OAuth provider: $provider")
        }
    }

    override suspend fun logout() {
        val method = "logout"
        logInfo(method, "Logging out")

        try {
            authApi.logoutV1AuthLogoutPost(authHeader())
            logInfo(method, "Logout successful")
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    // Shutdown controls
    override suspend fun initiateShutdown() {
        val method = "initiateShutdown"
        logInfo(method, "Initiating graceful shutdown")

        try {
            val request = SdkShutdownRequest(
                reason = "User requested shutdown",
                confirm = true
            )
            val resp = systemApi.shutdownSystemV1SystemShutdownPost(request, authHeader())
            // The generated client returns a non-2xx instead of throwing; a refused
            // shutdown must not read as one that was taken.
            if (!resp.success) {
                throw NodeRefusal.fromBody(resp.status, runCatching { resp.response.bodyAsText() }.getOrDefault(""))
            }
            logInfo(method, "Shutdown initiated successfully")
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    override suspend fun emergencyShutdown() {
        val method = "emergencyShutdown"
        logWarn(method, "Initiating EMERGENCY shutdown")

        try {
            val request = SdkShutdownRequest(
                reason = "Emergency shutdown",
                confirm = true,
                force = true
            )
            val resp = systemApi.shutdownSystemV1SystemShutdownPost(request, authHeader())
            // The generated client returns a non-2xx instead of throwing; a refused
            // shutdown must not read as one that was taken.
            if (!resp.success) {
                throw NodeRefusal.fromBody(resp.status, runCatching { resp.response.bodyAsText() }.getOrDefault(""))
            }
            logInfo(method, "Emergency shutdown initiated successfully")
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    // Cognitive state transitions
    override suspend fun transitionCognitiveState(targetState: String, reason: String?): StateTransitionResult {
        val method = "transitionCognitiveState"
        logInfo(method, "Transitioning cognitive state to: $targetState, reason: $reason")

        return try {
            val request = SdkStateTransitionRequest(
                targetState = targetState,
                reason = reason
            )
            logDebug(method, "Created SdkStateTransitionRequest: targetState=$targetState, reason=$reason")

            val response = systemApi.transitionCognitiveStateV1SystemStateTransitionPost(request, authHeader())
            logDebug(method, "Response: status=${response.status}")

            // A 400 / 401 / 403 / 503 must reach the caller AS its status: decoding
            // the error body as a transition used to fail first, so the view
            // model's status branches could never fire (CSD-011).
            if (!response.success) {
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")

            logInfo(method, "Transition result: success=${data.success}, currentState=${data.currentState}, previousState=${data.previousState}, message=${data.message}")

            StateTransitionResult(
                success = data.success,
                message = data.message,
                currentState = data.currentState,
                previousState = data.previousState
            )
        } catch (e: Exception) {
            logException(method, e, "targetState=$targetState, reason=$reason")
            throw e
        }
    }

    // Setup wizard
    override suspend fun getSetupStatus(): SetupStatusResponse {
        val method = "getSetupStatus"
        logDebug(method, "Fetching setup status")

        return try {
            val response = setupApi.getSetupStatusV1SetupStatusGet()
            logDebug(method, "Response: status=${response.status}")
            if (!response.success) throw answered(response, "API error: HTTP ${response.status}")

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")

            logInfo(method, "Setup status: required=${data.setupRequired}, firstRun=${data.isFirstRun}, configExists=${data.configExists}")

            SetupStatusResponse(
                data = SetupStatusData(
                    setup_required = data.setupRequired,
                    has_env_file = data.configExists,
                    has_admin_user = !data.isFirstRun
                )
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Get available adapters for setup wizard.
     * Returns ALL adapters with their platform requirements.
     * Call filterAdaptersForPlatform() to filter based on current platform.
     */
    suspend fun getSetupAdapters(): List<CommunicationAdapter> {
        val method = "getSetupAdapters"
        logDebug(method, "Fetching setup adapters")

        return try {
            val response = setupApi.listAdaptersV1SetupAdaptersGet()
            logDebug(method, "Response: status=${response.status}")

            val body = response.body()
            val adapters = body.`data` ?: emptyList()

            logInfo(method, "Fetched ${adapters.size} adapters")

            adapters.map { adapter ->
                CommunicationAdapter(
                    id = adapter.id,
                    name = adapter.name,
                    description = adapter.description,
                    // Use backend's requires_config field (wizard-based adapters)
                    requires_config = adapter.requiresConfig ?: false,
                    config_fields = adapter.configFields ?: emptyList(),
                    requires_binaries = adapter.requiresBinaries ?: false,
                    required_binaries = adapter.requiredBinaries ?: emptyList(),
                    supported_platforms = adapter.supportedPlatforms ?: emptyList(),
                    requires_ciris_services = adapter.requiresCirisServices ?: false,
                    enabled_by_default = adapter.enabledByDefault ?: false,
                    platform_available = adapter.platformAvailable ?: true,
                    missing_binaries = adapter.missingBinaries ?: emptyList(),
                )
            }
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Get available agent templates from setup API.
     * V1.9.7: Added for Advanced Settings template selection.
     */
    suspend fun getSetupTemplates(): List<AgentTemplateInfo> {
        val method = "getSetupTemplates"
        logDebug(method, "Fetching setup templates")

        return try {
            val response = setupApi.listTemplatesV1SetupTemplatesGet()
            logDebug(method, "Response: status=${response.status}")

            val body = response.body()
            val templates = body.`data` ?: emptyList()

            logInfo(method, "Fetched ${templates.size} templates")

            templates.map { template ->
                AgentTemplateInfo(
                    id = template.id,
                    name = template.name,
                    description = template.description,
                    stewardship_tier = template.stewardshipTier,
                )
            }
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Get the exhaustive tool disclosure for the first-run wizard.
     * Calls GET /v1/setup/tool-disclosure (no auth required during setup).
     *
     * The server generates this from each tool service's own get_all_tool_info(),
     * so it always reflects what is actually registered. Used by the
     * OPTIONAL_FEATURES step to tell the operator what each adapter choice grants
     * and which tools no choice controls.
     *
     * Not part of the generated SDK surface, so this uses a direct request in the
     * same idiom as getAgentMode().
     */
    /**
     * The substrate's OWN consent copy for the wizard's federation screen —
     * `GET {apiBaseUrl}/v1/setup/consent-disclosure`, which serves
     * `ciris_server.consent_disclosure()` unedited.
     *
     * THROWS rather than returning a default. There is no honest fallback: the
     * screen exists to render the substrate's words, and inventing a substitute
     * is exactly the drift the export was written to prevent.
     */
    suspend fun getConsentDisclosure(): ai.ciris.mobile.shared.models.ConsentDisclosure {
        val method = "getConsentDisclosure"
        logDebug(method, "Fetching consent disclosure from $baseUrl/v1/setup/consent-disclosure")
        val client = agentHttpClient {
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 15000
                connectTimeoutMillis = 5000
            }
        }
        return try {
            val response = client.get("$baseUrl/v1/setup/consent-disclosure") {
                authHeader()?.let { header("Authorization", it) }
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "Consent disclosure fetch failed: ${response.status}")
            }
            val root = Json.parseToJsonElement(response.bodyAsText()).jsonObject
            val data = root["data"] ?: throw RuntimeException("Consent disclosure response has no data")
            val disclosure = Json { ignoreUnknownKeys = true }.decodeFromJsonElement(
                ai.ciris.mobile.shared.models.ConsentDisclosure.serializer(),
                data,
            )
            logInfo(
                method,
                "Fetched consent disclosure: ${disclosure.grants.size} grants, " +
                    "location max_resolution=${disclosure.location?.maxResolution}, " +
                    "locale=${disclosure.sourceLocale}",
            )
            disclosure
        } catch (e: Exception) {
            logException(method, e, "url=$baseUrl")
            throw e
        } finally {
            client.close()
        }
    }

    suspend fun getSetupToolDisclosure(): ToolDisclosureReport {
        val method = "getSetupToolDisclosure"
        logDebug(method, "Fetching tool disclosure from $baseUrl/v1/setup/tool-disclosure")
        val client = agentHttpClient {
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 30000
                connectTimeoutMillis = 5000
            }
        }
        return try {
            val response = client.get("$baseUrl/v1/setup/tool-disclosure") {
                authHeader()?.let { header("Authorization", it) }
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "Tool disclosure fetch failed: ${response.status}")
            }
            val root = Json.parseToJsonElement(response.bodyAsText()).jsonObject
            val data = root["data"] ?: throw RuntimeException("Tool disclosure response has no data")
            val decoder = Json { ignoreUnknownKeys = true }
            val report = decoder.decodeFromJsonElement(
                ToolDisclosureReport.serializer(),
                data
            )
            logInfo(method, "Fetched disclosure: ${report.total_tools} tools across " +
                "${report.adapters.size} adapters + ${report.always_on.size} always-on groups")
            report
        } catch (e: Exception) {
            logException(method, e, "url=$baseUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Validate LLM configuration by testing the connection.
     * Calls POST /v1/setup/validate-llm
     *
     * @param provider Provider ID (openai, anthropic, local, other)
     * @param apiKey API key for the provider
     * @param baseUrl Optional base URL for custom endpoints
     * @param model Optional model name to test
     * @return LlmValidationResult with success/failure status and message
     */
    suspend fun validateLlmConfiguration(
        provider: String,
        apiKey: String,
        baseUrl: String? = null,
        model: String? = null
    ): LlmValidationResult {
        val method = "validateLlmConfiguration"
        logInfo(method, "Validating LLM config: provider=$provider, address=${if (baseUrl == null) "default" else "given"}, model=${model ?: "default"}")

        // A raw request, as listModels makes: the generated model has no `reason`, `detail` or `host` (CIRISClient#600),
        // and dropping them would read every refusal as a general one. Unknown members are ignored.
        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                outlastTheProvider()
            }
            val response = try {
                client.post("${this.baseUrl}/v1/setup/validate-llm") {
                    authHeader()?.let { header("Authorization", it) }
                    contentType(io.ktor.http.ContentType.Application.Json)
                    setBody(mapOf("provider" to provider, "api_key" to apiKey, "base_url" to baseUrl, "model" to model))
                }
            } finally {
                client.close()
            }
            logDebug(method, "Response: status=${response.status}")
            if (response.status.value !in 200..299) {
                // Not an answer about the provider: the agent did not take the check.
                return LlmValidationResult(valid = false, message = "HTTP ${response.status.value}", answered = false)
            }
            val data = response.body<ValidateLlmApiResponse>().data
                ?: return LlmValidationResult(valid = false, message = "empty response body", answered = false)
            logInfo(method, "Validation result: valid=${data.valid}, reason=${data.reason ?: "<none>"}")
            LlmValidationResult(
                valid = data.valid,
                message = data.message.orEmpty(),
                error = data.error,
                reason = data.reason,
                detail = data.detail,
                host = data.host,
                boundS = data.boundS,
                waitedS = data.waitedS,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logException(method, e)
            LlmValidationResult(
                valid = false,
                message = "Connection failed",
                error = e.message ?: "Unknown error",
                answered = false,
            )
        }
    }

    @Serializable
    private data class ValidateLlmApiResponse(val data: ValidateLlmData? = null)

    @Serializable
    private data class ValidateLlmData(
        val valid: Boolean = false,
        val message: String? = null,
        val error: String? = null,
        val reason: String? = null,
        val detail: String? = null,
        val host: String? = null,
        @SerialName("bound_s") val boundS: Int? = null,
        @SerialName("waited_s") val waitedS: Int? = null,
    )

    /**
     * List available models from a provider's live API.
     * Calls POST /v1/setup/list-models
     *
     * @param provider Provider ID (openai, anthropic, local, other)
     * @param apiKey API key for the provider
     * @param baseUrl Optional base URL for custom endpoints
     * @return [ModelListResult] — the models AND whether they came from the
     *         provider ("live") or from cached static data ("static"). Callers
     *         must not present a static list as the provider's catalogue.
     */
    suspend fun listModels(
        provider: String,
        apiKey: String,
        baseUrl: String? = null
    ): ModelListResult {
        val method = "listModels"
        logInfo(method, "Listing models: provider=$provider, address=${if (baseUrl == null) "default" else "given"}")

        return try {
            // Use manual HTTP request to ensure auth header is sent
            // (generated SDK has requiresAuthentication=false for this endpoint)
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                outlastTheProvider()
            }

            val requestBody = mapOf(
                "provider" to provider,
                "api_key" to apiKey,
                "base_url" to baseUrl
            )

            val response = client.post("${this.baseUrl}/v1/setup/list-models") {
                authHeader()?.let { header("Authorization", it) }
                contentType(io.ktor.http.ContentType.Application.Json)
                setBody(requestBody)
            }

            logDebug(method, "Response: status=${response.status}")
            client.close()

            if (response.status.value !in 200..299) {
                logError(method, "API returned error status: ${response.status}")
                return ModelListResult(emptyList(), "error", "HTTP ${response.status}", cause = answered(response, "API error: HTTP ${response.status.value}"))
            }

            val body = response.body<ListModelsApiResponse>()
            val data = body.data
                ?: return ModelListResult(emptyList(), "error", "empty response body")

            val models = data.models?.map { model ->
                ModelInfo(
                    id = model.id ?: "",
                    displayName = model.displayName ?: model.id ?: "Unknown",
                    cirisCompatible = model.cirisCompatible ?: false,
                    cirisRecommended = model.cirisRecommended ?: false,
                    contextWindow = model.contextWindow
                )
            } ?: emptyList()

            val source = data.source ?: "unknown"
            if (source != "live") {
                // Say WHY, at WARN. This was an INFO line that reported the
                // source and swallowed the reason, so the one signal that the
                // list was not the provider's went unnoticed in both the log
                // and the UI. The kind of failure only: what the provider said of a key can quote the key.
                val kind = Regex("^Live query failed: ([\\w ]+)[.:]").find(data.error.orEmpty())?.groupValues?.get(1)
                logWarn(method, "Models are NOT live (source=$source): ${kind ?: "a reason of ${data.error?.length ?: 0} characters"}")
            } else {
                logInfo(method, "Listed ${models.size} models from live")
            }
            ModelListResult(models, source, data.error)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logException(method, e)
            ModelListResult(emptyList(), "error", e.message ?: e::class.simpleName, cause = e)
        }
    }

    /**
     * What `listModels` returned AND where it came from.
     *
     * CIRISAgent#1062. This used to be a bare `List<ModelInfo>`, so a live list
     * and a cached static fallback were the same value. All three call sites —
     * the setup wizard, LLM settings, and the settings view-model — then
     * auto-selected "the best model" out of whichever they got. A user who set
     * up Groq while the live query was failing picked from OpenAI-flavoured
     * cached data, and nothing on screen said the list was not his provider's.
     *
     * `source` is "live" or "static"; `error` is the reason the live query
     * failed, which the server has always sent and we always discarded. It can
     * quote the key that was asked about, so it is not for a log or a screen.
     * `source` is "error" when the AI assistant itself was not answered, and
     * `cause` is then what was thrown for that.
     */
    data class ModelListResult(
        val models: List<ModelInfo>,
        val source: String,
        val error: String? = null,
        val cause: Throwable? = null,
    ) {
        /** True only when this list actually came from the provider. */
        val isLive: Boolean get() = source == "live"
    }

    /**
     * Response wrapper for /v1/setup/list-models endpoint
     */
    @Serializable
    private data class ListModelsApiResponse(
        val status: String? = null,
        val data: ListModelsData? = null
    )

    @Serializable
    private data class ListModelsData(
        val source: String? = null,
        val models: List<LiveModelInfo>? = null,
        // The server ALREADY sends this on a static fallback ("Live query failed:
        // <cause>. Showing cached model data.") and we were dropping it on the
        // floor, which is why a stale list was indistinguishable from a live one.
        val error: String? = null
    )

    @Serializable
    private data class LiveModelInfo(
        val id: String? = null,
        @SerialName("display_name") val displayName: String? = null,
        @SerialName("ciris_compatible") val cirisCompatible: Boolean? = null,
        @SerialName("ciris_recommended") val cirisRecommended: Boolean? = null,
        @SerialName("context_window") val contextWindow: Int? = null
    )

    /**
     * Discover local LLM inference servers on the network.
     * Uses hostname probing and port scanning to find servers like:
     * - Ollama (port 11434)
     * - llama.cpp (port 8080)
     * - vLLM (port 8000)
     * - LM Studio (port 1234)
     *
     * @param timeoutSeconds Total timeout for discovery (default 5.0)
     * @param includeLocalhost Whether to probe localhost ports (default true)
     * @return List of discovered servers with their available models; empty only when the search answered with none
     * @throws AnsweredError for a non-2xx; a search that threw is a 200 with `error`, and throws here as well
     */
    suspend fun discoverLocalLlmServers(
        timeoutSeconds: Float = 12.0f,
        includeLocalhost: Boolean = true
    ): List<DiscoveredLlmServer> {
        val method = "discoverLocalLlmServers"
        logInfo(method, "Discovering local LLM servers (timeout=${timeoutSeconds}s, localhost=$includeLocalhost)")

        return try {
            // Use longer HTTP timeout since discovery involves mDNS + HTTP probes
            val httpTimeoutMs = ((timeoutSeconds + 8) * 1000).toLong()
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = httpTimeoutMs
                    socketTimeoutMillis = httpTimeoutMs
                    connectTimeoutMillis = 5000
                }
            }

            val response = client.post("${this.baseUrl}/v1/setup/discover-local-llm") {
                authHeader()?.let { header("Authorization", it) }
                contentType(io.ktor.http.ContentType.Application.Json)
                setBody(DiscoverLlmRequest(timeoutSeconds, includeLocalhost))
            }

            logDebug(method, "Response: status=${response.status}")
            client.close()

            if (response.status.value !in 200..299) {
                logError(method, "API returned error status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status.value}")
            }

            val body = response.body<DiscoverLlmApiResponse>()
            val data = body.data ?: throw RuntimeException("API returned null data")
            if (!data.error.isNullOrBlank()) throw RuntimeException("The search failed: ${data.error}")

            val servers = data.servers?.map { server ->
                DiscoveredLlmServer(
                    id = server.id ?: "",
                    label = server.label ?: server.url ?: "Unknown",
                    url = server.url ?: "",
                    serverType = server.serverType ?: "unknown",
                    modelCount = server.modelCount ?: 0,
                    models = server.models ?: emptyList()
                )
            } ?: emptyList()

            logInfo(method, "Discovered ${servers.size} servers via ${data.discoveryMethods?.joinToString() ?: "unknown"}")
            servers
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Response wrapper for /v1/setup/discover-local-llm endpoint
     */
    @Serializable
    private data class DiscoverLlmRequest(
        @SerialName("timeout_seconds") val timeoutSeconds: Float,
        @SerialName("include_localhost") val includeLocalhost: Boolean
    )

    @Serializable
    private data class DiscoverLlmApiResponse(
        val status: String? = null,
        val data: DiscoverLlmData? = null,
        val metadata: JsonObject? = null  // SuccessResponse wrapper metadata
    )

    @Serializable
    private data class DiscoverLlmData(
        val servers: List<DiscoveredLlmServerApi>? = null,
        @SerialName("total_count") val totalCount: Int? = null,
        @SerialName("discovery_methods") val discoveryMethods: List<String>? = null,
        val error: String? = null
    )

    @Serializable
    private data class DiscoveredLlmServerApi(
        val id: String? = null,
        val label: String? = null,
        val url: String? = null,
        @SerialName("server_type") val serverType: String? = null,
        @SerialName("model_count") val modelCount: Int? = null,
        val models: List<String>? = null,
        val metadata: JsonObject? = null  // Server metadata (hostname, ip, port, source)
    )

    /**
     * Start a local LLM inference server (llama.cpp or Ollama).
     *
     * Used when the device is capable of local inference but no server is
     * currently running. This starts the server in the background with a
     * keepalive. After starting, call discoverLocalLlmServers() to find it.
     *
     * @param serverType Server to start: "llama_cpp" or "ollama"
     * @param model Model to load: "gemma-4-e2b" or "gemma-4-e4b"
     * @param port Port for the server (default 8080)
     * @param confirmDownload If true, confirms model download if needed
     * @return StartLocalServerResult with success status and server info
     */
    suspend fun startLocalLlmServer(
        serverType: String = "llama_cpp",
        model: String = "gemma-4-e2b",
        port: Int = 8080,
        confirmDownload: Boolean = false
    ): StartLocalServerResult {
        val method = "startLocalLlmServer"
        logInfo(method, "Starting local LLM server (type=$serverType, model=$model, port=$port, confirmDownload=$confirmDownload)")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 120_000  // Starting server can take time
                    connectTimeoutMillis = 10_000
                }
            }

            val response = client.post("${this.baseUrl}/v1/setup/start-local-server") {
                authHeader()?.let { header("Authorization", it) }
                contentType(io.ktor.http.ContentType.Application.Json)
                setBody(StartLocalServerRequest(serverType, model, port, confirmDownload))
            }

            logDebug(method, "Response: status=${response.status}")
            client.close()

            if (response.status.value !in 200..299) {
                logError(method, "API returned error status: ${response.status}")
                return StartLocalServerResult(
                    success = false,
                    message = "Server returned error: ${response.status}"
                )
            }

            val body = response.body<StartLocalServerApiResponse>()
            val data = body.data ?: return StartLocalServerResult(
                success = false,
                message = "Invalid response from server"
            )

            val result = StartLocalServerResult(
                success = data.success ?: false,
                serverUrl = data.serverUrl,
                serverType = data.serverType ?: serverType,
                model = data.model ?: model,
                pid = data.pid,
                message = data.message ?: "Unknown status",
                estimatedReadySeconds = data.estimatedReadySeconds ?: 60,
                requiresDownload = data.requiresDownload ?: false,
                downloadSize = data.downloadSize
            )

            logInfo(method, "Start server result: success=${result.success}, message=${result.message}")
            result
        } catch (e: Exception) {
            logException(method, e)
            StartLocalServerResult(
                success = false,
                message = "Failed to start server: ${e.message ?: "Unknown error"}"
            )
        }
    }

    /**
     * Request for starting a local LLM server
     */
    @Serializable
    private data class StartLocalServerRequest(
        @SerialName("server_type") val serverType: String,
        val model: String,
        val port: Int,
        @SerialName("confirm_download") val confirmDownload: Boolean = false
    )

    @Serializable
    private data class StartLocalServerApiResponse(
        val status: String? = null,
        val data: StartLocalServerData? = null,
        val metadata: JsonObject? = null
    )

    @Serializable
    private data class StartLocalServerData(
        val success: Boolean? = null,
        @SerialName("server_url") val serverUrl: String? = null,
        @SerialName("server_type") val serverType: String? = null,
        val model: String? = null,
        val pid: Int? = null,
        val message: String? = null,
        @SerialName("estimated_ready_seconds") val estimatedReadySeconds: Int? = null,
        @SerialName("requires_download") val requiresDownload: Boolean? = null,
        @SerialName("download_size") val downloadSize: String? = null
    )

    /**
     * Get CIRISVerify status for Trust and Security display.
     * V2.0: CIRISVerify is REQUIRED for CIRIS 2.0+ agents.
     *
     * Returns the status of CIRISVerify including:
     * - Whether the library is loaded (REQUIRED for CIRIS 2.0+)
     * - Hardware security type (TPM, Secure Enclave, Software)
     * - Key status (none, ephemeral, portal_pending, portal_active)
     * - Attestation status
     */
    suspend fun getVerifyStatus(
        playIntegrityToken: String? = null,
        playIntegrityNonce: String? = null,
        refresh: Boolean = false
    ): VerifyStatusResponse {
        val method = "getVerifyStatus"
        // NODE mode: the ciris-server fabric node serves a read-only
        // `GET /v1/system/verify-status` (src/health.rs verify_status_router) —
        // CIRISVerify is part of the node substrate, so it reports loaded +
        // the node's derived federation key_id + custody class + attestation
        // checks. (The agent path below uses /v1/auth/attestation, which on a
        // bare node is a POST-only EMIT route and 405s on a GET.)
        logDebug(method, "Fetching CIRISVerify status (node=${isNodeMode()}, hasPlayIntegrity=${playIntegrityToken != null})")

        // Uses cached attestation from auth service - should be fast
        // Full attestation with Play Integrity may take longer
        val timeoutMs = 30000L
        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = timeoutMs
                connectTimeoutMillis = 10000
                socketTimeoutMillis = timeoutMs
            }
        }

        return try {
            // Use auth/attestation endpoint for cached attestation (fast, no network calls)
            // Falls back to setup/verify-status only during first-run setup with Play Integrity
            var deviceAnswer = false
            val response = if (playIntegrityToken != null && playIntegrityNonce != null) {
                // Full attestation with Play Integrity - use setup endpoint (first-run only)
                client.get("$baseUrl/v1/setup/verify-status?mode=full&play_integrity_token=$playIntegrityToken&play_integrity_nonce=$playIntegrityNonce")
            } else {
                // WHOSE ANSWER (CIRISAgent run on the owner's phone, 3.0.13: trust 1 of 5 where 3.0.11 read 4). Every
                // route goes to the node since 0.6.16, and the node answers `/v1/system/verify-status` ITSELF, with
                // `max_level: 2` and `level_pending: false` as literals: the app read "level=2/5, pending=false", the
                // device check (Play Integrity, App Attest) was never asked, and the assistant, which said level 1
                // pending that check, waited for it for good. The node cannot forward that path (the assistant's
                // handler asks the node for it: a loop), so the assistant serves the merged answer at
                // `/v1/agent/verify-status` too, same shape, which the node passes through (CIRISAgent 3.1).
                // With an AI assistant (the probed mode, never a version string) that is the read; node-only keeps
                // the node's own. An assistant before 3.1 answers 404 there: the node's answer, as before, and the
                // new path is not asked again until the mode or the address changes. `refresh` rides on both.
                val q = if (refresh) "?refresh=true" else ""
                val system = "$baseUrl/v1/system/verify-status$q"
                // This device speaking for itself: its answer carries no level of the AI assistant's (CSD-052).
                suspend fun askDevice() = client.get(system).also { deviceAnswer = true }
                if (isNodeMode() || agentVerifyStatusAbsent) askDevice()
                else {
                    val fromAssistant = client.get("$baseUrl$AGENT_VERIFY_STATUS_PATH$q")
                    when {
                        fromAssistant.status == HttpStatusCode.NotFound -> {
                            agentVerifyStatusAbsent = true
                            logInfo(method, "$AGENT_VERIFY_STATUS_PATH: 404 (an assistant before 3.1); reading the node's $SYSTEM_VERIFY_STATUS_PATH")
                            askDevice()
                        }
                        // Not probed yet: whether an assistant is here is not known, so a refusal is not taken as its answer.
                        clientMode == null && fromAssistant.status != HttpStatusCode.OK -> askDevice()
                        else -> fromAssistant
                    }
                }
            }

            if (response.status != HttpStatusCode.OK) {
                val errorDetail = try {
                    val errBody = response.body<JsonObject>()
                    (errBody["detail"] as? JsonPrimitive)?.content
                } catch (_: Exception) { null }
                throw Exception(errorDetail ?: "Verify status failed: HTTP ${response.status}")
            }

            val body = response.body<JsonObject>()
            val data = body["data"] as? JsonObject
                ?: throw Exception("Invalid response format")

            // DEBUG: Log raw API response fields (debug level to reduce spam)
            logDebug(method, "=== RAW API RESPONSE DEBUG ===")
            logDebug(method, "files_checked=${data["files_checked"]}")
            logDebug(method, "files_passed=${data["files_passed"]}")
            logDebug(method, "per_file_results keys=${(data["per_file_results"] as? JsonObject)?.keys?.size ?: 0}")
            logDebug(method, "python_modules_checked=${data["python_modules_checked"]}")
            logDebug(method, "python_modules_passed=${data["python_modules_passed"]}")
            logDebug(method, "module_integrity_ok=${data["module_integrity_ok"]}")
            logDebug(method, "module_integrity_summary=${data["module_integrity_summary"]}")
            logDebug(method, "cross_validated_files count=${(data["cross_validated_files"] as? kotlinx.serialization.json.JsonArray)?.size ?: 0}")
            logDebug(method, "filesystem_verified_files count=${(data["filesystem_verified_files"] as? kotlinx.serialization.json.JsonArray)?.size ?: 0}")
            logDebug(method, "agent_verified_files count=${(data["agent_verified_files"] as? kotlinx.serialization.json.JsonArray)?.size ?: 0}")
            logDebug(method, "=== END RAW API RESPONSE DEBUG ===")

            val loaded = (data["loaded"] as? JsonPrimitive)?.content?.toBoolean() ?: false
            val verifyStatus = VerifyStatusResponse(
                loaded = loaded,
                version = (data["version"] as? JsonPrimitive)?.content,
                verifyVersion = (data["verify_version"] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content,
                manifest = ai.ciris.mobile.shared.viewmodels.SoftwareManifest.parse(data["manifest"]),
                agentManifest = ai.ciris.mobile.shared.viewmodels.SoftwareManifest.parse(data["agent_manifest"]),
                deviceAnswer = deviceAnswer,
                agentVersion = (data["agent_version"] as? JsonPrimitive)?.content,
                hardwareType = (data["hardware_type"] as? JsonPrimitive)?.content,
                keyStatus = (data["key_status"] as? JsonPrimitive)?.content ?: "none",
                keyId = (data["key_id"] as? JsonPrimitive)?.content,
                attestationStatus = (data["attestation_status"] as? JsonPrimitive)?.content ?: "not_attempted",
                error = (data["error"] as? JsonPrimitive)?.content,
                diagnosticInfo = (data["diagnostic_info"] as? JsonPrimitive)?.content,
                disclaimer = (data["disclaimer"] as? JsonPrimitive)?.content
                    ?: "CIRISVerify provides cryptographic attestation of agent identity.",
                // Attestation level checks: a check the answer does not carry stays null (not reported, never failed)
                dnsUsOk = (data["dns_us_ok"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull(),
                dnsEuOk = (data["dns_eu_ok"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull(),
                httpsUsOk = (data["https_us_ok"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull(),
                httpsEuOk = (data["https_eu_ok"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull(),
                binaryOk = (data["binary_ok"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull(),
                fileIntegrityOk = (data["file_integrity_ok"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull(),
                registryOk = (data["registry_ok"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull(),
                auditOk = (data["audit_ok"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull(),
                envOk = (data["env_ok"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull(),
                playIntegrityOk = (data["play_integrity_ok"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull(),
                playIntegrityVerdict = (data["play_integrity_verdict"] as? JsonPrimitive)?.content,
                maxLevel = (data["max_level"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0,
                levelPending = (data["level_pending"] as? JsonPrimitive)?.content?.toBoolean() ?: false,
                // New detailed fields
                attestationMode = (data["attestation_mode"] as? JsonPrimitive)?.content ?: "partial",
                platformOs = (data["platform_os"] as? JsonPrimitive)?.content,
                platformArch = (data["platform_arch"] as? JsonPrimitive)?.content,
                totalFiles = (data["total_files"] as? JsonPrimitive)?.content?.toIntOrNull(),
                filesChecked = (data["files_checked"] as? JsonPrimitive)?.content?.toIntOrNull(),
                filesPassed = (data["files_passed"] as? JsonPrimitive)?.content?.toIntOrNull(),
                filesFailed = (data["files_failed"] as? JsonPrimitive)?.content?.toIntOrNull(),
                integrityFailureReason = (data["integrity_failure_reason"] as? JsonPrimitive)?.content,
                // Parse checks map (for detailed view)
                checks = parseChecks(data["checks"] as? JsonObject),
                // Keep details as raw JsonElement map for flexibility
                details = (data["details"] as? JsonObject)?.mapValues { it.value },
                // === v0.7.0 Fields - Enhanced verification details ===
                ed25519Fingerprint = (data["ed25519_fingerprint"] as? JsonPrimitive)?.content,
                keyStorageMode = (data["key_storage_mode"] as? JsonPrimitive)?.content,
                hardwareBacked = (data["hardware_backed"] as? JsonPrimitive)?.content?.toBoolean() ?: false,
                targetTriple = (data["target_triple"] as? JsonPrimitive)?.content,
                binarySelfCheck = (data["binary_self_check"] as? JsonPrimitive)?.content,
                binaryHash = (data["binary_hash"] as? JsonPrimitive)?.content,
                expectedBinaryHash = (data["expected_binary_hash"] as? JsonPrimitive)?.content,
                functionSelfCheck = (data["function_self_check"] as? JsonPrimitive)?.content,
                functionsChecked = (data["functions_checked"] as? JsonPrimitive)?.content?.toIntOrNull(),
                functionsPassed = (data["functions_passed"] as? JsonPrimitive)?.content?.toIntOrNull(),
                registryKeyStatus = (data["registry_key_status"] as? JsonPrimitive)?.content,
                // v0.8.1: Python integrity fields
                pythonIntegrityOk = (data["python_integrity_ok"] as? JsonPrimitive)?.content?.toBoolean() ?: false,
                pythonModulesChecked = (data["python_modules_checked"] as? JsonPrimitive)?.content?.toIntOrNull(),
                pythonModulesPassed = (data["python_modules_passed"] as? JsonPrimitive)?.content?.toIntOrNull(),
                pythonModulesFailed = (data["python_modules_failed"] as? JsonPrimitive)?.content?.toIntOrNull(),
                pythonFailedModules = (data["python_failed_modules"] as? JsonObject)?.keys?.toList(),
                pythonTotalHash = (data["python_total_hash"] as? JsonPrimitive)?.content,
                pythonHashValid = (data["python_hash_valid"] as? JsonPrimitive)?.content?.toBoolean() ?: false,
                // v0.8.4: Detail lists for UI
                filesMissingCount = (data["files_missing_count"] as? JsonPrimitive)?.content?.toIntOrNull(),
                filesMissingList = (data["files_missing_list"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content },
                filesFailedList = (data["files_failed_list"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content },
                filesUnexpectedList = (data["files_unexpected_list"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content },
                functionsFailedList = (data["functions_failed_list"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content },
                // v0.8.6: Mobile exclusion tracking (discord, reddit, cli, etc.)
                mobileExcludedCount = (data["mobile_excluded_count"] as? JsonPrimitive)?.content?.toIntOrNull(),
                mobileExcludedList = (data["mobile_excluded_list"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content },
                // v0.8.6+: Per-file results for deconflicted integrity display
                perFileResults = (data["per_file_results"] as? JsonObject)?.let { obj ->
                    obj.entries.associate { (k, v) -> k to ((v as? JsonPrimitive)?.content ?: "unknown") }
                },
                // v0.8.5: Registry sources agreement
                sourcesAgreeing = (data["sources_agreeing"] as? JsonPrimitive)?.content?.toIntOrNull(),
                sources = (data["sources"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { el ->
                    val o = el as? JsonObject ?: return@mapNotNull null
                    val endpoint = (o["endpoint"] as? JsonPrimitive)?.content ?: return@mapNotNull null
                    ai.ciris.mobile.shared.viewmodels.VerifySource(
                        endpoint = endpoint,
                        reachable = (o["reachable"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false,
                        verified = (o["verified"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false,
                        bundleFingerprint = (o["bundle_fingerprint"] as? JsonPrimitive)?.takeIf { it.isString }?.content,
                        error = (o["error"] as? JsonPrimitive)?.takeIf { it.isString }?.content,
                    )
                } ?: emptyList(),
                sourceValidationStatus = (data["source_validation_status"] as? JsonPrimitive)?.takeIf { it.isString }?.content,
                // Attestation proof hardware type (nested in attestation_proof object)
                attestationProofHardwareType = (data["attestation_proof"] as? JsonObject)?.let {
                    (it["hardware_type"] as? JsonPrimitive)?.content
                },
                // v0.9.7: Cache timestamp
                cachedAt = (data["cached_at"] as? JsonPrimitive)?.content,
                // v0.9.7: Unified module integrity (cross-validation)
                moduleIntegrityOk = (data["module_integrity_ok"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull(),
                moduleIntegritySummary = (data["module_integrity_summary"] as? JsonObject)?.let { obj ->
                    obj.entries.associate { (k, v) -> k to ((v as? JsonPrimitive)?.content?.toIntOrNull() ?: 0) }
                },
                crossValidatedFiles = (data["cross_validated_files"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content },
                filesystemVerifiedFiles = (data["filesystem_verified_files"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content },
                agentVerifiedFiles = (data["agent_verified_files"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content },
                diskAgentMismatch = (data["disk_agent_mismatch"] as? JsonObject)?.let { obj ->
                    obj.entries.associate { (k, v) -> k to v }
                },
                registryMismatchFiles = (data["registry_mismatch_files"] as? JsonObject)?.let { obj ->
                    obj.entries.associate { (k, v) -> k to v }
                }
            )

            logDebug(method, "Verify status: loaded=$loaded, keyStatus=${verifyStatus.keyStatus}, maxLevel=${verifyStatus.maxLevel}, levelPending=${verifyStatus.levelPending}, hwType=${verifyStatus.attestationProofHardwareType ?: verifyStatus.hardwareType}, sourcesAgreeing=${verifyStatus.sourcesAgreeing}/3, playOk=${verifyStatus.playIntegrityOk}")

            // DEBUG: Log parsed values (debug level to reduce spam)
            logDebug(method, "=== PARSED VALUES DEBUG ===")
            logDebug(method, "filesChecked=${verifyStatus.filesChecked}, filesPassed=${verifyStatus.filesPassed}")
            logDebug(method, "perFileResults count=${verifyStatus.perFileResults?.size ?: 0}")
            logDebug(method, "pythonModulesChecked=${verifyStatus.pythonModulesChecked}, pythonModulesPassed=${verifyStatus.pythonModulesPassed}")
            logDebug(method, "moduleIntegrityOk=${verifyStatus.moduleIntegrityOk}")
            logDebug(method, "moduleIntegritySummary=${verifyStatus.moduleIntegritySummary}")
            logDebug(method, "crossValidatedFiles count=${verifyStatus.crossValidatedFiles?.size ?: 0}")
            logDebug(method, "filesystemVerifiedFiles count=${verifyStatus.filesystemVerifiedFiles?.size ?: 0}")
            logDebug(method, "agentVerifiedFiles count=${verifyStatus.agentVerifiedFiles?.size ?: 0}")
            logDebug(method, "=== END PARSED VALUES DEBUG ===")

            verifyStatus
        } catch (e: Exception) {
            logException(method, e)
            // Return a default "not loaded" response on error
            VerifyStatusResponse(
                loaded = false,
                error = e.message ?: "Failed to fetch verify status"
            )
        } finally {
            client.close()
        }
    }

    // ========== Connect to Node (Device Auth Flow) ==========
    //
    // The three device-auth endpoints (connect-node, connect-node/status,
    // reset-device-auth) are served natively by the LOCAL NODE substrate
    // (ciris-server, :4243) — same paths, same .device_auth_session.json
    // semantics. Only download-package stays on the brain (:8080).

    /**
     * Initiate device auth with a CIRISNode.
     * Calls POST /v1/setup/connect-node on the local node (:4243).
     */
    suspend fun connectToNode(nodeUrl: String): ConnectNodeResult {
        val method = "connectToNode"
        logInfo(method, "Initiating device auth for node: $nodeUrl")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 30000
                connectTimeoutMillis = 15000
            }
        }

        return try {
            val response = client.post("$LOCAL_NODE_URL/v1/setup/connect-node") {
                contentType(ContentType.Application.Json)
                setBody(mapOf("node_url" to nodeUrl))
            }

            val bodyText = response.bodyAsText()
            val root = runCatching { Json.parseToJsonElement(bodyText).jsonObject }.getOrNull()
            if (response.status != HttpStatusCode.OK) {
                // The node refuses with {"error": …} (device_auth.rs:94); the agent with {"detail": …}.
                throw DeviceAuthRefused(DeviceAuthWire.refusalReason(root) ?: "Connect-node failed: HTTP ${response.status}")
            }
            DeviceAuthWire.parseConnect(root ?: throw DeviceAuthRefused("Invalid response format"), nodeUrl)
        } catch (e: Exception) {
            logException(method, e)
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Poll device auth status.
     * Calls GET /v1/setup/connect-node/status on the local node (:4243).
     */
    suspend fun pollNodeAuthStatus(deviceCode: String, portalUrl: String): NodeAuthPollResult {
        val method = "pollNodeAuthStatus"
        logInfo(method, "========== POLL START ==========")
        logInfo(method, "deviceCode: ${deviceCode.length} chars")
        logInfo(method, "portalUrl: $portalUrl")
        val fullUrl = "$LOCAL_NODE_URL/v1/setup/connect-node/status"
        logInfo(method, "Full URL: $fullUrl")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 15000
                connectTimeoutMillis = 10000
            }
        }

        return try {
            logInfo(method, "Making HTTP GET request...")
            val response = client.get(fullUrl) {
                parameter("device_code", deviceCode)
                parameter("portal_url", portalUrl)
            }
            logInfo(method, "HTTP response received: status=${response.status}")

            val bodyText = response.bodyAsText()
            val root = runCatching { Json.parseToJsonElement(bodyText).jsonObject }.getOrNull()
            if (response.status != HttpStatusCode.OK) {
                // The node answered: terminal. A transport failure below is
                // not, and the waiting poll retries it (SetupViewModel).
                throw DeviceAuthRefused(DeviceAuthWire.refusalReason(root) ?: "Poll failed: HTTP ${response.status}")
            }
            // The answer itself is never logged: a completed poll carries what the device is given.
            logInfo(method, "Response body: ${bodyText.length} chars")
            val result = DeviceAuthWire.parsePoll(root ?: throw DeviceAuthRefused("Invalid response format"))
            logInfo(method, "Parsed response: status=${result.status}, template=${result.template}, error=${result.error}")
            logInfo(method, "========== POLL END (returning result) ==========")
            result
        } catch (e: Exception) {
            logException(method, e)
            logInfo(method, "========== POLL END (exception: ${e.message}) ==========")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Reset device auth session on server.
     * Calls POST /v1/setup/reset-device-auth on the local node (:4243).
     * Used when user backs out of NODE_AUTH flow to clear stale node state.
     */
    suspend fun resetDeviceAuthOnServer(): Boolean {
        val method = "resetDeviceAuthOnServer"
        logDebug(method, "Resetting device auth session on server")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 5000
                connectTimeoutMillis = 3000
            }
        }

        return try {
            val response = client.post("$LOCAL_NODE_URL/v1/setup/reset-device-auth") {
                contentType(ContentType.Application.Json)
                setBody("{}")
            }

            val success = response.status == HttpStatusCode.OK
            if (success) {
                logInfo(method, "Device auth session reset successfully")
            } else {
                logWarn(method, "Device auth reset returned HTTP ${response.status}")
            }
            success
        } catch (e: Exception) {
            // Non-fatal - log but don't throw since this is cleanup
            logWarn(method, "Failed to reset device auth on server: ${e.message}")
            false
        } finally {
            client.close()
        }
    }

    override suspend fun completeSetup(request: CompleteSetupRequest): SetupCompletionResult {
        val method = "completeSetup"
        logInfo(method, "Completing setup: provider=${request.llm_provider}, template=${request.template_id}")

        return try {
            // OUR MODEL IS THE WIRE. See SetupCompleteWire.kt for why it is not
            // re-typed into the generated SDK model any more (CIRISClient#41).
            val body = request.toWireJson()
            logDebug(method, "Request carries run_without_ai=${request.run_without_ai} trace_analyze=${request.trace_analyze}")

            // Use manual HTTP request to handle error responses properly
            // The generated SDK tries to parse error responses as success, which fails
            val httpClient = agentHttpClient {
                install(ContentNegotiation) {
                    // Response parsing only; the request body is pre-encoded by
                    // toWireJson() with the config that owns the default-collision
                    // fix (SetupCompleteWire.kt).
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 60000  // 60s for setup completion
                    connectTimeoutMillis = 10000
                    socketTimeoutMillis = 60000
                }
                // Don't throw on non-2xx responses - we handle them manually
                expectSuccess = false
            }

            try {
                val httpResponse = httpClient.post("$baseUrl/v1/setup/complete") {
                    contentType(io.ktor.http.ContentType.Application.Json)
                    setBody(body)
                }

                val statusCode = httpResponse.status.value
                val responseBody = httpResponse.bodyAsText()
                // A 409/423 body can carry the claim PIN file's path: status only, never the body.
                logDebug(method, if (statusCode == 409 || statusCode == 423) "Response: status=$statusCode" else "Response: status=$statusCode, answer=${answerForLog(responseBody)}")

                when {
                    statusCode == 409 || statusCode == 423 -> {
                        // The agent's NAMED refusals (provisional, CIRISAgent 0.6 branch):
                        //   409 {error: owner_not_verifiable | node_unclaimed, reason, checked, ...}
                        //   423 {detail: {kind: stopped_by_owner, message, since}}
                        // Read by member, never by the sentence; `message` is for logs
                        // and is not kept. Anything else falls back to the generic text.
                        val named = readSetupCompleteRefusal(statusCode, responseBody)
                        logInfo(method, "setup/complete refused: status=$statusCode refusal=${named?.refusal} reason=${named?.reason} checked=${named?.checked}")
                        SetupCompletionResult(
                            success = false,
                            message = "Setup failed",
                            error = if (named == null) "HTTP $statusCode" else null,
                            status = statusCode,
                            refusal = named?.refusal,
                            refusalReason = named?.reason,
                            refusalChecked = named?.checked,
                        )
                    }
                    statusCode == 422 -> {
                        // FastAPI validation error
                        logError(method, "The form was refused (422): ${answerForLog(responseBody)}")
                        val detail = try {
                            val detailMatch = Regex(""""detail"\s*:\s*"([^"]+)"""").find(responseBody)
                            detailMatch?.groupValues?.get(1) ?: answerForLog(responseBody)
                        } catch (_: Exception) {
                            responseBody
                        }
                        SetupCompletionResult(
                            success = false,
                            message = "Setup failed",
                            error = "Validation error: $detail"
                        )
                    }
                    statusCode in 400..499 -> {
                        logError(method, "Client error (HTTP $statusCode): ${answerForLog(responseBody)}")
                        SetupCompletionResult(
                            success = false,
                            message = "Setup failed",
                            error = "HTTP $statusCode: ${answerForLog(responseBody)}"
                        )
                    }
                    statusCode in 500..599 -> {
                        logError(method, "Server error (HTTP $statusCode): ${answerForLog(responseBody)}")
                        // Try to extract detailed error from response body
                        val errorDetail = try {
                            val errorJson = Json.decodeFromString<Map<String, kotlinx.serialization.json.JsonElement>>(responseBody)
                            val detail = errorJson["detail"]
                            when {
                                detail is kotlinx.serialization.json.JsonObject -> {
                                    val code = detail["code"]?.toString()?.trim('"') ?: ""
                                    val message = detail["message"]?.toString()?.trim('"') ?: ""
                                    if (code.isNotEmpty()) "[$code] $message" else message.ifEmpty { responseBody }
                                }
                                detail != null -> detail.toString().trim('"')
                                else -> responseBody
                            }
                        } catch (_: Exception) {
                            responseBody.ifEmpty { "Server error ($statusCode)" }
                        }
                        SetupCompletionResult(
                            success = false,
                            message = "Setup failed",
                            error = errorDetail
                        )
                    }
                    statusCode in 200..299 -> {
                        // Success - parse the response. `data` is read by member, not as a
                        // string map: on 0.6 it can carry `trace_capture_not_applied`, an
                        // object, which a Map<String,String> decode would refuse.
                        val dataObj = runCatching {
                            (Json.parseToJsonElement(responseBody) as? kotlinx.serialization.json.JsonObject)
                                ?.get("data") as? kotlinx.serialization.json.JsonObject
                        }.getOrNull() ?: throw RuntimeException("setup/complete answered 200 without a data object")
                        fun member(key: String): String? =
                            (dataObj[key] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
                        val success = member("status") == "completed"
                        val message = member("message") ?: "Setup completed"
                        val notApplied = TraceCaptureWire.readNotApplied(dataObj)
                        logInfo(method, "Setup complete: success=$success trace_capture_not_applied=${notApplied != null}")
                        SetupCompletionResult(
                            success = success,
                            message = message,
                            agentId = null,
                            adminUserId = member("username"),
                            error = null,
                            traceCaptureNotApplied = notApplied,
                        )
                    }
                    else -> {
                        logError(method, "Unexpected status code $statusCode: ${answerForLog(responseBody)}")
                        SetupCompletionResult(
                            success = false,
                            message = "Setup failed",
                            error = "Unexpected response: HTTP $statusCode"
                        )
                    }
                }
            } finally {
                httpClient.close()
            }
        } catch (e: Exception) {
            logException(method, e, "provider=${request.llm_provider}, template=${request.template_id}")
            SetupCompletionResult(
                success = false,
                message = "Setup failed",
                error = e.message ?: "Unknown error"
            )
        }
    }

    /**
     * Get current LLM configuration from the backend.
     * Used by Settings screen to show actual configuration.
     */
    override suspend fun getLlmConfig(): LlmConfigData {
        val method = "getLlmConfig"
        // AGENT-only: LLM config is 404 on a bare node (no brain to configure).
        if (nodeSkip(method)) return LlmConfigData(
            provider = "",
            baseUrl = null,
            model = "",
            apiKeySet = false,
            isCirisProxy = false,
            backupBaseUrl = null,
            backupModel = null,
            backupApiKeySet = false,
        )
        logDebug(method, "Fetching current LLM configuration")
        logDebug(method, "Auth header present: ${authHeader() != null}")

        return try {
            // Use manual HTTP request since generated SDK doesn't include auth for this endpoint
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
            }

            val response = client.get("$baseUrl/v1/setup/config") {
                authHeader()?.let { header("Authorization", it) }
            }

            logDebug(method, "Response: status=${response.status}")

            if (response.status.value !in 200..299) {
                logError(method, "API returned error status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status.value}")
            }

            val body = response.body<SetupConfigApiResponse>()
            val data = body.data ?: throw RuntimeException("API returned null data")

            // Check if CIRIS services are disabled (BYOK mode); null when that was not answered
            val cirisServicesEnabled: Boolean? = try {
                getCirisServicesStatus()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                logWarn(method, "Failed to get CIRIS services status: ${e.message}, assuming enabled")
                null
            }

            // Detect if using CIRIS proxy - BOTH conditions must be true:
            // 1. CIRIS services must be enabled (not disabled)
            // 2. URL must be CIRIS's, told as the AI assistant itself tells it (billing_helpers.py CIRIS_PROXY_DOMAINS). Not
            //    any URL with "proxy" in it: a person's own proxy was taken for CIRIS's, and the chat held what they
            //    wrote for credits they don't need (CSD-010 section 3).
            val llmBaseUrl = data.llmBaseUrl ?: ""
            val urlIsCirisProxy = data.llmProvider == "ciris_proxy" ||
                    llmBaseUrl.contains("ciris.ai", ignoreCase = true) ||
                    llmBaseUrl.contains("ciris-services", ignoreCase = true)
            val isCirisProxy = cirisServicesEnabled != false && urlIsCirisProxy

            logDebug(method, "LLM Config: provider=${data.llmProvider}, model=${data.llmModel}, " +
                    "baseUrl=$llmBaseUrl, isCirisProxy=$isCirisProxy, cirisServicesEnabled=$cirisServicesEnabled, " +
                    "apiKeySet=${data.llmApiKeySet}")

            client.close()

            LlmConfigData(
                provider = data.llmProvider ?: "unknown",
                baseUrl = data.llmBaseUrl,
                model = data.llmModel ?: "default",
                apiKeySet = data.llmApiKeySet ?: false,
                isCirisProxy = isCirisProxy,
                backupBaseUrl = data.backupLlmBaseUrl,
                backupModel = data.backupLlmModel,
                backupApiKeySet = data.backupLlmApiKeySet ?: false,
                proxyKnown = cirisServicesEnabled != null || !urlIsCirisProxy,
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Response wrapper for /v1/setup/config endpoint
     */
    @Serializable
    private data class SetupConfigApiResponse(
        val status: String? = null,
        val data: SetupConfigData? = null
    )

    @Serializable
    private data class SetupConfigData(
        @SerialName("llm_provider") val llmProvider: String? = null,
        @SerialName("llm_base_url") val llmBaseUrl: String? = null,
        @SerialName("llm_model") val llmModel: String? = null,
        @SerialName("llm_api_key_set") val llmApiKeySet: Boolean? = null,
        @SerialName("backup_llm_base_url") val backupLlmBaseUrl: String? = null,
        @SerialName("backup_llm_model") val backupLlmModel: String? = null,
        @SerialName("backup_llm_api_key_set") val backupLlmApiKeySet: Boolean? = null
    )

    /**
     * Update LLM configuration in .env file.
     * This persists the LLM settings so they survive app restarts.
     *
     * @param provider LLM provider ID (openai, openrouter, anthropic, etc.)
     * @param apiKey API key (null to keep existing)
     * @param baseUrl Custom base URL (null for provider default)
     * @param model Model name (null to keep existing)
     * @return Result with success status and message
     */
    suspend fun updateLlmConfig(
        provider: String,
        apiKey: String?,
        baseUrl: String?,
        model: String?
    ): Result<String> {
        val method = "updateLlmConfig"
        logInfo(method, "Updating LLM config: provider=$provider, address=${if (baseUrl == null) "default" else "given"}, model=${model ?: "unchanged"}")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
            }

            @Serializable
            data class UpdateLlmRequest(
                @SerialName("llm_provider") val llmProvider: String,
                @SerialName("llm_api_key") val llmApiKey: String? = null,
                @SerialName("llm_base_url") val llmBaseUrl: String? = null,
                @SerialName("llm_model") val llmModel: String? = null
            )

            val request = UpdateLlmRequest(
                llmProvider = provider,
                llmApiKey = apiKey,
                llmBaseUrl = baseUrl,
                llmModel = model
            )

            val response = client.put("${this.baseUrl}/v1/setup/llm") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(request)
            }

            client.close()

            logDebug(method, "Response: status=${response.status}")

            if (response.status.value !in 200..299) {
                logError(method, "API returned error status: ${response.status}")
                return Result.failure(RuntimeException("API error: HTTP ${response.status.value}"))
            }

            logInfo(method, "LLM config updated successfully")
            Result.success("LLM configuration updated successfully")
        } catch (e: Exception) {
            logException(method, e)
            Result.failure(e)
        }
    }

    // ===== Billing API =====

    override suspend fun getCredits(): CreditStatusData {
        val method = "getCredits"
        // Asked on every device: one without an AI assistant answers a bare 404,
        // and the page says so in its own words (CSD-056).
        logDebug(method, "Fetching credit status")

        return try {
            val response = billingApi.getCreditsV1ApiBillingCreditsGet(authHeader())
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            logDebug(method, "Credits: hasCredit=${body.hasCredit}, remaining=${body.creditsRemaining}, " +
                    "freeUses=${body.freeUsesRemaining}, plan=${body.planName}")

            CreditStatusData(
                hasCredit = body.hasCredit,
                creditsRemaining = body.creditsRemaining,
                freeUsesRemaining = body.freeUsesRemaining,
                dailyFreeUsesRemaining = body.dailyFreeUsesRemaining,
                totalUses = body.totalUses,
                planName = body.planName,
                purchaseRequired = body.purchaseRequired
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Verify a Google Play purchase and add credits.
     */
    suspend fun verifyGooglePlayPurchase(
        purchaseToken: String,
        productId: String,
        packageName: String
    ): GooglePlayVerifyData {
        val method = "verifyGooglePlayPurchase"
        logInfo(method, "Verifying Google Play purchase: productId=$productId")

        return try {
            val request = ai.ciris.api.models.GooglePlayVerifyRequest(
                purchaseToken = purchaseToken,
                productId = productId,
                packageName = packageName
            )
            val response = billingApi.verifyGooglePlayPurchaseV1ApiBillingGooglePlayVerifyPost(
                googlePlayVerifyRequest = request,
                authorization = authHeader()
            )
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            logInfo(method, "Purchase verified: success=${body.success}, creditsAdded=${body.creditsAdded}, newBalance=${body.newBalance}")

            GooglePlayVerifyData(
                success = body.success,
                creditsAdded = body.creditsAdded ?: 0,
                newBalance = body.newBalance ?: 0,
                alreadyProcessed = body.alreadyProcessed ?: false,
                error = body.error
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    // ===== Adapters API =====

    override suspend fun listAdapters(): AdaptersListData {
        val method = "listAdapters"
        // AGENT-only: GET /v1/system/adapters is 404 on a bare node. Said as
        // such — an empty list here read as "you have no adapters" (CSD-020 §2).
        if (nodeSkip(method)) throw RouteNotOnThisHost("/v1/system/adapters")
        logInfo(method, "Listing adapters")

        return try {
            val response = systemApi.listAdaptersV1SystemAdaptersGet(authHeader())
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")
            logInfo(method, "API response: total=${data.totalCount}, running=${data.runningCount}, adapters.size=${data.adapters.size}")
            data.adapters.forEachIndexed { index, adapter ->
                logInfo(method, "  API adapter[$index]: id=${adapter.adapterId}, type=${adapter.adapterType}, running=${adapter.isRunning}, needsReauth=${adapter.needsReauth}, hasAuthStep=${adapter.hasAuthStep}")
            }

            AdaptersListData(
                adapters = data.adapters.map { adapter ->
                    AdapterStatusData(
                        adapterId = adapter.adapterId,
                        adapterType = adapter.adapterType,
                        isRunning = adapter.isRunning,
                        needsReauth = adapter.needsReauth,
                        reauthReason = adapter.reauthReason,
                        hasAuthStep = adapter.hasAuthStep,
                        authStepId = adapter.authStepId,
                        servicesRegistered = adapter.servicesRegistered.orEmpty(),
                    )
                },
                totalCount = data.totalCount,
                runningCount = data.runningCount
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    override suspend fun reloadAdapter(adapterId: String): AdapterActionData {
        val method = "reloadAdapter"
        logInfo(method, "Reloading adapter: $adapterId")

        return try {
            val request = ai.ciris.api.models.AdapterActionRequest(
                config = null,
                force = false,
                persist = false
            )
            val response = systemApi.reloadAdapterV1SystemAdaptersAdapterIdReloadPut(
                adapterId = adapterId,
                adapterActionRequest = request,
                authorization = authHeader()
            )
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")
            logInfo(method, "Adapter reloaded: adapterId=${data.adapterId}, success=${data.success}")

            AdapterActionData(
                adapterId = data.adapterId,
                success = data.success,
                message = data.message
            )
        } catch (e: Exception) {
            logException(method, e, "adapterId=$adapterId")
            throw e
        }
    }

    override suspend fun removeAdapter(adapterId: String): AdapterActionData {
        val method = "removeAdapter"
        logInfo(method, "Removing adapter: $adapterId")

        return try {
            val response = systemApi.unloadAdapterV1SystemAdaptersAdapterIdDelete(
                adapterId = adapterId,
                authorization = authHeader()
            )
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")
            logInfo(method, "Adapter removed: adapterId=${data.adapterId}, success=${data.success}")

            AdapterActionData(
                adapterId = data.adapterId,
                success = data.success,
                message = data.message
            )
        } catch (e: Exception) {
            logException(method, e, "adapterId=$adapterId")
            throw e
        }
    }

    /**
     * Get detailed status of a specific adapter including config, services, tools, and metrics.
     */
    suspend fun getAdapterDetails(adapterId: String): ai.ciris.mobile.shared.models.AdapterDetailsData {
        val method = "getAdapterDetails"
        logInfo(method, "Fetching adapter details: $adapterId")

        return try {
            val response = systemApi.getAdapterStatusV1SystemAdaptersAdapterIdGet(
                adapterId = adapterId,
                authorization = authHeader()
            )
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")
            logInfo(method, "Adapter details received: adapterId=${data.adapterId}, services=${data.servicesRegistered?.size ?: 0}, tools=${data.tools?.size ?: 0}")

            // Convert API model to our internal model
            ai.ciris.mobile.shared.models.AdapterDetailsData(
                adapterId = data.adapterId,
                adapterType = data.adapterType,
                isRunning = data.isRunning,
                loadedAt = data.loadedAt?.toString(),
                servicesRegistered = data.servicesRegistered ?: emptyList(),
                configParams = data.configParams?.let { config ->
                    ai.ciris.mobile.shared.models.AdapterConfigData(
                        adapterType = config.adapterType,
                        enabled = config.enabled ?: true,
                        persist = config.persist ?: false,
                        // A text without its quotes, and one that isn't set as blank.
                        settings = config.settings?.mapValues { (_, set) -> set.asStringOrNull() ?: set.toString().takeUnless { it == "null" }.orEmpty() } ?: emptyMap()
                    )
                },
                tools = data.tools?.map { tool ->
                    ai.ciris.mobile.shared.models.ToolInfoData(
                        name = tool.name,
                        description = tool.description,
                        category = tool.category ?: "general",
                        cost = tool.cost?.toFloat() ?: 0f,
                        whenToUse = tool.whenToUse
                    )
                },
                metrics = data.metrics?.let { m ->
                    ai.ciris.mobile.shared.models.AdapterMetricsData(
                        messagesProcessed = m.messagesProcessed ?: 0,
                        errorsCount = m.errorsCount ?: 0,
                        uptimeSeconds = (m.uptimeSeconds ?: 0.0).toFloat(),
                        lastError = m.lastError,
                        lastErrorTime = m.lastErrorTime?.toString()
                    )
                },
                lastActivity = data.lastActivity?.toString()
            )
        } catch (e: Exception) {
            logException(method, e, "adapterId=$adapterId")
            throw e
        }
    }

    /**
     * Get available module/adapter types for adding new adapters.
     */
    suspend fun getModuleTypes(): ModuleTypesData {
        val method = "getModuleTypes"
        logInfo(method, "Fetching available module types")

        return try {
            val response = systemApi.listModuleTypesV1SystemAdaptersTypesGet(authHeader())
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")
            logInfo(method, "Module types: ${data.totalCore} core, ${data.totalAdapters} adapters")

            ModuleTypesData(
                coreModules = data.coreModules.map { module ->
                    ModuleTypeData(
                        moduleId = module.moduleId,
                        name = module.name,
                        version = module.version,
                        description = module.description,
                        moduleSource = module.moduleSource,
                        serviceTypes = (module.serviceTypes ?: emptyList()).filter { it.isNotBlank() },
                        capabilities = (module.capabilities ?: emptyList()).filter { it.isNotBlank() },
                        platformAvailable = module.platformAvailable ?: true
                    )
                },
                adapters = data.adapters.map { module ->
                    ModuleTypeData(
                        moduleId = module.moduleId,
                        name = module.name,
                        version = module.version,
                        description = module.description,
                        moduleSource = module.moduleSource,
                        serviceTypes = (module.serviceTypes ?: emptyList()).filter { it.isNotBlank() },
                        capabilities = (module.capabilities ?: emptyList()).filter { it.isNotBlank() },
                        platformAvailable = module.platformAvailable ?: true
                    )
                },
                totalCore = data.totalCore,
                totalAdapters = data.totalAdapters
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Get adapters that support interactive configuration (have wizard workflows).
     * Only returns adapters that are available on the current platform.
     */
    suspend fun getConfigurableAdapters(): ConfigurableAdaptersData {
        val method = "getConfigurableAdapters"
        logInfo(method, "Fetching configurable adapters")

        return try {
            val response = systemApi.listConfigurableAdaptersV1SystemAdaptersConfigurableGet(authHeader())
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")
            logInfo(method, "Configurable adapters: ${data.totalCount} found")

            ConfigurableAdaptersData(
                adapters = data.adapters.map { adapter ->
                    ConfigurableAdapterData(
                        adapterType = adapter.adapterType,
                        name = adapter.name,
                        description = adapter.description,
                        workflowType = adapter.workflowType,
                        stepCount = adapter.stepCount,
                        requiresOauth = adapter.requiresOauth ?: false
                    )
                },
                totalCount = data.totalCount
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Get all loadable adapters (both configurable and direct-load).
     * Returns adapters that can be loaded via wizard OR directly without configuration.
     */
    suspend fun getLoadableAdapters(): LoadableAdaptersData {
        val method = "getLoadableAdapters"
        val url = "$baseUrl/v1/system/adapters/loadable"
        val auth = authHeader()
        logInfo(method, "GET $url | auth=${auth != null} token=${maskToken(accessToken)}")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                install(Logging) {
                    level = LogLevel.INFO
                }
            }

            val response: HttpResponse = client.get(url) {
                auth?.let { headers { append("Authorization", it) } }
            }

            logInfo(method, "Response: ${response.status.value} ${response.status.description}")

            if (response.status.value !in 200..299) {
                val errorBody = response.body<String>()
                logError(method, "FAILED ${response.status} | url=$url | auth=${auth != null} | answer=${answerForLog(errorBody)}")
                client.close()
                throw answered(response, "Failed to fetch loadable adapters: ${response.status}")
            }

            // Parse the response
            val responseText = response.body<String>()
            logDebug(method, "Response body: ${responseText.length} characters")
            client.close()

            val json = Json { ignoreUnknownKeys = true }
            val parsed = json.parseToJsonElement(responseText).jsonObject
            val dataObj = parsed["data"]?.jsonObject ?: throw RuntimeException("No data in response")

            val adapters = dataObj["adapters"]?.jsonArray?.map { adapterJson ->
                val obj = adapterJson.jsonObject
                LoadableAdapterData(
                    adapterType = obj["adapter_type"]?.jsonPrimitive?.content ?: "",
                    name = obj["name"]?.jsonPrimitive?.content ?: "",
                    description = obj["description"]?.jsonPrimitive?.content ?: "",
                    requiresConfiguration = obj["requires_configuration"]?.jsonPrimitive?.boolean ?: false,
                    workflowType = obj["workflow_type"]?.jsonPrimitive?.contentOrNull,
                    stepCount = obj["step_count"]?.jsonPrimitive?.int ?: 0,
                    requiresOauth = obj["requires_oauth"]?.jsonPrimitive?.boolean ?: false,
                    serviceTypes = obj["service_types"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                    platformAvailable = obj["platform_available"]?.jsonPrimitive?.boolean ?: true,
                    externalDependencies = obj["external_dependencies"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                    dependenciesAvailable = obj["dependencies_available"]?.jsonPrimitive?.boolean ?: true,
                    missingDependencies = obj["missing_dependencies"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                    loadedInstances = obj["loaded_instances"]?.jsonPrimitive?.int ?: 0
                )
            } ?: emptyList()

            val result = LoadableAdaptersData(
                adapters = adapters,
                totalCount = dataObj["total_count"]?.jsonPrimitive?.int ?: adapters.size,
                configurableCount = dataObj["configurable_count"]?.jsonPrimitive?.int ?: 0,
                directLoadCount = dataObj["direct_load_count"]?.jsonPrimitive?.int ?: 0
            )

            logInfo(method, "Loadable adapters: ${result.totalCount} total (${result.configurableCount} configurable, ${result.directLoadCount} direct)")
            result
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Load an adapter directly (for adapters that don't require configuration).
     */
    suspend fun loadAdapter(adapterType: String): AdapterLoadResult {
        val method = "loadAdapter"
        logInfo(method, "Loading adapter: $adapterType")

        return try {
            val response = systemApi.loadAdapterV1SystemAdaptersAdapterTypePost(
                adapterType = adapterType,
                adapterActionRequest = AdapterActionRequest(config = null, force = false, persist = false),
                authorization = authHeader()
            )
            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }
            val data = response.body().`data` ?: throw RuntimeException("API returned null data")
            logInfo(method, "Adapter load result: success=${data.success}, adapterId=${data.adapterId}")
            AdapterLoadResult(success = data.success ?: false, adapterId = data.adapterId, message = data.message)
        } catch (e: Exception) {
            logException(method, e, "adapterType=$adapterType")
            throw e
        }
    }

    /**
     * Load an adapter with configuration options.
     *
     * @param adapterType The adapter type to load (e.g., "ciris_accord_metrics")
     * @param config Optional configuration map for the adapter (will be serialized to JSON)
     * @param persist Whether to save config to graph for auto-restore on restart
     */
    suspend fun loadAdapterWithConfig(
        adapterType: String,
        config: Map<String, Any>? = null,
        persist: Boolean = true
    ): AdapterLoadResult {
        val method = "loadAdapterWithConfig"
        logInfo(method, "Loading adapter: $adapterType with config keys=${config?.keys}, persist=$persist")

        return try {
            // Serialize config map to JSON string (SDK expects String, not Map)
            val configJson = config?.let { map ->
                buildString {
                    append("{")
                    map.entries.forEachIndexed { index, (key, value) ->
                        if (index > 0) append(",")
                        append("\"$key\":")
                        when (value) {
                            is String -> append("\"$value\"")
                            is Boolean -> append(value)
                            is Number -> append(value)
                            else -> append("\"$value\"")
                        }
                    }
                    append("}")
                }
            }

            val request = AdapterActionRequest(
                config = configJson,
                force = false,
                persist = persist
            )
            val response = systemApi.loadAdapterV1SystemAdaptersAdapterTypePost(
                adapterType = adapterType,
                adapterActionRequest = request,
                authorization = authHeader()
            )
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                val said = answered(response, "API error: HTTP ${response.status}")
                return AdapterLoadResult(
                    success = false,
                    adapterId = null,
                    message = said.message,
                    refusal = said,
                    noAnswer = noAnswerFor(said.status, said.refusal.reasonId),
                )
            }

            val body = response.body()
            val data = body.`data` ?: return AdapterLoadResult(
                success = false,
                adapterId = null,
                message = "API returned null data",
                noAnswer = true,
            )

            logInfo(method, "Adapter load result: success=${data.success}, adapterId=${data.adapterId}")

            val loaded = data.success ?: false
            AdapterLoadResult(
                success = loaded,
                adapterId = data.adapterId,
                message = data.message,
                refusal = if (loaded) null else AnsweredError("Adapter not loaded", NodeRefusal(null, data.message, response.status)),
            )
        } catch (e: Exception) {
            logException(method, e)
            AdapterLoadResult(
                success = false,
                adapterId = null,
                message = "Error: ${e.message}",
                noAnswer = true,
            )
        }
    }

    /**
     * Start an adapter configuration wizard session.
     *
     * @param adapterType Type of adapter to configure
     * @param startStepId Optional step ID to start at (useful for re-auth flows)
     */
    suspend fun startAdapterConfiguration(adapterType: String, startStepId: String? = null): ConfigSessionData {
        val method = "startAdapterConfiguration"
        logInfo(method, "Starting configuration for adapter type: $adapterType, startStepId: $startStepId")

        return try {
            val response = systemApi.startAdapterConfigurationV1SystemAdaptersAdapterTypeConfigureStartPost(
                adapterType = adapterType,
                authorization = authHeader(),
                startStepId = startStepId
            )
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")
            logInfo(method, "Config session started: sessionId=${data.sessionId}, " +
                    "step=${data.currentStepIndex}/${data.totalSteps}")

            ConfigSessionData(
                sessionId = data.sessionId ?: "",
                adapterType = data.adapterType ?: "",
                status = data.status ?: "",
                currentStepIndex = data.currentStepIndex ?: 0,
                totalSteps = data.totalSteps ?: 0,
                currentStep = data.currentStep?.let { step ->
                    mapConfigStep(step)
                }
            )
        } catch (e: Exception) {
            logException(method, e, "adapterType=$adapterType")
            throw e
        }
    }

    /**
     * Map SDK ConfigurationStep to mobile ConfigStepData.
     */
    private fun mapConfigStep(step: ai.ciris.api.models.ConfigurationStep): ConfigStepData {
        return ConfigStepData(
            stepId = step.stepId ?: "",
            stepType = step.stepType ?: "",
            title = step.title ?: "",
            description = step.description,
            required = step.required ?: false,
            fields = step.fields?.map { field ->
                ConfigFieldData(
                    name = field.name ?: "",
                    label = field.label ?: "",
                    // Backend uses "type", SDK may have "field_type" as fallback, some adapters write "input_type" only
                    fieldType = field.type ?: field.fieldType ?: field.inputType ?: "",
                    required = field.required ?: false,
                    defaultValue = field.default ?: field.defaultValue,
                    helpText = field.description ?: field.helpText,
                    // Map options for select-type fields
                    options = field.options?.map { option ->
                        ConfigFieldOption(
                            value = option.value ?: "",
                            label = option.label ?: option.value ?: "",
                            description = option.description
                        )
                    } ?: emptyList(),
                    sensitive = field.sensitive ?: false,
                    readOnly = field.readonly ?: false,
                    askedWhile = fieldCondition(field.dependsOn)
                )
            } ?: emptyList(),
            multiple = step.multiple ?: false
        )
    }

    /**
     * Execute a step in the adapter configuration wizard, every value as text.
     */
    suspend fun executeConfigurationStep(
        sessionId: String,
        stepData: Map<String, String>
    ): ConfigStepResultData = sendConfigurationStep(
        sessionId,
        kotlinx.serialization.json.JsonObject(stepData.mapValues { (_, v) -> kotlinx.serialization.json.JsonPrimitive(v) })
    )

    /**
     * Execute a step in the adapter configuration wizard, every value in its own JSON type: the AI assistant reads the
     * text "false" as given.
     */
    suspend fun sendConfigurationStep(
        sessionId: String,
        stepData: kotlinx.serialization.json.JsonObject
    ): ConfigStepResultData {
        val method = "sendConfigurationStep"
        logInfo(method, "=== EXECUTE CONFIG STEP ===")
        logInfo(method, "Session: $sessionId")
        // Names only: the values are what the person typed, passwords and keys among them.
        logInfo(method, "Step data keys: ${stepData.keys}")

        return try {
            val request = ai.ciris.api.models.StepExecutionRequest(stepData = stepData)
            val response = systemApi.executeConfigurationStepV1SystemAdaptersConfigureSessionIdStepPost(
                sessionId = sessionId,
                stepExecutionRequest = request,
                authorization = authHeader()
            )
            logInfo(method, "Response HTTP status: ${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")
            // Not the error's own words: an adapter's can repeat what was typed.
            logInfo(method, "Response data: success=${data.success}, error=${data.error != null}, nextStepIndex=${data.nextStepIndex}")
            logInfo(method, "Response data keys: ${data.`data`?.keys}")

            // Check if this is a discovery step (has discovered_items in data, even if empty)
            val isDiscoveryStep = data.`data`?.containsKey("discovered_items") == true

            // Determine if workflow is complete:
            // - We cannot determine completion here as we don't know totalSteps
            // - The ViewModel must check if nextStepIndex >= totalSteps after fetching session status
            // - Set isComplete=false here; ViewModel will determine actual completion
            val isComplete = false
            logInfo(method, "Step result: success=${data.success}, nextStep=${data.nextStepIndex}, isDiscovery=$isDiscoveryStep, isComplete=$isComplete")

            // Parse discovered_items from data field if present (for discovery steps)
            val discoveredItems = data.`data`?.get("discovered_items")?.let { itemsJson ->
                try {
                    val itemsList = mutableListOf<DiscoveredItemData>()
                    if (itemsJson is kotlinx.serialization.json.JsonArray) {
                        for (item in itemsJson) {
                            if (item is kotlinx.serialization.json.JsonObject) {
                                val id = item["id"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content } ?: ""
                                val label = item["label"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content } ?: ""
                                val metadataObj = item["metadata"] as? kotlinx.serialization.json.JsonObject
                                val metadata = metadataObj?.entries?.associate { (k, v) ->
                                    k to ((v as? kotlinx.serialization.json.JsonPrimitive)?.content ?: "")
                                } ?: emptyMap()
                                // Get value from item["value"], or fall back to metadata URL keys
                                val value = item["value"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
                                    ?.takeIf { it.isNotEmpty() }
                                    ?: metadata["url"]  // Home Assistant uses metadata.url
                                    ?: metadata["portal_url"]  // CIRISNode uses metadata.portal_url
                                    ?: metadata["base_url"]  // Generic fallback
                                    ?: ""
                                itemsList.add(DiscoveredItemData(id, label, value, metadata))
                            }
                        }
                    }
                    logInfo(method, "Parsed ${itemsList.size} discovered items")
                    itemsList
                } catch (e: Exception) {
                    logError(method, "Failed to parse discovered_items: ${e.message}")
                    emptyList()
                }
            } ?: emptyList()

            // Extract OAuth URL from data field if present (for OAuth steps)
            val oauthUrl = data.`data`?.get("oauth_url")?.let {
                (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
            }
            val awaitingCallback = data.awaitingCallback ?: false

            logInfo(method, "=== OAUTH URL EXTRACTION ===")
            logInfo(method, "oauth_url present in data: ${data.`data`?.containsKey("oauth_url")}")
            if (oauthUrl != null) {
                logInfo(method, "Extracted an OAuth URL")   // it carries the sign-in's state: never logged
            } else {
                logInfo(method, "No oauth_url extracted from response")
            }
            logInfo(method, "awaitingCallback: $awaitingCallback")

            // Parse select options from data field if present (for select steps)
            val selectOptions = data.`data`?.get("options")?.let { optionsJson ->
                try {
                    val optionsList = mutableListOf<SelectOptionData>()
                    if (optionsJson is kotlinx.serialization.json.JsonArray) {
                        for (opt in optionsJson) {
                            if (opt is kotlinx.serialization.json.JsonObject) {
                                val id = opt["id"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content } ?: ""
                                val label = (opt["label"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull ?: id
                                val description = (opt["description"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
                                val metadataObj = opt["metadata"] as? kotlinx.serialization.json.JsonObject
                                val defaultEnabled = metadataObj?.get("default")?.let {
                                    (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toBooleanStrictOrNull()
                                } ?: false
                                optionsList.add(SelectOptionData(id, label, description, defaultEnabled))
                            }
                        }
                    }
                    logInfo(method, "Parsed ${optionsList.size} select options")
                    optionsList
                } catch (e: Exception) {
                    logError(method, "Failed to parse options: ${e.message}")
                    emptyList()
                }
            } ?: emptyList()

            ConfigStepResultData(
                success = data.success,
                message = data.error, // error message is the only message from this endpoint
                nextStepIndex = data.nextStepIndex,
                isComplete = isComplete,
                nextStep = null, // Next step needs to be fetched from session status
                discoveredItems = discoveredItems,
                oauthUrl = oauthUrl,
                awaitingCallback = awaitingCallback,
                selectOptions = selectOptions,
                // A device sign-in: the address, the code and its times are what the person needs, and are not logged.
                verificationUri = (data.`data`?.get("verification_uri") as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull,
                userCode = (data.`data`?.get("user_code") as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull,
                intervalSeconds = (data.`data`?.get("interval") as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.toIntOrNull(),
                expiresInSeconds = (data.`data`?.get("expires_in") as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull?.toIntOrNull()
            )
        } catch (e: Exception) {
            logException(method, e, "sessionId=$sessionId")
            throw e
        }
    }

    /**
     * Get the current status of a configuration session.
     * Used to fetch next step details after step execution.
     */
    suspend fun getConfigurationSessionStatus(sessionId: String): ConfigSessionData {
        val method = "getConfigurationSessionStatus"
        logInfo(method, "Getting session status for: $sessionId")

        return try {
            val response = systemApi.getConfigurationStatusV1SystemAdaptersConfigureSessionIdGet(
                sessionId = sessionId,
                authorization = authHeader()
            )
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")
            logInfo(method, "Session status: step=${data.currentStepIndex}/${data.totalSteps}, status=${data.status}, stepType=${data.currentStep?.stepType}")
            logInfo(method, "Collected config keys: ${data.collectedConfig?.keys}")

            // Flatten collected config to displayable strings
            val collectedConfig = data.collectedConfig?.mapValues { (_, v) ->
                when (v) {
                    is kotlinx.serialization.json.JsonPrimitive -> v.content
                    else -> v.toString()
                }
            } ?: emptyMap()

            ConfigSessionData(
                sessionId = data.sessionId ?: sessionId,
                adapterType = data.adapterType ?: "",
                status = data.status ?: "",
                currentStepIndex = data.currentStepIndex ?: 0,
                totalSteps = data.totalSteps ?: 0,
                currentStep = data.currentStep?.let { step -> mapConfigStep(step) },
                collectedConfig = collectedConfig
            )
        } catch (e: Exception) {
            logException(method, e, "sessionId=$sessionId")
            throw e
        }
    }

    /**
     * Complete an adapter configuration wizard and load the adapter.
     */
    suspend fun completeAdapterConfiguration(
        sessionId: String,
        persist: Boolean = true
    ): ConfigCompleteData {
        val method = "completeAdapterConfiguration"
        logInfo(method, "Completing configuration for session: $sessionId, persist=$persist")

        return try {
            val request = ai.ciris.api.models.ConfigurationCompleteRequest(persist = persist)
            val response = systemApi.completeConfigurationV1SystemAdaptersConfigureSessionIdCompletePost(
                sessionId = sessionId,
                configurationCompleteRequest = request,
                authorization = authHeader()
            )
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")
            logInfo(method, "Config complete: success=${data.success}, adapterType=${data.adapterType}")

            ConfigCompleteData(
                success = data.success,
                adapterId = data.adapterType, // API returns adapterType, we use it as adapterId
                message = data.message,
                persisted = data.persisted ?: false
            )
        } catch (e: Exception) {
            logException(method, e, "sessionId=$sessionId")
            throw e
        }
    }

    // ===== Wise Authority API =====

    suspend fun getWAStatus(): WAStatusData {
        val method = "getWAStatus"
        // AGENT-only: the WA (Wise Authority) status endpoint is 404 on a bare
        // node. Nothing is asked, and nothing is answered for it: "Offline, 0
        // pending" would be a claim nobody made (CSD-041).
        if (nodeSkip(method)) throw RouteNotOnThisHost("/v1/wa/status")
        logInfo(method, "Fetching WA status")

        return try {
            // Use direct HTTP call to parse subscribers field (not in SDK yet)
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
            }

            val response = client.get("$baseUrl/v1/wa/status") {
                authHeader()?.let { header("Authorization", it) }
            }

            if (response.status != HttpStatusCode.OK) {
                logError(method, "API returned non-success status: ${response.status}")
                client.close()
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val jsonString = response.bodyAsText()
            client.close()

            val json = Json.parseToJsonElement(jsonString).jsonObject
            val data = json["data"]?.jsonObject
                ?: throw RuntimeException("API returned null data")

            val serviceHealthy = data["service_healthy"]?.jsonPrimitive?.boolean ?: false
            val activeWAs = data["active_was"]?.jsonPrimitive?.int ?: 0
            val pendingDeferrals = data["pending_deferrals"]?.jsonPrimitive?.int ?: 0
            val deferrals24h = data["deferrals_24h"]?.jsonPrimitive?.int ?: 0
            val avgResolutionTime = data["average_resolution_time_minutes"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: 0.0
            val timestamp = data["timestamp"]?.jsonPrimitive?.contentOrNull
            val subscribers = data["subscribers"]?.jsonArray?.mapNotNull {
                it.jsonPrimitive.contentOrNull
            } ?: emptyList()

            logInfo(method, "WA Status: healthy=$serviceHealthy, activeWAs=$activeWAs, " +
                    "pendingDeferrals=$pendingDeferrals, deferrals24h=$deferrals24h, " +
                    "subscribers=${subscribers.size}")

            WAStatusData(
                serviceHealthy = serviceHealthy,
                activeWAs = activeWAs,
                pendingDeferrals = pendingDeferrals,
                deferrals24h = deferrals24h,
                averageResolutionTimeMinutes = avgResolutionTime,
                timestamp = timestamp,
                subscribers = subscribers
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * "This node does not serve deferrals **yet**" — not "something went wrong".
     *
     * A bare node answers 502 for `/v1/wa/deferrals`, and the deferral poller runs
     * every 30 s for the life of the session: on iOS that produced one
     * `API error: HTTP 502` per poll, forever (CIRISClient#48, 0.5.213 gate run).
     *
     * NOT SOLVED BY GATING THE CALL OFF ON A NODE. That was the obvious fix and it
     * is the wrong one: the node is going to serve this endpoint, with anything
     * routed to the human key on this node (CIRISServer issue filed alongside this
     * change). A client that had learned never to ask would then keep not asking
     * after the server started answering, and the bug would come back as silence
     * instead of noise. So the call stays, and the ABSENCE is what gets handled:
     * it is thrown as [RouteNotOnThisHost], so the page can say that this device
     * cannot answer the question instead of "nobody needs you" (CSD-041).
     *
     * WIDER THAN `ApprovalsApi.UNSUPPORTED_ENDPOINT_STATUSES` ({404, 405, 501}),
     * and it is exactly the router-level set. 502 and 503 USED to be in it, so a
     * transient outage cost one empty poll; but the agent answers 503 precisely
     * when its WA service is missing (`routes/wa.py:41`), and CC 4.3 says an
     * absent Wise Authority freezes the agent. "Nothing waiting" is the worst
     * possible rendering of that, so those two now surface as a failed read
     * (CSD-041). [DEFERRALS_UNSERVED] is the tested seam.
     *
     * 401/403 are excluded for the same reason they are excluded there: an expired
     * token is a failure to READ the deferrals, not proof there are none. Anything
     * else — a 500 with a body, a transport failure — still surfaces.
     */
    private val deferralsUnserved = DEFERRALS_UNSERVED

    /**
     * Latched so the unserved case is logged ONCE per transition rather than once
     * per poll. Cleared on the first success, so a node that starts serving
     * deferrals mid-session says so instead of going quiet forever.
     */
    private var deferralsUnservedLogged = false

    suspend fun getDeferrals(waId: String? = null): List<DeferralData> = getDeferralList(waId).deferrals

    /**
     * `GET /v1/wa/deferrals`, with what the list carries besides the deferrals:
     * `profile` (is the agent's identity anchored to its template) and
     * `capabilities` (which identity approvals this agent can bind), from
     * CIRISAgent v2.23.1-stable. The generated model predates both, so they are
     * read from the same body; a failure to read them is the plain view
     * ([ai.ciris.mobile.shared.approvals.DeferralListMeta.NONE]), never an error.
     */
    suspend fun getDeferralList(waId: String? = null): ai.ciris.mobile.shared.approvals.DeferralList {
        val method = "getDeferrals"
        // debug, not info: this is a 30-second poll, and at info it is half the
        // flood on its own even when every call succeeds.
        logDebug(method, "Fetching deferrals, waId=$waId")

        return try {
            val response = wiseAuthorityApi.getDeferralsV1WaDeferralsGet(waId, authHeader())
            logDebug(method, "Response: status=${response.status}")

            if (response.status in deferralsUnserved) {
                if (!deferralsUnservedLogged) {
                    deferralsUnservedLogged = true
                    logInfo(
                        method,
                        "deferrals are not served at this address (HTTP ${response.status}); " +
                            "still polling so this recovers by itself " +
                            "when the node starts serving them. Silenced until it does.",
                    )
                }
                throw RouteNotOnThisHost("/v1/wa/deferrals")
            }

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            // It answered — so say so next time it stops.
            deferralsUnservedLogged = false

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")
            val deferrals = data.deferrals.map { deferral ->
                DeferralData(
                    deferralId = deferral.deferralId,
                    createdAt = deferral.createdAt.toString(),
                    deferredBy = deferral.deferredBy,
                    taskId = deferral.taskId,
                    thoughtId = deferral.thoughtId,
                    reason = deferral.reason,
                    channelId = deferral.channelId,
                    userId = deferral.userId,
                    priority = deferral.priority ?: "normal",
                    assignedWaId = deferral.assignedWaId,
                    requiresRole = deferral.requiresRole,
                    status = deferral.status ?: "pending",
                    resolution = deferral.resolution,
                    resolvedAt = deferral.resolvedAt?.toString(),
                    question = deferral.question,
                    context = deferral.context,
                    timeoutAt = deferral.timeoutAt
                )
            }
            logInfo(method, "Fetched ${deferrals.size} deferrals")
            // The body is saved (Ktor 3 keeps a non-streamed body), so it reads twice.
            val meta = try {
                ai.ciris.mobile.shared.approvals.parseDeferralListMeta(response.response.bodyAsText())
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                logWarn(method, "profile/capabilities unreadable (${e::class.simpleName}); plain deferral view")
                ai.ciris.mobile.shared.approvals.DeferralListMeta.NONE
            }
            ai.ciris.mobile.shared.approvals.DeferralList(deferrals, meta)
        } catch (e: RouteNotOnThisHost) {
            throw e // said once, above
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    suspend fun resolveDeferral(deferralId: String, resolution: String, guidance: String): ResolveDeferralData {
        val method = "resolveDeferral"
        logInfo(method, "Resolving deferral: id=$deferralId, resolution=$resolution")

        return try {
            val request = ai.ciris.api.models.ResolveDeferralRequest(
                resolution = resolution,
                guidance = guidance
            )
            val response = wiseAuthorityApi.resolveDeferralV1WaDeferralsDeferralIdResolvePost(
                deferralId = deferralId,
                resolveDeferralRequest = request,
                authorization = authHeader()
            )
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw decisionAnswered(response.response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")
            logInfo(method, "Deferral resolved: deferralId=${data.deferralId}, success=${data.success}")

            ResolveDeferralData(
                deferralId = data.deferralId,
                success = data.success,
                resolvedAt = data.resolvedAt.toString()
            )
        } catch (e: Exception) {
            logException(method, e, "deferralId=$deferralId")
            throw e
        }
    }

    /**
     * `POST /v1/wa/deferrals/{id}/resolve` for an IDENTITY change (CIRISAgent
     * v2.23.1-stable): `{resolution, guidance}` plus at most ONE subject —
     * `amendment_text` (the stored proposal, byte for byte: it is what will be
     * signed, so it is never trimmed or reflowed here) or `base_link_digest`.
     * Sending both is refused (`wa.resolve_one_subject`), so the type allows one.
     *
     * Written by hand because the generated request has neither field, and so
     * that a refusal reaches the screen as its `reason_id`
     * (`error.details.reason_id` on the agent; `reason_id` on a node) instead of
     * "HTTP 400".
     */
    suspend fun resolveIdentityDeferral(
        deferralId: String,
        resolution: String,
        guidance: String,
        subject: ai.ciris.mobile.shared.approvals.ResolveSubject?,
    ): IdentityResolveData {
        val method = "resolveIdentityDeferral"
        logInfo(method, "Resolving identity deferral: id=$deferralId, resolution=$resolution, subject=${subject?.let { it::class.simpleName }}")
        val body = buildJsonObject {
            put("resolution", JsonPrimitive(resolution))
            put("guidance", JsonPrimitive(guidance))
            when (subject) {
                is ai.ciris.mobile.shared.approvals.ResolveSubject.AmendmentText -> put("amendment_text", JsonPrimitive(subject.text))
                is ai.ciris.mobile.shared.approvals.ResolveSubject.BaseLinkDigest -> put("base_link_digest", JsonPrimitive(subject.digest))
                null -> {}
            }
        }
        val client = agentHttpClient {
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 30_000
                connectTimeoutMillis = 5_000
            }
        }
        try {
            val response = client.post("$baseUrl/v1/wa/deferrals/${deferralId.encodeURLPathPart()}/resolve") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                val refusal = agentRefusal(response.status.value, raw)
                logWarn(method, "refused ${refusal.statusCode} reason_id=${refusal.reasonId ?: "<none>"}")
                throw refusal
            }
            return parseIdentityResolve(raw, deferralId)
        } finally {
            client.close()
        }
    }

    // ===== Config API =====

    /**
     * THE one place a config path is decided, so no caller can aim at the wrong store (CSD-023).
     *
     * WHOSE SETTINGS. Every route goes to the node since 0.6.16, and the node serves `/v1/config` ITSELF (this
     * device's own settings) and does not pass it on: a caller that meant the AI assistant's settings and wrote
     * `/v1/config` got this device's. [ConfigScope.DEVICE] is always [DEVICE_CONFIG_PATH]. [ConfigScope.ASSISTANT]
     * is [AGENT_CONFIG_PATH], which the node passes on (CIRISAgent 3.1), where the probed mode has an assistant;
     * node-only, or an assistant that answered it does not have the route, reads [DEVICE_CONFIG_PATH]. A read and its
     * write go through here, so a write lands where its read came from. [key] null is the list.
     */
    internal fun configPath(scope: ConfigScope, key: String? = null): String {
        val base = if (configAtAssistant(scope)) AGENT_CONFIG_PATH else DEVICE_CONFIG_PATH
        return if (key == null) base else "$base/${key.encodeURLPathPart()}"
    }

    /** [configPath]'s decision: true when the request goes to [AGENT_CONFIG_PATH]. */
    private fun configAtAssistant(scope: ConfigScope): Boolean =
        scope == ConfigScope.ASSISTANT && !isNodeMode() && !agentConfigAbsent

    /**
     * One config request, sent where [configPath] says ([send] is told whether that is [AGENT_CONFIG_PATH], and writes
     * the two URLs as literals so the route checker reads them). With [ConfigScope.ASSISTANT] the 404 of an assistant
     * before 3.1 is learned once and the request is sent again at [DEVICE_CONFIG_PATH]. A 404 at a KEY may be the
     * assistant's own "no such setting", so that 404 is taken as a missing route only when the list route 404s too
     * (a list that exists never does). Before the mode is probed a refused READ falls back without being remembered,
     * as the trust read does; a refused write never does (it would land in the other store).
     */
    private suspend fun configExchange(
        client: io.ktor.client.HttpClient,
        method: String,
        scope: ConfigScope,
        key: String?,
        read: Boolean,
        send: suspend (atAssistant: Boolean) -> io.ktor.client.statement.HttpResponse,
    ): io.ktor.client.statement.HttpResponse {
        if (!configAtAssistant(scope)) return send(false)
        val first = send(true)
        val routeMissing = first.status == HttpStatusCode.NotFound && (
            key == null || client.get("$baseUrl$AGENT_CONFIG_PATH") {
                authHeader()?.let { header("Authorization", it) }
            }.status == HttpStatusCode.NotFound
        )
        return when {
            routeMissing -> {
                agentConfigAbsent = true
                logInfo(method, "$AGENT_CONFIG_PATH: 404 (an assistant before 3.1); using $DEVICE_CONFIG_PATH, this device's settings")
                send(false)
            }
            read && clientMode == null && !first.status.isSuccess() -> send(false)
            else -> first
        }
    }

    /**
     * `GET /v1/config` at [host]: THIS DEVICE's settings (the node's; Config CSD-023 and Transport CSD-031 read them
     * here). The node's and the assistant's shapes differ ([parseConfigListBody]). The AI assistant's settings are
     * [listAssistantConfigs]. Each public function writes its own URLs, so the route checker reads which screen
     * reaches which store; the sending and the parsing are shared.
     */
    suspend fun listConfigs(prefix: String? = null, host: String = baseUrl): ConfigListData =
        configList("listConfigs", prefix) { c ->
            c.get("$host$DEVICE_CONFIG_PATH") {
                authHeader()?.let { header("Authorization", it) }
                prefix?.let { parameter("prefix", it) }
            }
        }

    /** The AI assistant's settings ([ConfigScope.ASSISTANT], [configPath]). No screen reads them today (CSD-023). */
    suspend fun listAssistantConfigs(prefix: String? = null): ConfigListData =
        configList("listAssistantConfigs", prefix) { c ->
            configExchange(c, "listAssistantConfigs", ConfigScope.ASSISTANT, null, read = true) { atAssistant ->
                c.get(if (atAssistant) "$baseUrl$AGENT_CONFIG_PATH" else "$baseUrl$DEVICE_CONFIG_PATH") {
                    authHeader()?.let { header("Authorization", it) }
                    prefix?.let { parameter("prefix", it) }
                }
            }
        }

    private suspend fun configList(
        method: String,
        prefix: String?,
        send: suspend (io.ktor.client.HttpClient) -> io.ktor.client.statement.HttpResponse,
    ): ConfigListData {
        logInfo(method, "Listing configs, prefix=$prefix")
        val client = agentHttpClient {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; isLenient = true }) }
        }
        return try {
            val response = send(client)
            if (!response.status.isSuccess()) {
                logError(method, "API returned non-success status: ${response.status.value}")
                throw answered(response, "API error: HTTP ${response.status.value}")
            }
            val data = parseConfigListBody(response.bodyAsText())
            logInfo(method, "Configs: total=${data.total}")
            data
        } catch (e: Exception) {
            logException(method, e)
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * One of the AI assistant's settings ([ConfigScope.ASSISTANT]: `GET /v1/agent/config/{key}`, or this device's
     * `/v1/config/{key}` node-only or before CIRISAgent 3.1). No screen reads it today; the assistant's raw settings
     * are reached through their own cards (LLM, adapters, interface), CSD-023.
     */
    suspend fun getConfig(key: String): ConfigItemData {
        val method = "getConfig"
        logInfo(method, "Getting config: $key")
        val client = agentHttpClient {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; isLenient = true }) }
        }
        return try {
            val k = key.encodeURLPathPart()
            val response = configExchange(client, method, ConfigScope.ASSISTANT, key, read = true) { atAssistant ->
                client.get(if (atAssistant) "$baseUrl$AGENT_CONFIG_PATH/$k" else "$baseUrl$DEVICE_CONFIG_PATH/$k") {
                    authHeader()?.let { header("Authorization", it) }
                }
            }
            if (!response.status.isSuccess()) {
                logError(method, "API returned non-success status: ${response.status.value}")
                throw answered(response, "API error: HTTP ${response.status.value}")
            }
            val item = parseConfigItemBody(key, response.bodyAsText())
            logInfo(method, "Config retrieved: key=${item.key}")
            item
        } catch (e: Exception) {
            logException(method, e, "key=$key")
            throw e
        } finally {
            client.close()
        }
    }

    suspend fun updateConfig(key: String, value: String, reason: String? = null): ConfigItemData =
        updateConfig(key, JsonPrimitive(value), reason)

    /**
     * `PUT /v1/config/{key}` at [host], THIS DEVICE's setting, with a TYPED value (the node reads booleans and
     * integers without coercion), parsing either server's reply ([parseConfigItemBody], CSD-023 / CSD-031). The AI
     * assistant's are written with [updateAssistantConfig].
     */
    suspend fun updateConfig(
        key: String,
        value: JsonElement,
        reason: String? = null,
        host: String = baseUrl,
    ): ConfigItemData = configPut("updateConfig", key, value, reason) { c, body ->
        c.put("$host$DEVICE_CONFIG_PATH/${key.encodeURLPathPart()}") {
            authHeader()?.let { header("Authorization", it) }
            contentType(ContentType.Application.Json)
            setBody(body)
        }
    }

    /** Write one of the AI assistant's settings where [getConfig] read it ([ConfigScope.ASSISTANT], [configPath]). */
    suspend fun updateAssistantConfig(key: String, value: JsonElement, reason: String? = null): ConfigItemData =
        configPut("updateAssistantConfig", key, value, reason) { c, body ->
            val k = key.encodeURLPathPart()
            configExchange(c, "updateAssistantConfig", ConfigScope.ASSISTANT, key, read = false) { atAssistant ->
                c.put(if (atAssistant) "$baseUrl$AGENT_CONFIG_PATH/$k" else "$baseUrl$DEVICE_CONFIG_PATH/$k") {
                    authHeader()?.let { header("Authorization", it) }
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            }
        }

    private suspend fun configPut(
        method: String,
        key: String,
        value: JsonElement,
        reason: String?,
        send: suspend (io.ktor.client.HttpClient, String) -> io.ktor.client.statement.HttpResponse,
    ): ConfigItemData {
        logInfo(method, "Updating config: $key")
        val client = agentHttpClient {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; isLenient = true }) }
        }
        return try {
            val body = buildJsonObject {
                put("value", value)
                reason?.let { put("reason", JsonPrimitive(it)) }
            }.toString()
            val response = send(client, body)
            if (!response.status.isSuccess()) {
                logError(method, "API returned non-success status: ${response.status.value}")
                throw answered(response, "API error: HTTP ${response.status.value}")
            }
            val item = parseConfigItemBody(key, response.bodyAsText())
            logInfo(method, "Config updated: key=${item.key}")
            item
        } catch (e: Exception) {
            logException(method, e, "key=$key")
            throw e
        } finally {
            client.close()
        }
    }

    /** `DELETE /v1/config/{key}` at [host]: THIS DEVICE's setting (This node › Config, CSD-023). */
    suspend fun deleteConfig(key: String, host: String = baseUrl) {
        val method = "deleteConfig"
        logInfo(method, "Deleting config: $key at $host")
        val client = agentHttpClient {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; isLenient = true }) }
        }
        try {
            val response = client.delete("$host$DEVICE_CONFIG_PATH/${key.encodeURLPathPart()}") {
                authHeader()?.let { header("Authorization", it) }
            }
            if (!response.status.isSuccess()) {
                logError(method, "API returned non-success status: ${response.status.value}")
                throw answered(response, "API error: HTTP ${response.status.value}")
            }
            logInfo(method, "Config deleted: key=$key")
        } catch (e: Exception) {
            logException(method, e, "key=$key")
            throw e
        } finally {
            client.close()
        }
    }

    // ===== Consent API =====

    suspend fun getConsentStatus(): ConsentStatusData? {
        val method = "getConsentStatus"
        logInfo(method, "Fetching consent status")

        return try {
            val response = consentApi.getConsentStatusV1ConsentStatusGet(authHeader())
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            if (!body.hasConsent) {
                logInfo(method, "No consent record exists")
                return null
            }

            logInfo(method, "Consent status: stream=${body.stream}, expiresAt=${body.expiresAt}")

            ConsentStatusData(
                hasConsent = body.hasConsent,
                userId = body.userId,
                stream = body.stream,
                grantedAt = body.grantedAt,
                expiresAt = body.expiresAt
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    suspend fun getConsentStreams(): ConsentStreamsData {
        val method = "getConsentStreams"
        logInfo(method, "Fetching consent streams")

        return try {
            val response = consentApi.getConsentStreamsV1ConsentStreamsGet()
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            logInfo(method, "Consent streams: ${body.streams.size} available, default=${body.default}")

            ConsentStreamsData(
                streams = body.streams.mapValues { (_, metadata) ->
                    StreamMetadataData(
                        name = metadata.name,
                        description = metadata.description,
                        durationDays = metadata.durationDays,
                        autoForget = metadata.autoForget ?: false,
                        learningEnabled = metadata.learningEnabled ?: false,
                        identityRemoved = metadata.identityRemoved ?: false,
                        requiresCategories = metadata.requiresCategories ?: false
                    )
                },
                default = body.default
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Change the person's consent stream, or ask for a partnership (stream `partnered`). [stream] and [categories] go out in
     * the AI assistant's own spelling: one that this app doesn't know must not be sent as another, or left out.
     */
    suspend fun grantConsent(stream: String, categories: List<String> = emptyList()) {
        val method = "grantConsent"
        logInfo(method, "POST $baseUrl/v1/consent/grant stream=$stream categories=$categories")
        val client = federationHttpClient()
        try {
            val response = client.post("$baseUrl/v1/consent/grant") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("user_id", "current_user") // required, and replaced by the session's own
                    put("stream", stream)
                    put("categories", JsonArray(categories.map(::JsonPrimitive)))
                }.toString())
            }
            if (!response.status.isSuccess()) throw answered(response, "API error: HTTP ${response.status.value}")
        } catch (e: Exception) {
            logException(method, e, "stream=$stream")
            throw e
        } finally {
            client.close()
        }
    }

    suspend fun getConsentImpact(): ConsentImpactReportData {
        val method = "getConsentImpact"
        logInfo(method, "Fetching consent impact")

        return try {
            val response = consentApi.getImpactReportV1ConsentImpactGet(authHeader())
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            logInfo(method, "Impact: interactions=${body.totalInteractions}, patterns=${body.patternsContributed}, helped=${body.usersHelped}")

            ConsentImpactReportData(
                userId = body.userId,
                totalInteractions = body.totalInteractions,
                patternsContributed = body.patternsContributed,
                usersHelped = body.usersHelped,
                impactScore = body.impactScore
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    suspend fun getConsentAudit(limit: Int = 100): List<ConsentAuditEntryApiData> {
        val method = "getConsentAudit"
        logInfo(method, "Fetching consent audit, limit=$limit")

        return try {
            val response = consentApi.getAuditTrailV1ConsentAuditGet(limit, authHeader())
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            logInfo(method, "Audit entries: ${body.size}")

            body.map { entry ->
                ConsentAuditEntryApiData(
                    entryId = entry.entryId,
                    userId = entry.userId,
                    timestamp = entry.timestamp.toString(),
                    previousStream = entry.previousStream.value,
                    newStream = entry.newStream.value,
                    initiatedBy = entry.initiatedBy,
                    reason = entry.reason
                )
            }
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    suspend fun getPartnershipStatus(): PartnershipStatusData {
        val method = "getPartnershipStatus"
        logInfo(method, "Fetching partnership status")

        return try {
            val response = consentApi.checkPartnershipStatusV1ConsentPartnershipStatusGet(authHeader())
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            logInfo(method, "Partnership status: ${body.partnershipStatus}")

            PartnershipStatusData(
                status = body.partnershipStatus,
                requestedAt = null,
                decidedAt = null,
                reason = body.message
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    // ===== Extended System API =====

    /**
     * The node's OWN home directory, from `/v1/setup/status`'s `claim_pin_file`.
     *
     * Its parent is the home. Asked rather than inferred because the client is
     * not always the process that started the node: over `CIRIS_API_URL`, or
     * behind a launcher with its own `CIRIS_HOME`, reconstructing the backend's
     * `get_ciris_home()` from THIS process's environment names an unrelated
     * installation. `PythonRuntime.desktop` already treats the declared path as
     * authoritative for the claim PIN; a destructive reset has strictly more
     * reason to (CIRISClient#9).
     *
     * A narrow scrape rather than a model bind, matching that precedent: this
     * runs against a node that may be mid-boot, and a strict decode failure must
     * not cost the answer. Null when the node does not declare one — the caller
     * then falls back to the guess, which is where it was before.
     */
    /**
     * WHAT THIS NODE DECLARES IT CAN DO — `GET {nodeUrl}/v1/federation/conformance`.
     *
     * Returns [NodeCapabilities.UNDECLARED] for every node that does not carry a
     * `capabilities` array, which today is all of them: the declaration is
     * CIRISServer#499 and the registry fold is what will populate it. Undeclared
     * is NOT absent — see [CapabilityState] — so the UI says the node has not
     * told us rather than hiding a surface a newer node will serve.
     *
     * A NARROW SCRAPE, deliberately, like the other raw reads in this file. The
     * generated SDK binds a conformance model that predates this field, and a
     * strict decode failing on an unknown shape would turn "the node declared
     * something we do not parse" into "the node declared nothing" — the exact
     * collapse this three-state model exists to prevent.
     *
     * Never throws. A node that is down, slow, or serving an older conformance
     * document is undeclared, which is the honest reading of all three.
     */
    /**
     * Look an agent build up in the registry — `GET {nodeUrl}/v1/registry/lookup?agent_hash=`.
     *
     * CIRISPortal's `/verify`, served by a canonical node once CIRISRegistry
     * folds in. GATED BY THE CALLER on [Capability.REGISTRY_LOOKUP]: no node
     * released today serves this, and calling it anyway would turn a missing
     * capability into a connection error the operator has to interpret.
     *
     * The outcomes are kept apart deliberately. `found: false` is the
     * registry ANSWERING that it holds no record — actionable. A transport
     * failure is not an answer, and rendering it as "not registered" tells
     * someone an unverified build was checked and cleared. A 404 is the device
     * saying that it does not do this, and a 429 is the AI assistant's rate
     * limiter: both answers, neither about the build (CIRISClient#699).
     */
    suspend fun lookupAgentHash(
        agentHash: String,
        nodeUrl: String,
    ): ai.ciris.mobile.shared.models.capability.LookupResult {
        val method = "lookupAgentHash"
        val client = agentHttpClient {
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 10_000
                connectTimeoutMillis = 5_000
            }
        }
        val body = try {
            val resp = client.get("$nodeUrl/v1/registry/lookup") {
                url.parameters.append("agent_hash", agentHash)
            }
            if (!resp.status.isSuccess()) {
                logInfo(method, "registry lookup -> HTTP ${resp.status.value}")
                return when (resp.status.value) {
                    404 -> ai.ciris.mobile.shared.models.capability.LookupResult.NotServed
                    429 -> ai.ciris.mobile.shared.models.capability.LookupResult.TooManyRequests
                    else -> ai.ciris.mobile.shared.models.capability.LookupResult.Unavailable("HTTP ${resp.status.value}")
                }
            }
            resp.bodyAsText()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logInfo(method, "registry lookup unreachable: ${e.message?.take(80)}")
            return ai.ciris.mobile.shared.models.capability.LookupResult.Unavailable(
                e.message?.take(120) ?: "the registry could not be reached"
            )
        } finally {
            client.close()
        }

        if (Regex("\"found\"\\s*:\\s*false").containsMatchIn(body)) {
            return ai.ciris.mobile.shared.models.capability.LookupResult.NotFound
        }
        // SNAKE CASE FIRST. The checked-in OpenAPI schemas are snake_case
        // throughout and this request itself sends `agent_hash`; the Portal's
        // TypeScript interface is camelCase because Next.js maps it. Reading
        // only camelCase silently dropped the type, timestamp and attestation
        // flag — and substituted the QUERIED hash for the returned one, which
        // would have displayed the hash the operator typed as though the
        // registry had confirmed it (Codex, PR #20).
        fun str(vararg names: String): String {
            for (n in names) {
                Regex("\"$n\"\\s*:\\s*\"([^\"]*)\"").find(body)?.let { return it.groupValues[1] }
            }
            return ""
        }
        val raw = str("status", "agent_status")
        val returnedHash = str("agent_hash", "agentHash")
        // THE REGISTRY MUST SAY WHICH HASH IT VERIFIED. The guard was `raw AND
        // hash both blank`, so a record carrying a status but no hash passed —
        // and the fallback then displayed the hash the OPERATOR TYPED as though
        // the registry had returned it (Codex, PR #20). On a revocation check
        // that is the worst possible lie: it shows their input confirmed.
        // AND IT MUST BE THE HASH WE ASKED ABOUT. Rejecting only a blank one
        // still accepted a record for a DIFFERENT build and showed its verdict
        // beside the operator's query — and hashes are long and visually similar,
        // so displaying the returned value is not enough to catch it
        // (Codex, PR #20).
        if (returnedHash.isNotBlank() &&
            !returnedHash.equals(agentHash.trim(), ignoreCase = true)
        ) {
            logInfo(method, "registry answered for a different hash than asked")
            return ai.ciris.mobile.shared.models.capability.LookupResult.Unavailable(
                "the node answered about a different build than the one asked about",
                answered = true,
            )
        }
        if (returnedHash.isBlank()) {
            logInfo(method, "registry returned a record without a hash — not rendering it as an answer")
            return ai.ciris.mobile.shared.models.capability.LookupResult.Unavailable(
                "the node returned a record without the hash it verified",
                answered = true,
            )
        }
        if (raw.isBlank()) {
            // A 200 we cannot read is not a verdict. Same rule as the status enum.
            return ai.ciris.mobile.shared.models.capability.LookupResult.Unavailable(
                "the node returned a record this client could not read",
                answered = true,
            )
        }
        return ai.ciris.mobile.shared.models.capability.LookupResult.Found(
            ai.ciris.mobile.shared.models.capability.AgentRecord(
                // The RETURNED hash. No fallback to the queried value exists
                // any more — its absence is handled above as Unavailable.
                agentHash = returnedHash,
                agentType = str("agent_type", "agentType"),
                version = str("version"),
                status = ai.ciris.mobile.shared.models.capability.AgentStatus.fromWire(raw),
                rawStatus = raw,
                registeredAt = str("registered_at", "registeredAt"),
                hasAttestation = Regex("\"(has_attestation|hasAttestation)\"\\s*:\\s*true")
                    .containsMatchIn(body),
            )
        )
    }

    suspend fun getNodeCapabilities(
        nodeUrl: String,
    ): ai.ciris.mobile.shared.models.capability.NodeCapabilities = try {
        val client = agentHttpClient {
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 5_000
                connectTimeoutMillis = 3_000
            }
        }
        val body = try {
            val resp = client.get("$nodeUrl/v1/federation/conformance")
            // A 404 or 500 STILL HAS A BODY, and that body has no capabilities
            // array — so reading it fell through to UNDECLARED and told the
            // operator their node predates the declaration. The thrown path was
            // fixed and this one was not (Codex, PR #20): same false version
            // diagnosis, reached by a status code instead of an exception.
            if (!resp.status.isSuccess()) {
                logInfo("getNodeCapabilities", "conformance -> HTTP ${resp.status.value} at $nodeUrl")
                return ai.ciris.mobile.shared.models.capability.NodeCapabilities.UNREACHABLE
            }
            resp.bodyAsText()
        } finally {
            client.close()
        }
        // ONE READER FOR THE WHOLE CONTRACT — see CapabilityWire, which
        // enumerates every wire shape and is the reference CIRISServer and
        // CIRISAgent read. A second parser here would be a second opinion about
        // what silence means, which is the thing that keeps going wrong.
        val wire = ai.ciris.mobile.shared.models.capability.CapabilityWire
        wire.parse(body, wire.FIELD_CONFERRED).copy(
            features = wire.parse(body, wire.FIELD_FEATURES).declared,
            edition = ai.ciris.mobile.shared.models.capability.NodeEdition.fromConformance(body),
        )
    } catch (e: kotlinx.coroutines.CancellationException) {
        // Structured concurrency: a cancelled probe must die, not publish state.
        throw e
    } catch (e: Exception) {
        // COULD NOT ASK — not "the node is old". Mapping this to UNDECLARED made
        // the UI tell an operator with a dropped connection that their current
        // node predates capability declarations (Codex, PR #20).
        logInfo("getNodeCapabilities", "conformance unreadable at $nodeUrl: ${e.message?.take(80)}")
        ai.ciris.mobile.shared.models.capability.NodeCapabilities.UNREACHABLE
    }

    suspend fun getNodeHomePath(nodeUrl: String = LOCAL_NODE_URL): String? = runCatching {
        // A short-lived client, as the other raw scrapes in this file do: the
        // generated setup API binds a model that does not carry claim_pin_file.
        val client = agentHttpClient {
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 5_000
                connectTimeoutMillis = 3_000
            }
        }
        // try/finally, NOT `client.use { }`: on wasmJs the `use` that resolves here
        // is not an inline suspend context, so the call inside it is "Suspension
        // functions can only be called within coroutine body" and :shared fails
        // to compile for that target -- while desktop compiled clean. Every other
        // raw scrape in this file closes its client this way.
        val body = try {
            client.get("$nodeUrl/v1/setup/status").bodyAsText()
        } finally {
            client.close()
        }
        Regex("\"claim_pin_file\"\\s*:\\s*\"([^\"]+)\"")
            .find(body)?.groupValues?.get(1)
            ?.let { it.substringBeforeLast('/', "").ifBlank { null } }
    }.getOrNull()

    /**
     * The cohort scopes this node's claim routes accept, widest last —
     * `GET {nodeUrl}/v1/setup/status` → `data.cohort_scopes` (CIRISServer#666,
     * 0.5.242: self, family, community, affiliations, species, biosphere,
     * federation).
     *
     * A narrow scrape, like [nodeHome]'s: null when the node does not declare
     * the list (an older node) or cannot be read, and the caller offers the
     * three scopes older nodes accept.
     */
    suspend fun getNodeCohortScopes(nodeUrl: String = LOCAL_NODE_URL): List<String>? = runCatching {
        val client = agentHttpClient {
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 5_000
                connectTimeoutMillis = 3_000
            }
        }
        val body = try {
            client.get("$nodeUrl/v1/setup/status").bodyAsText()
        } finally {
            client.close()
        }
        val root = jsonConfig.parseToJsonElement(body).jsonObject
        val data = root["data"]?.jsonObject ?: root
        (data["cohort_scopes"] as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.takeIf { s -> s.isNotBlank() } }
    }.getOrNull()

    suspend fun getSystemHealth(): SystemHealthData {
        val method = "getSystemHealth"
        // Per-poll fetch (every 30s) — debug; the INFO line below fires only when
        // something is actually wrong, so a steady status=ok node doesn't spam.
        logDebug(method, "Fetching system health")

        return try {
            // Use direct HTTP call to properly parse warnings
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
            }

            val response = client.get("$baseUrl/v1/system/health") {
                authHeader()?.let { header("Authorization", it) }
            }

            if (response.status != HttpStatusCode.OK) {
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val jsonText = response.bodyAsText()
            val json = Json.parseToJsonElement(jsonText).jsonObject
            val data = json["data"]?.jsonObject ?: throw RuntimeException("API returned null data")

            val status = data["status"]?.jsonPrimitive?.content ?: "unknown"
            val cognitiveState = data["cognitive_state"]?.jsonPrimitive?.contentOrNull

            val warnings = parseWarnings(data)

            // Parse degraded_mode flag
            val degradedMode = data["degraded_mode"]?.jsonPrimitive?.boolean ?: false

            // Only surface at INFO when something is actually wrong (status not
            // ok, degraded mode, or warnings present). A steady "status=ok" every
            // 30s is noise → debug.
            val healthMsg = "System health: status=$status, cognitiveState=$cognitiveState, warnings=${warnings.size}, degradedMode=$degradedMode"
            if (status != "ok" || degradedMode || warnings.isNotEmpty()) {
                logInfo(method, healthMsg)
            } else {
                logDebug(method, healthMsg)
            }

            SystemHealthData(
                status = status,
                cognitiveState = cognitiveState,
                warnings = warnings,
                degradedMode = degradedMode
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    suspend fun getTools(): ToolsResult {
        val method = "getTools"
        logInfo(method, "Fetching available tools")

        return try {
            // Use direct HTTP call to parse the tools response properly
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
            }

            val response = client.get("$baseUrl/v1/system/tools") {
                authHeader()?.let { header("Authorization", it) }
            }

            if (response.status != HttpStatusCode.OK) {
                logError(method, "API returned non-success status: ${response.status}")
                client.close()
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val jsonString = response.bodyAsText()
            client.close()

            val result = parseToolsBody(jsonString)
            logInfo(method, "Loaded ${result.tools.size} tools from ${result.providerCount} providers")
            result
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    suspend fun getUnifiedTelemetry(): UnifiedTelemetryData {
        val method = "getUnifiedTelemetry"
        logInfo(method, "Fetching unified telemetry")

        return try {
            // Use telemetry overview instead since unified returns kotlin.Any
            val response = telemetryApi.getTelemetryOverviewV1TelemetryOverviewGet(authHeader())
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            // From the body itself: a member that was not sent stays null, never a 0.
            val data = ai.ciris.mobile.shared.models.parseTelemetryOverview(response.response.bodyAsText())

            logInfo(method, "Telemetry: uptime=${data.uptimeSeconds}s, state=${data.cognitiveState}, " +
                    "services=${data.healthyServices}/${data.totalServices}, " +
                    "cpu=${data.cpuPercent}%, memory=${data.memoryMb}MB, disk=${data.diskUsedMb}MB")

            UnifiedTelemetryData(
                overview = data,
                services = emptyMap() // Not available from overview
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * `GET /v1/agent/channels`. THROWS on a failed read: it used to turn a 403
     * or a 500 into an empty list, which the System screen drew as "no
     * channels" (CSD-025). [ReadFailure.of] classifies what it throws.
     */
    suspend fun getChannelsOrThrow(): ChannelsData {
        val method = "getChannelsOrThrow"
        logInfo(method, "Fetching channels")
        val authHeaderValue = accessToken?.let { "Bearer $it" }
        val response = agentApi.getChannelsV1AgentChannelsGet(authHeaderValue)
        if (!response.success) {
            logWarn(method, "channels read failed: HTTP ${response.status}")
            throw answered(response, "API error: HTTP ${response.status}")
        }
        val channels = ai.ciris.mobile.shared.models.parseAgentChannels(response.response.bodyAsText())
        logInfo(method, "Fetched ${channels.size} channels")
        return ChannelsData(channels = channels)
    }


    // ===== LLM Bus API =====

    /**
     * Get LLM Bus status including distribution strategy and aggregate metrics.
     * Returns bus health, provider counts, circuit breaker summary.
     */
    /**
     * Per-bus telemetry snapshot for the 6 CIRIS buses, from
     * ``/v1/telemetry/unified?category=buses``. Returns a map keyed by
     * the bus name used in the backend (``llm_bus``, ``memory_bus``,
     * ``communication_bus``, ``wise_bus``, ``tool_bus``,
     * ``runtime_control_bus``). Each value holds the few fields the FG
     * detail panel renders — bounded shape, no speculative properties.
     *
     * Used by the cell viz's BusArc panel to light up non-LLM buses;
     * LLM has its own richer endpoint (``getLlmProviders``).
     */
    suspend fun getBusTelemetry(): Map<String, ai.ciris.mobile.shared.models.BusTelemetrySnapshot> {
        val method = "getBusTelemetry"
        val url = "$baseUrl/v1/telemetry/unified?category=buses&view=operational"
        logDebug(method, "GET $url")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 10000
                connectTimeoutMillis = 5000
            }
        }
        return try {
            val response = client.get(url) {
                authHeader()?.let { header("Authorization", it) }
            }
            if (!response.status.isSuccess()) {
                throw answered(response, "Bus telemetry failed: ${response.status}")
            }
            val body = response.bodyAsText()
            val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            val parsed = json.parseToJsonElement(body).jsonObject
            // Unified can be wrapped in ``data`` envelope or flat; accept both.
            val svcMap = (parsed["data"]?.jsonObject ?: parsed)["services"]?.jsonObject
                ?: return emptyMap()
            svcMap.entries.mapNotNull { (key, value) ->
                if (!key.endsWith("_bus")) return@mapNotNull null
                val obj = value.jsonObject
                // Null for a bus the AI assistant has no numbers of: the others' numbers stand all the same.
                val custom = obj["custom_metrics"] as? kotlinx.serialization.json.JsonObject
                key to ai.ciris.mobile.shared.models.BusTelemetrySnapshot(
                    healthy = obj["healthy"]?.jsonPrimitive?.booleanOrNull ?: true,
                    messagesSent = custom?.get("messages_sent")?.jsonPrimitive?.longOrNull
                        ?: obj["requests_handled"]?.jsonPrimitive?.longOrNull,
                    averageLatencyMs = custom?.get("average_latency_ms")?.jsonPrimitive?.doubleOrNull,
                    queueDepth = custom?.get("queue_depth")?.jsonPrimitive?.intOrNull,
                    errorsLastHour = custom?.get("errors_last_hour")?.jsonPrimitive?.intOrNull
                        ?: obj["error_count"]?.jsonPrimitive?.intOrNull,
                )
            }.toMap()
        } catch (e: Exception) {
            logException(method, e, "url=$url")
            throw e
        } finally {
            client.close()
        }
    }

    suspend fun getLlmBusStatus(): ai.ciris.mobile.shared.models.LlmBusStatus {
        val method = "getLlmBusStatus"
        val url = "$baseUrl/v1/system/llm/status"
        logInfo(method, "GET $url")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 10000
                    connectTimeoutMillis = 5000
                }
            }

            val response = client.get(url) {
                authHeader()?.let { header("Authorization", it) }
            }

            if (!response.status.isSuccess()) {
                client.close()
                throw answered(response, "LLM Bus status failed: ${response.status}")
            }

            val body = response.bodyAsText()
            client.close()
            logDebug(method, "Response body: ${body.length} characters")

            val json = Json { ignoreUnknownKeys = true }
            val parsed = json.parseToJsonElement(body).jsonObject
            val data = parsed["data"]?.jsonObject ?: throw RuntimeException("No data in response")

            ai.ciris.mobile.shared.models.LlmBusStatus(
                distributionStrategy = when (data["distribution_strategy"]?.jsonPrimitive?.content) {
                    "round_robin" -> ai.ciris.mobile.shared.models.DistributionStrategy.ROUND_ROBIN
                    "latency_based" -> ai.ciris.mobile.shared.models.DistributionStrategy.LATENCY_BASED
                    "random" -> ai.ciris.mobile.shared.models.DistributionStrategy.RANDOM
                    "least_loaded" -> ai.ciris.mobile.shared.models.DistributionStrategy.LEAST_LOADED
                    else -> ai.ciris.mobile.shared.models.DistributionStrategy.LATENCY_BASED
                },
                totalRequests = data["total_requests"]?.jsonPrimitive?.intOrNull,
                failedRequests = data["failed_requests"]?.jsonPrimitive?.intOrNull,
                averageLatencyMs = data["average_latency_ms"]?.jsonPrimitive?.doubleOrNull?.toFloat(),
                errorRate = data["error_rate"]?.jsonPrimitive?.doubleOrNull?.toFloat(),
                providersTotal = data["providers_total"]?.jsonPrimitive?.intOrNull,
                providersAvailable = data["providers_available"]?.jsonPrimitive?.intOrNull,
                providersRateLimited = data["providers_rate_limited"]?.jsonPrimitive?.intOrNull,
                circuitBreakersClosed = data["circuit_breakers_closed"]?.jsonPrimitive?.intOrNull,
                circuitBreakersOpen = data["circuit_breakers_open"]?.jsonPrimitive?.intOrNull,
                circuitBreakersHalfOpen = data["circuit_breakers_half_open"]?.jsonPrimitive?.intOrNull,
                uptimeSeconds = data["uptime_seconds"]?.jsonPrimitive?.doubleOrNull?.toFloat(),
                timestamp = data["timestamp"]?.jsonPrimitive?.contentOrNull
            )
        } catch (e: Exception) {
            logException(method, e, "url=$url")
            throw e
        }
    }

    /**
     * Get all LLM providers with their status, metrics, and circuit breaker state.
     */
    suspend fun getLlmProviders(): List<ai.ciris.mobile.shared.models.LlmProviderStatus> {
        val method = "getLlmProviders"
        val url = "$baseUrl/v1/system/llm/providers"
        logInfo(method, "GET $url")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 10000
                    connectTimeoutMillis = 5000
                }
            }

            val response = client.get(url) {
                authHeader()?.let { header("Authorization", it) }
            }

            if (!response.status.isSuccess()) {
                client.close()
                throw answered(response, "LLM providers failed: ${response.status}")
            }

            val body = response.bodyAsText()
            client.close()
            logDebug(method, "Response body: ${body.length} characters")

            val json = Json { ignoreUnknownKeys = true }
            val parsed = json.parseToJsonElement(body).jsonObject
            val data = parsed["data"]?.jsonObject ?: throw RuntimeException("No data in response")
            val providers = data["providers"]?.jsonArray ?: emptyList()

            providers.map { providerJson ->
                val p = providerJson.jsonObject
                val metrics = p["metrics"]?.jsonObject
                val cb = p["circuit_breaker"]?.jsonObject
                val cbConfig = cb?.get("config")?.jsonObject

                ai.ciris.mobile.shared.models.LlmProviderStatus(
                    name = p["name"]?.jsonPrimitive?.content ?: "Unknown",
                    healthy = p["healthy"]?.jsonPrimitive?.boolean ?: false,
                    enabled = p["enabled"]?.jsonPrimitive?.boolean ?: true,
                    priority = when (p["priority"]?.jsonPrimitive?.content) {
                        "critical" -> ai.ciris.mobile.shared.models.ProviderPriority.CRITICAL
                        "high" -> ai.ciris.mobile.shared.models.ProviderPriority.HIGH
                        "normal" -> ai.ciris.mobile.shared.models.ProviderPriority.NORMAL
                        "low" -> ai.ciris.mobile.shared.models.ProviderPriority.LOW
                        "fallback" -> ai.ciris.mobile.shared.models.ProviderPriority.FALLBACK
                        else -> ai.ciris.mobile.shared.models.ProviderPriority.NORMAL
                    },
                    metrics = ai.ciris.mobile.shared.models.ProviderMetrics(
                        totalRequests = metrics?.get("total_requests")?.jsonPrimitive?.intOrNull ?: 0,
                        failedRequests = metrics?.get("failed_requests")?.jsonPrimitive?.intOrNull ?: 0,
                        failureRate = metrics?.get("failure_rate")?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0.0f,
                        averageLatencyMs = metrics?.get("average_latency_ms")?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0.0f,
                        consecutiveFailures = metrics?.get("consecutive_failures")?.jsonPrimitive?.intOrNull ?: 0,
                        lastRequestTime = metrics?.get("last_request_time")?.jsonPrimitive?.contentOrNull,
                        lastFailureTime = metrics?.get("last_failure_time")?.jsonPrimitive?.contentOrNull,
                        isRateLimited = metrics?.get("is_rate_limited")?.jsonPrimitive?.boolean ?: false,
                        rateLimitCooldownRemainingSeconds = metrics?.get("rate_limit_cooldown_remaining_seconds")?.jsonPrimitive?.doubleOrNull?.toFloat()
                    ),
                    circuitBreaker = ai.ciris.mobile.shared.models.CircuitBreakerStatus(
                        state = when (cb?.get("state")?.jsonPrimitive?.content) {
                            "closed" -> ai.ciris.mobile.shared.models.CircuitBreakerState.CLOSED
                            "open" -> ai.ciris.mobile.shared.models.CircuitBreakerState.OPEN
                            "half_open" -> ai.ciris.mobile.shared.models.CircuitBreakerState.HALF_OPEN
                            else -> ai.ciris.mobile.shared.models.CircuitBreakerState.CLOSED
                        },
                        failureCount = cb?.get("failure_count")?.jsonPrimitive?.intOrNull ?: 0,
                        successCount = cb?.get("success_count")?.jsonPrimitive?.intOrNull ?: 0,
                        totalCalls = cb?.get("total_calls")?.jsonPrimitive?.intOrNull ?: 0,
                        totalFailures = cb?.get("total_failures")?.jsonPrimitive?.intOrNull ?: 0,
                        totalSuccesses = cb?.get("total_successes")?.jsonPrimitive?.intOrNull ?: 0,
                        successRate = cb?.get("success_rate")?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 1.0f,
                        consecutiveFailures = cb?.get("consecutive_failures")?.jsonPrimitive?.intOrNull ?: 0,
                        recoveryAttempts = cb?.get("recovery_attempts")?.jsonPrimitive?.intOrNull ?: 0,
                        stateTransitions = cb?.get("state_transitions")?.jsonPrimitive?.intOrNull ?: 0,
                        timeInOpenStateSeconds = cb?.get("time_in_open_state_seconds")?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0.0f,
                        lastFailureAgeSeconds = cb?.get("last_failure_age_seconds")?.jsonPrimitive?.doubleOrNull?.toFloat(),
                        config = ai.ciris.mobile.shared.models.CircuitBreakerConfig(
                            failureThreshold = cbConfig?.get("failure_threshold")?.jsonPrimitive?.intOrNull ?: 5,
                            recoveryTimeoutSeconds = cbConfig?.get("recovery_timeout_seconds")?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 10.0f,
                            successThreshold = cbConfig?.get("success_threshold")?.jsonPrimitive?.intOrNull ?: 3,
                            timeoutDurationSeconds = cbConfig?.get("timeout_duration_seconds")?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 30.0f
                        )
                    )
                )
            }
        } catch (e: Exception) {
            logException(method, e, "url=$url")
            throw e
        }
    }

    /**
     * Update the LLM Bus distribution strategy.
     */
    suspend fun updateLlmDistributionStrategy(strategy: ai.ciris.mobile.shared.models.DistributionStrategy): ai.ciris.mobile.shared.models.DistributionStrategyUpdateResponse {
        val method = "updateLlmDistributionStrategy"
        val url = "$baseUrl/v1/system/llm/distribution"
        logInfo(method, "PUT $url strategy=${strategy.name.lowercase()}")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 10000
                    connectTimeoutMillis = 5000
                }
            }

            val response = client.put(url) {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("strategy", strategy.name.lowercase())
                })
            }

            if (!response.status.isSuccess()) {
                client.close()
                throw answered(response, "Update distribution strategy failed: ${response.status}")
            }

            val body = response.bodyAsText()
            client.close()
            logDebug(method, "Response body: ${body.length} characters")

            val json = Json { ignoreUnknownKeys = true }
            val parsed = json.parseToJsonElement(body).jsonObject
            val data = parsed["data"]?.jsonObject ?: throw RuntimeException("No data in response")

            ai.ciris.mobile.shared.models.DistributionStrategyUpdateResponse(
                success = data["success"]?.jsonPrimitive?.boolean ?: false,
                previousStrategy = data["previous_strategy"]?.jsonPrimitive?.content ?: "",
                newStrategy = data["new_strategy"]?.jsonPrimitive?.content ?: "",
                message = data["message"]?.jsonPrimitive?.content ?: ""
            )
        } catch (e: Exception) {
            logException(method, e, "url=$url")
            throw e
        }
    }

    /**
     * Reset a circuit breaker for a specific provider.
     */
    suspend fun resetLlmCircuitBreaker(providerName: String, force: Boolean = false): ai.ciris.mobile.shared.models.CircuitBreakerResetResponse {
        val method = "resetLlmCircuitBreaker"
        val url = "$baseUrl/v1/system/llm/providers/$providerName/circuit-breaker/reset"
        logInfo(method, "POST $url force=$force")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 10000
                    connectTimeoutMillis = 5000
                }
            }

            val response = client.post(url) {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("force", force)
                })
            }

            if (!response.status.isSuccess()) {
                client.close()
                throw answered(response, "Reset circuit breaker failed: ${response.status}")
            }

            val body = response.bodyAsText()
            client.close()
            logDebug(method, "Response body: ${body.length} characters")

            val json = Json { ignoreUnknownKeys = true }
            val parsed = json.parseToJsonElement(body).jsonObject
            val data = parsed["data"]?.jsonObject ?: throw RuntimeException("No data in response")

            ai.ciris.mobile.shared.models.CircuitBreakerResetResponse(
                success = data["success"]?.jsonPrimitive?.boolean ?: false,
                providerName = data["provider_name"]?.jsonPrimitive?.content ?: providerName,
                previousState = data["previous_state"]?.jsonPrimitive?.content ?: "",
                newState = data["new_state"]?.jsonPrimitive?.content ?: "",
                message = data["message"]?.jsonPrimitive?.content ?: ""
            )
        } catch (e: Exception) {
            logException(method, e, "url=$url")
            throw e
        }
    }

    /**
     * Update circuit breaker configuration for a specific provider.
     */
    suspend fun updateLlmCircuitBreakerConfig(
        providerName: String,
        failureThreshold: Int? = null,
        recoveryTimeoutSeconds: Float? = null,
        successThreshold: Int? = null,
        timeoutDurationSeconds: Float? = null
    ): ai.ciris.mobile.shared.models.CircuitBreakerConfigUpdateResponse {
        val method = "updateLlmCircuitBreakerConfig"
        val url = "$baseUrl/v1/system/llm/providers/$providerName/circuit-breaker/config"
        logInfo(method, "PUT $url")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 10000
                    connectTimeoutMillis = 5000
                }
            }

            val response = client.put(url) {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    failureThreshold?.let { put("failure_threshold", it) }
                    recoveryTimeoutSeconds?.let { put("recovery_timeout_seconds", it) }
                    successThreshold?.let { put("success_threshold", it) }
                    timeoutDurationSeconds?.let { put("timeout_duration_seconds", it) }
                })
            }

            if (!response.status.isSuccess()) {
                client.close()
                throw answered(response, "Update circuit breaker config failed: ${response.status}")
            }

            val body = response.bodyAsText()
            client.close()
            logDebug(method, "Response body: ${body.length} characters")

            val json = Json { ignoreUnknownKeys = true }
            val parsed = json.parseToJsonElement(body).jsonObject
            val data = parsed["data"]?.jsonObject ?: throw RuntimeException("No data in response")

            val prevConfig = data["previous_config"]?.jsonObject
            val newConfig = data["new_config"]?.jsonObject

            ai.ciris.mobile.shared.models.CircuitBreakerConfigUpdateResponse(
                success = data["success"]?.jsonPrimitive?.boolean ?: false,
                providerName = data["provider_name"]?.jsonPrimitive?.content ?: providerName,
                previousConfig = ai.ciris.mobile.shared.models.CircuitBreakerConfig(
                    failureThreshold = prevConfig?.get("failure_threshold")?.jsonPrimitive?.intOrNull ?: 5,
                    recoveryTimeoutSeconds = prevConfig?.get("recovery_timeout_seconds")?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 10.0f,
                    successThreshold = prevConfig?.get("success_threshold")?.jsonPrimitive?.intOrNull ?: 3,
                    timeoutDurationSeconds = prevConfig?.get("timeout_duration_seconds")?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 30.0f
                ),
                newConfig = ai.ciris.mobile.shared.models.CircuitBreakerConfig(
                    failureThreshold = newConfig?.get("failure_threshold")?.jsonPrimitive?.intOrNull ?: 5,
                    recoveryTimeoutSeconds = newConfig?.get("recovery_timeout_seconds")?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 10.0f,
                    successThreshold = newConfig?.get("success_threshold")?.jsonPrimitive?.intOrNull ?: 3,
                    timeoutDurationSeconds = newConfig?.get("timeout_duration_seconds")?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 30.0f
                ),
                message = data["message"]?.jsonPrimitive?.content ?: ""
            )
        } catch (e: Exception) {
            logException(method, e, "url=$url")
            throw e
        }
    }

    /**
     * Update a provider's priority level.
     *
     * @param providerName Name of the provider to update
     * @param priority New priority level: "critical", "high", "normal", "low", "fallback"
     */
    suspend fun updateLlmProviderPriority(
        providerName: String,
        priority: ai.ciris.mobile.shared.models.ProviderPriority
    ): ai.ciris.mobile.shared.models.ProviderPriorityUpdateResponse {
        val method = "updateLlmProviderPriority"
        val url = "$baseUrl/v1/system/llm/providers/$providerName/priority"
        logInfo(method, "PUT $url priority=${priority.name.lowercase()}")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 10000
                    connectTimeoutMillis = 5000
                }
            }

            val response = client.put(url) {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("priority", priority.name.lowercase())
                })
            }

            if (!response.status.isSuccess()) {
                client.close()
                throw answered(response, "Update provider priority failed: ${response.status}")
            }

            val body = response.bodyAsText()
            client.close()
            logDebug(method, "Response body: ${body.length} characters")

            val json = Json { ignoreUnknownKeys = true }
            val parsed = json.parseToJsonElement(body).jsonObject
            val data = parsed["data"]?.jsonObject ?: throw RuntimeException("No data in response")

            ai.ciris.mobile.shared.models.ProviderPriorityUpdateResponse(
                success = data["success"]?.jsonPrimitive?.boolean ?: false,
                providerName = data["provider_name"]?.jsonPrimitive?.content ?: providerName,
                previousPriority = data["previous_priority"]?.jsonPrimitive?.content ?: "",
                newPriority = data["new_priority"]?.jsonPrimitive?.content ?: "",
                message = data["message"]?.jsonPrimitive?.content ?: ""
            )
        } catch (e: Exception) {
            logException(method, e, "url=$url")
            throw e
        }
    }

    /**
     * Delete/unregister an LLM provider.
     *
     * @param providerName Name of the provider to delete
     */
    suspend fun deleteLlmProvider(
        providerName: String
    ): ai.ciris.mobile.shared.models.ProviderDeleteResponse {
        val method = "deleteLlmProvider"
        val url = "$baseUrl/v1/system/llm/providers/$providerName"
        logInfo(method, "DELETE $url")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 10000
                    connectTimeoutMillis = 5000
                }
            }

            val response = client.delete(url) {
                authHeader()?.let { header("Authorization", it) }
            }

            if (!response.status.isSuccess()) {
                client.close()
                throw answered(response, "Delete provider failed: ${response.status}")
            }

            val body = response.bodyAsText()
            client.close()
            logDebug(method, "Response body: ${body.length} characters")

            val json = Json { ignoreUnknownKeys = true }
            val parsed = json.parseToJsonElement(body).jsonObject
            val data = parsed["data"]?.jsonObject ?: throw RuntimeException("No data in response")

            ai.ciris.mobile.shared.models.ProviderDeleteResponse(
                success = data["success"]?.jsonPrimitive?.boolean ?: false,
                providerName = data["provider_name"]?.jsonPrimitive?.content ?: providerName,
                message = data["message"]?.jsonPrimitive?.content ?: ""
            )
        } catch (e: Exception) {
            logException(method, e, "url=$url")
            throw e
        }
    }


    /**
     * Add a new LLM provider to the bus at runtime.
     *
     * @param providerId Provider type: "openai", "anthropic", "local", etc.
     * @param baseUrl Base URL for the provider API
     * @param name Optional display name (auto-generated if not provided)
     * @param model Optional default model to use
     * @param apiKey Optional API key (empty for local servers)
     * @param priority Provider priority level
     */
    suspend fun addLlmProvider(
        providerId: String,
        providerBaseUrl: String,
        name: String? = null,
        model: String? = null,
        apiKey: String? = null,
        priority: ai.ciris.mobile.shared.models.ProviderPriority = ai.ciris.mobile.shared.models.ProviderPriority.FALLBACK
    ): ai.ciris.mobile.shared.models.AddProviderResponse {
        val method = "addLlmProvider"
        val url = "$baseUrl/v1/system/llm/providers"
        logInfo(method, "POST $url (provider=$providerId, priority=${priority.name})")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 15000
                    connectTimeoutMillis = 5000
                }
            }

            val requestBody = buildJsonObject {
                put("provider_id", providerId)
                put("base_url", providerBaseUrl)
                name?.let { put("name", it) }
                model?.let { put("model", it) }
                // Always include api_key - use "local" for local providers if not specified
                put("api_key", apiKey ?: "local")
                put("priority", priority.name.lowercase())
                put("enabled", true)
            }

            val response = client.post(url) {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(requestBody.toString())
            }

            if (!response.status.isSuccess()) {
                client.close()
                // READ THE REASON THE SERVER SENT (CIRISAgent#1065).
                //
                // This threw the bare status, so a user adding Groq saw
                // "400 failed request" and had nothing to act on — while the
                // server was returning a `detail` naming the exact conflict.
                throw answered(response, "Add provider failed: HTTP ${response.status.value}")
            }

            val body = response.bodyAsText()
            client.close()
            logDebug(method, "Response body: ${body.length} characters")

            val json = Json { ignoreUnknownKeys = true }
            val parsed = json.parseToJsonElement(body).jsonObject
            val data = parsed["data"]?.jsonObject ?: throw RuntimeException("No data in response")

            val priorityStr = data["priority"]?.jsonPrimitive?.content ?: "fallback"
            val resultPriority = when (priorityStr.lowercase()) {
                "critical" -> ai.ciris.mobile.shared.models.ProviderPriority.CRITICAL
                "high" -> ai.ciris.mobile.shared.models.ProviderPriority.HIGH
                "normal" -> ai.ciris.mobile.shared.models.ProviderPriority.NORMAL
                "low" -> ai.ciris.mobile.shared.models.ProviderPriority.LOW
                else -> ai.ciris.mobile.shared.models.ProviderPriority.FALLBACK
            }

            ai.ciris.mobile.shared.models.AddProviderResponse(
                success = data["success"]?.jsonPrimitive?.boolean ?: false,
                providerName = data["provider_name"]?.jsonPrimitive?.content ?: "",
                providerId = data["provider_id"]?.jsonPrimitive?.content ?: providerId,
                baseUrl = data["base_url"]?.jsonPrimitive?.content ?: providerBaseUrl,
                priority = resultPriority,
                message = data["message"]?.jsonPrimitive?.content ?: ""
            )
        } catch (e: Exception) {
            logException(method, e, "providerId=$providerId, baseUrl=$providerBaseUrl")
            throw e
        }
    }

    /**
     * Disable CIRIS services (switch to BYOK mode).
     * Calls the dedicated API endpoint that:
     * - Sets CIRIS_SERVICES_DISABLED=true in .env (persists across restarts)
     * - Unregisters CIRIS providers from memory (immediate effect)
     * - Disables CIRIS hosted tools
     */
    suspend fun disableCirisServices(): ai.ciris.mobile.shared.models.SimpleResponse {
        val method = "disableCirisServices"
        val url = "$baseUrl/v1/system/llm/ciris-services/disable"
        logInfo(method, "POST $url")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 10000
                    connectTimeoutMillis = 5000
                }
            }

            val response = client.post(url) {
                contentType(ContentType.Application.Json)
                authHeader()?.let { header("Authorization", it) }
            }

            val responseBody = response.bodyAsText()
            logInfo(method, "Response ${response.status}: ${answerForLog(responseBody)}")

            if (!response.status.isSuccess()) throw answered(response, "API error: HTTP ${response.status.value}")
            // Applied: the answer says that they are off.
            ai.ciris.mobile.shared.models.SimpleResponse(success = hostedDisabled(responseBody), message = "")
        } catch (e: Exception) {
            logException(method, e, "disabling CIRIS services")
            throw e
        }
    }

    /**
     * `data.disabled` of the three ciris-services routes: whether hosted AI is off once the call is done. An answer
     * without it says nothing either way, so it is no answer.
     */
    private fun hostedDisabled(body: String): Boolean =
        Json.parseToJsonElement(body).jsonObject["data"]?.jsonObject?.get("disabled")?.jsonPrimitive?.booleanOrNull
            ?: throw RuntimeException("API returned no 'disabled'")

    /**
     * Re-enable CIRIS hosted services — `POST /v1/system/llm/ciris-services/enable`
     * (CIRISAgent `routes/system/llm_routes.py:1081`, setup-or-ADMIN). Clears
     * `CIRIS_SERVICES_DISABLED`; the providers register on the next restart.
     * The client used to call only `disable` and send people to a factory
     * reset to undo it (CSD-021 §6.4).
     */
    suspend fun enableCirisServices(): ai.ciris.mobile.shared.models.SimpleResponse {
        val method = "enableCirisServices"
        val url = "$baseUrl" + cirisServicesTogglePath(enable = true)
        logInfo(method, "POST $url")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 10000
                    connectTimeoutMillis = 5000
                }
            }

            val response = client.post(url) {
                contentType(ContentType.Application.Json)
                authHeader()?.let { header("Authorization", it) }
            }

            val responseBody = response.bodyAsText()
            logInfo(method, "Response ${response.status}: ${answerForLog(responseBody)}")

            if (!response.status.isSuccess()) throw answered(response, "API error: HTTP ${response.status.value}")
            // Applied: the answer says that they are NOT off any more (`disabled: false`).
            ai.ciris.mobile.shared.models.SimpleResponse(success = !hostedDisabled(responseBody), message = "")
        } catch (e: Exception) {
            logException(method, e, "enabling CIRIS services")
            throw e
        }
    }

    /**
     * Get CIRIS services status (whether they are disabled or enabled).
     * Returns true if services are ENABLED (not disabled). Throws when it was not answered: a status nobody read is not "on".
     */
    suspend fun getCirisServicesStatus(): Boolean {
        val method = "getCirisServicesStatus"
        val url = "$baseUrl/v1/system/llm/ciris-services/status"
        logInfo(method, "GET $url")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 10000
                    connectTimeoutMillis = 5000
                }
            }

            val response = client.get(url) {
                authHeader()?.let { header("Authorization", it) }
            }

            val responseBody = response.bodyAsText()
            logInfo(method, "Response ${response.status}: ${answerForLog(responseBody)}")
            client.close()

            if (!response.status.isSuccess()) throw answered(response, "API error: HTTP ${response.status.value}")
            // disabled=true means services are OFF
            !hostedDisabled(responseBody)
        } catch (e: Exception) {
            logException(method, e, "getting CIRIS services status")
            throw e
        }
    }

    /**
     * Delete a provider by name.
     */
    suspend fun deleteProvider(name: String) {
        val method = "deleteProvider"
        val url = "$baseUrl/v1/system/llm/providers/$name"
        logInfo(method, "DELETE $url")

        val client = agentHttpClient {
            install(ContentNegotiation) {
                json(Json {
                    ignoreUnknownKeys = true
                    isLenient = true
                })
            }
            install(HttpTimeout) {
                requestTimeoutMillis = 10000
                connectTimeoutMillis = 5000
            }
        }

        val response = client.delete(url) {
            authHeader()?.let { header("Authorization", it) }
        }

        client.close()

        if (response.status.value !in 200..299) {
            val body = response.bodyAsText()
            throw answered(response, "Failed to delete provider: ${response.status.value} - $body")
        }
    }

    // ===== Audit API =====

        /**
         * Get audit entries with optional filtering.
         */
        suspend fun getAuditEntries(
            severity: String? = null,
            outcome: String? = null,
            actor: String? = null,
            eventType: String? = null,
            limit: Int = 100,
            offset: Int = 0
        ): AuditEntriesData {
            val method = "getAuditEntries"
            // AGENT-only: the agent audit feed is 404 on a bare node. RAISE: an
            // empty success here made every circle say "Try adjusting your
            // filters" — a build fact reported as the reader's mistake (CSD-071).
            if (nodeSkip(method)) throw RouteNotOnThisHost("/v1/audit/entries")
            logDebug(method, "Fetching audit entries: severity=$severity, outcome=$outcome, limit=$limit, offset=$offset")

            return try {
                val response = auditApi.queryAuditEntriesV1AuditEntriesGet(
                    startTime = null,
                    endTime = null,
                    actor = actor,
                    eventType = eventType,
                    entityId = null,
                    search = null,
                    severity = severity,
                    outcome = outcome,
                    limit = limit,
                    offset = offset,
                    authorization = authHeader()
                )
                logDebug(method, "Response: status=${response.status}")

                if (!response.success) {
                    logError(method, "API returned non-success status: ${response.status}")
                    throw answered(response, "API error: HTTP ${response.status}")
                }

                val body = response.body()
                val data = body.`data` ?: throw RuntimeException("API returned null data")
                logDebug(method, "Fetched ${data.propertyEntries.size} audit entries, total=${data.total}")

                AuditEntriesData(
                    entries = data.propertyEntries.map { entry ->
                        // Debug: Log raw entry context for audit troubleshooting
                        val ctx = entry.context
                        logDebug(method, "Entry ${entry.id}: action=${entry.action}, " +
                            "ctx.outcome=${ctx.outcome}, ctx.result=${ctx.result}, ctx.error=${ctx.error}")

                        // Use outcome from API response (preferred), fall back to inference
                        val finalOutcome = ctx.outcome ?: ctx.result?.let { result ->
                            when {
                                result.contains("success", ignoreCase = true) -> "success"
                                result.contains("fail", ignoreCase = true) -> "failure"
                                result.contains("error", ignoreCase = true) -> "failure"
                                else -> result
                            }
                        } ?: if (ctx.error != null) "failure" else null

                        logDebug(method, "Entry ${entry.id}: finalOutcome=$finalOutcome")

                        AuditEntryApiData(
                            id = entry.id,
                            action = entry.action,
                            actor = entry.actor,
                            timestamp = entry.timestamp ?: "",
                            context = AuditContextApiData(
                                entityId = ctx.entityId,
                                entityType = ctx.entityType,
                                operation = ctx.operation,
                                description = ctx.description,
                                requestId = ctx.requestId,
                                correlationId = ctx.correlationId,
                                userId = ctx.userId,
                                ipAddress = ctx.ipAddress,
                                userAgent = ctx.userAgent,
                                result = ctx.result,
                                error = ctx.error,
                                outcome = finalOutcome,
                                // Parse metadata (contains tool parameters, etc.)
                                metadata = try {
                                    ctx.metadata?.let { meta ->
                                        kotlinx.serialization.json.buildJsonObject {
                                            (meta as? Map<*, *>)?.forEach { (key, value) ->
                                                if (key is String && value != null) {
                                                    put(key, kotlinx.serialization.json.JsonPrimitive(value.toString()))
                                                }
                                            }
                                        }
                                    }
                                } catch (e: Exception) {
                                    null // Fallback if metadata parsing fails
                                }
                            ),
                            signature = entry.signature,
                            hashChain = entry.hashChain,
                            storageSources = entry.storageSources,
                            integrityValid = entry.integrityValid,
                            integrityWarnings = entry.integrityWarnings.orEmpty(),
                        )
                    },
                    total = data.total,
                    offset = data.offset ?: 0,
                    limit = data.limit ?: 100,
                    integrityChecked = data.integrityChecked == true,
                )
            } catch (e: Exception) {
                logException(method, e)
                throw e
            }
        }

    // ===== Logs API (via Telemetry) =====

        /**
         * Get system logs with optional filtering.
         */
        suspend fun getSystemLogs(
            level: String? = null,
            service: String? = null,
            limit: Int = 100
        ): SystemLogsData {
            val method = "getSystemLogs"
            logInfo(method, "Fetching system logs: level=$level, service=$service, limit=$limit")

            return try {
                val response = telemetryApi.getSystemLogsV1TelemetryLogsGet(
                    startTime = null,
                    endTime = null,
                    level = level,
                    service = service,
                    limit = limit,
                    authorization = authHeader()
                )
                logDebug(method, "Response: status=${response.status}")

                if (!response.success) {
                    logError(method, "API returned non-success status: ${response.status}")
                    throw answered(response, "API error: HTTP ${response.status}")
                }

                val body = response.body()
                val data = body.`data` ?: throw RuntimeException("API returned null data")
                logInfo(method, "Fetched ${data.logs.size} logs, total=${data.total}")

                SystemLogsData(
                    logs = data.logs.map { log ->
                        SystemLogApiData(
                            timestamp = log.timestamp ?: "",
                            level = log.level,
                            service = log.service,
                            message = log.message,
                            context = log.context?.let { ctx ->
                                logDetails(
                                    trace = log.traceId ?: ctx.traceId,
                                    correlation = ctx.correlationId,
                                    user = ctx.userId,
                                    entity = ctx.entityId,
                                    error = ctx.errorDetails.orEmpty().mapValues { it.value.value },
                                    rest = ctx.metadata.orEmpty().mapValues { it.value.value },
                                )
                            },
                            traceId = log.traceId ?: log.context?.traceId
                        )
                    },
                    total = data.total,
                    hasMore = data.hasMore ?: false
                )
            } catch (e: Exception) {
                logException(method, e)
                throw e
            }
        }

    // ===== Memory API =====

        /**
         * Get memory statistics.
         */
        suspend fun getMemoryStats(): MemoryStatsApiData {
            val method = "getMemoryStats"
            logInfo(method, "Fetching memory stats")

            return try {
                val response = memoryApi.getStatsV1MemoryStatsGet(authHeader())
                logDebug(method, "Response: status=${response.status}")

                if (!response.success) {
                    logError(method, "API returned non-success status: ${response.status}")
                    throw answered(response, "API error: HTTP ${response.status}")
                }

                val body = response.body()
                val data = body.`data` ?: throw RuntimeException("API returned null data")
                logInfo(method, "Memory stats: totalNodes=${data.totalNodes}, recent24h=${data.recentNodes24h}")

                MemoryStatsApiData(
                    totalNodes = data.totalNodes,
                    nodesByType = data.nodesByType,
                    nodesByScope = data.nodesByScope,
                    recentNodes24h = data.recentNodes24h,
                    oldestNodeDate = data.oldestNodeDate,
                    newestNodeDate = data.newestNodeDate
                )
            } catch (e: Exception) {
                logException(method, e)
                throw e
            }
        }

        /**
         * Get memory timeline nodes.
         */
        suspend fun getMemoryTimeline(
            hours: Int = 24,
            scope: String? = null,
            nodeType: String? = null
        ): ai.ciris.mobile.shared.ui.screens.MemoryList {
            val method = "getMemoryTimeline"
            logInfo(method, "Fetching memory timeline: hours=$hours, scope=$scope, type=$nodeType")

            return try {
                val response = memoryApi.getTimelineV1MemoryTimelineGet(
                    hours = hours,
                    scope = scope,
                    type = nodeType,
                    authorization = authHeader()
                )
                logDebug(method, "Response: status=${response.status}")

                if (!response.success) {
                    logError(method, "API returned non-success status: ${response.status}")
                    throw answered(response, "API error: HTTP ${response.status}")
                }

                val data = Json.parseToJsonElement(response.response.bodyAsText()).jsonObject["data"] as? JsonObject
                    ?: throw RuntimeException("API returned null data")
                memoryListOf(data).also { logInfo(method, "Fetched timeline with ${it.memories.size} memories, cut=${it.cut}") }
            } catch (e: Exception) {
                logException(method, e)
                throw e
            }
        }

        /**
         * Query memory nodes by search text.
         */
        suspend fun queryMemory(
            query: String,
            scope: String? = null,
            nodeType: String? = null,
            limit: Int = 50
        ): List<ai.ciris.mobile.shared.ui.screens.MemoryNodeData> {
            val method = "queryMemory"
            logInfo(method, "Querying memory: scope=$scope, type=$nodeType, limit=$limit")

            return try {
                val request = ai.ciris.api.models.QueryRequest(
                    query = query,
                    scope = scope?.let { ai.ciris.api.models.GraphScope.valueOf(it.uppercase()) },
                    type = nodeType?.let { ai.ciris.api.models.NodeType.valueOf(it.uppercase()) },
                    limit = limit
                )
                val response = memoryApi.queryMemoryV1MemoryQueryPost(request, authHeader())
                logDebug(method, "Response: status=${response.status}")

                if (!response.success) {
                    logError(method, "API returned non-success status: ${response.status}")
                    throw answered(response, "API error: HTTP ${response.status}")
                }

                val data = Json.parseToJsonElement(response.response.bodyAsText()).jsonObject["data"] as? JsonArray
                    ?: throw RuntimeException("API returned null data")
                logInfo(method, "Query returned ${data.size} nodes")
                data.map { memoryNodeOf(it.jsonObject) }
            } catch (e: Exception) {
                logException(method, e)
                throw e
            }
        }

        /**
         * Get a specific memory node by ID.
         */
        suspend fun getMemoryNode(nodeId: String): ai.ciris.mobile.shared.ui.screens.MemoryNodeData {
            val method = "getMemoryNode"
            logInfo(method, "Fetching memory node: $nodeId")

            return try {
                val response = memoryApi.getNodeV1MemoryNodeIdGet(nodeId, authHeader())
                logDebug(method, "Response: status=${response.status}")

                if (!response.success) {
                    logError(method, "API returned non-success status: ${response.status}")
                    throw answered(response, "API error: HTTP ${response.status}")
                }

                val node = Json.parseToJsonElement(response.response.bodyAsText()).jsonObject["data"] as? JsonObject
                    ?: throw RuntimeException("API returned null data")
                memoryNodeOf(node)
            } catch (e: Exception) {
                logException(method, e)
                throw e
            }
        }

        /**
         * Get edges connected to a specific memory node.
         * Returns both incoming and outgoing edges.
         */
        suspend fun getNodeEdges(nodeId: String): List<ai.ciris.api.models.GraphEdge> {
            val method = "getNodeEdges"
            logInfo(method, "Fetching edges for node: $nodeId")

            return try {
                val response = memoryApi.getNodeEdgesV1MemoryNodeIdEdgesGet(nodeId, authHeader())
                logDebug(method, "Response: status=${response.status}")

                if (!response.success) {
                    logError(method, "API returned non-success status: ${response.status}")
                    throw answered(response, "API error: HTTP ${response.status}")
                }

                val body = response.body()
                val edges = body.`data` ?: emptyList()
                logInfo(method, "Fetched ${edges.size} edges for node $nodeId")

                edges
            } catch (e: Exception) {
                logException(method, e)
                throw e
            }
        }

        /**
         * Get graph data for visualization: nodes and their edges.
         * Fetches timeline nodes and then gets edges for all of them.
         */
        suspend fun getGraphData(
            hours: Int = 24,
            scope: String? = null,  // null = ALL SCOPES (multi-scope cylinder)
            nodeType: String? = null,
            limit: Int = MEMORIES_DRAWN,
            includeMetrics: Boolean = false  // Exclude telemetry by default for performance
        ): GraphDataResponse {
            val method = "getGraphData"
            val totalStart = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
            logInfo(method, ">>> START: hours=$hours, scope=${scope ?: "ALL_SCOPES"}, type=$nodeType, limit=$limit")

            return try {
                // Single API call - timeline now includes edges!
                // Note: include_metrics=true to get all nodes including telemetry
                val timelineStart = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
                val timelineUrl = buildString {
                    append("$baseUrl/v1/memory/timeline?hours=$hours&include_edges=true&include_metrics=$includeMetrics")
                    scope?.let { append("&scope=$it") }
                    nodeType?.let { append("&type=$it") }
                }
                logInfo(method, "Fetching timeline: $timelineUrl")

                val client = agentHttpClient {
                    httpClientConfig(this)
                }
                val timelineResponse: io.ktor.client.statement.HttpResponse = client.get(timelineUrl) {
                    headers {
                        append("Authorization", authHeader() ?: "")
                    }
                }
                client.close()
                val timelineMs = kotlinx.datetime.Clock.System.now().toEpochMilliseconds() - timelineStart

                if (!timelineResponse.status.isSuccess()) {
                    logError(method, "API returned non-success status: ${timelineResponse.status}")
                    throw answered(timelineResponse, "API error: HTTP ${timelineResponse.status}")
                }

                val data = Json.parseToJsonElement(timelineResponse.bodyAsText()).jsonObject["data"] as? JsonObject
                    ?: throw RuntimeException("API returned null data")
                val timelineData = jsonConfig.decodeFromJsonElement(ai.ciris.api.models.TimelineResponse.serializer(), data)
                val listed = timelineData.memories
                val nodes = listed.take(limit) // newest first

                // Edges now included in timeline response (batch fetched on server)
                val edges = timelineData.edges
                val nodeIds = nodes.map { it.id }.toSet()

                // Filter edges to only include those between visible nodes
                val visibleEdges = edges.filter { edge ->
                    nodeIds.contains(edge.source) && nodeIds.contains(edge.target)
                }

                val totalMs = kotlinx.datetime.Clock.System.now().toEpochMilliseconds() - totalStart
                logInfo(method, "<<< DONE in ${totalMs}ms (single API call)")
                logInfo(method, "    Nodes: ${nodes.size} (${nodes.groupBy { it.scope }.mapValues { it.value.size }})")
                logInfo(method, "    Edges: ${edges.size} total, ${visibleEdges.size} visible")
                logInfo(method, "    Edge types: ${edges.groupBy { it.relationship }.mapValues { it.value.size }}")

                if (visibleEdges.isEmpty() && edges.isEmpty()) {
                    logInfo(method, "    INFO: No edges found - nodes may not have relationships yet")
                }

                GraphDataResponse(
                    nodes = nodes,
                    edges = visibleEdges,
                    cut = isCut(data) || listed.size > limit
                )
            } catch (e: Exception) {
                logException(method, e)
                throw e
            }
        }

    // ===== Services API =====

    override suspend fun getServices(): ServicesResponse {
    val method = "getServices"
        logInfo(method, "Fetching services status")

        return try {
            val response = systemApi.getServicesStatusV1SystemServicesGet(authHeader())
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")

            // Group services by type into global services map
            // The API returns a flat list of ServiceStatus objects
            val globalServices = mutableMapOf<String, List<ServiceProviderData>>()
            data.services.groupBy { it.type }.forEach { (serviceType, services) ->
                globalServices[serviceType] = services.map { service ->
                    // Only what the wire carries. Priority, priority group,
                    // strategy, capabilities and breaker state are not on
                    // `ServiceStatus`; they stay null rather than wear a
                    // constant that reads like a measurement (CSD-016).
                    ServiceProviderData(
                        name = service.name,
                        healthy = service.healthy,
                    )
                }
            }

            logInfo(method, "Services fetched: ${data.totalServices} total, ${data.healthyServices} healthy")

            ServicesResponse(
                globalServices = globalServices,
                // Handler-specific services are not on this route. Empty here
                // means "not carried", and the screen draws no handler section.
                handlers = emptyMap()
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    // ===== Environment API =====

    override suspend fun getContextEnrichment(): ContextEnrichmentResponse {
        val method = "getContextEnrichment"
        logInfo(method, "Fetching context enrichment cache")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true; isLenient = true })
                }
            }

            val response = client.get("$baseUrl/v1/system/adapters/context-enrichment?refresh=true") {
                authHeader()?.let { header("Authorization", it) }
            }

            if (response.status != HttpStatusCode.OK) {
                logError(method, "API returned non-success status: ${response.status}")
                client.close()
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val jsonString = response.bodyAsText()
            client.close()

            val json = Json.parseToJsonElement(jsonString).jsonObject
            val data = json["data"]?.jsonObject ?: throw RuntimeException("API returned null data")

            // Parse entries. An answer without them could not be read: it does not say that no source reported anything.
            val entriesObj = data["entries"]?.jsonObject ?: throw RuntimeException("API returned no entries")
            val entries = mutableMapOf<String, Any>()
            for ((key, value) in entriesObj) {
                entries[key] = when {
                    value is JsonObject -> value.toString()
                    value is JsonArray -> value.toString()
                    value.jsonPrimitive.isString -> value.jsonPrimitive.content
                    else -> value.toString()
                }
            }

            // Parse stats
            val statsObj = data["stats"]?.jsonObject
            val stats = EnrichmentCacheStatsData(
                entries = statsObj?.get("entry_count")?.jsonPrimitive?.intOrNull,
                hits = statsObj?.get("hits")?.jsonPrimitive?.intOrNull,
                misses = statsObj?.get("misses")?.jsonPrimitive?.intOrNull,
                hitRatePct = statsObj?.get("hit_rate_pct")?.jsonPrimitive?.doubleOrNull,
                startupPopulated = statsObj?.get("startup_populated")?.jsonPrimitive?.booleanOrNull
            )

            logInfo(method, "Context enrichment fetched: ${entries.size} entries, hitRate=${stats.hitRatePct}%")
            ContextEnrichmentResponse(entries = entries, stats = stats)
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    override suspend fun queryEnvironmentItems(): EnvironmentItems {
        val method = "queryEnvironmentItems"
        val limit = 500 // the most a device answers with; the AI assistant would send more
        logInfo(method, "Querying environment items")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true; isLenient = true })
                }
            }

            val response = client.post("$baseUrl/v1/memory/query") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("scope", "environment")  // GraphScope enum values are lowercase
                    put("limit", limit)
                })
            }

            if (response.status != HttpStatusCode.OK) {
                logError(method, "API returned non-success status: ${response.status}")
                client.close()
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val jsonString = response.bodyAsText()
            client.close()

            val json = Json.parseToJsonElement(jsonString).jsonObject
            // An answer without a list could not be read; it is not an empty list (CSD-002).
            val dataArray = json["data"] as? JsonArray ?: throw RuntimeException("API returned null data")

            val items = dataArray.mapNotNull { element ->
                val nodeObj = element.jsonObject
                try {
                    val attrsObj = nodeObj["attributes"]?.jsonObject ?: JsonObject(emptyMap())
                    val attributes = mutableMapOf<String, Any>()
                    for ((k, v) in attrsObj) {
                        if (v is kotlinx.serialization.json.JsonNull) continue // not sent, and not the word "null"
                        attributes[k] = when {
                            v is JsonObject -> v.toString()
                            v is JsonArray -> v.toString()
                            v.jsonPrimitive.isString -> v.jsonPrimitive.content
                            v.jsonPrimitive.intOrNull != null -> v.jsonPrimitive.int
                            v.jsonPrimitive.doubleOrNull != null -> v.jsonPrimitive.double
                            else -> v.toString()
                        }
                    }
                    EnvironmentGraphNodeData(
                        id = nodeObj["id"]?.jsonPrimitive?.content ?: "",
                        type = nodeObj["type"]?.jsonPrimitive?.content ?: "OBJECT",
                        attributes = attributes,
                        createdAt = nodeObj["updated_at"]?.jsonPrimitive?.contentOrNull
                    )
                } catch (e: Exception) {
                    logWarn(method, "Failed to parse item: ${e.message}")
                    null
                }
            }.filter { it.id.isNotBlank() && it.category != null } // the scope also holds nodes that are no items

            logInfo(method, "Fetched ${items.size} environment items")
            EnvironmentItems(items, cut = dataArray.size >= limit)
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    override suspend fun createEnvironmentItem(
        name: String,
        category: String,
        quantity: Int?,
        condition: String?,
        notes: String?
    ) {
        val method = "createEnvironmentItem"
        logInfo(method, "Creating an environment item")

        try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true; isLenient = true })
                }
            }

            val nodeId = "item_${kotlinx.datetime.Clock.System.now().toEpochMilliseconds()}"
            // Only what the person gave: a value filled in here reads as something they said (CIRISClient#691).
            val attributes = buildJsonObject {
                put("name", name)
                put("category", category)
                quantity?.let { put("quantity", it) }
                condition?.let { put("condition", it) }
                notes?.let { put("notes", it) }
            }

            val response = client.post("$baseUrl/v1/memory/store") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("node", buildJsonObject {
                        put("id", nodeId)
                        put("type", "concept")  // NodeType.CONCEPT for environment items
                        put("scope", "environment")  // GraphScope.ENVIRONMENT
                        put("attributes", attributes)
                    })
                })
            }

            if (response.status != HttpStatusCode.OK) {
                logError(method, "API returned non-success status: ${response.status}")
                client.close()
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.bodyAsText()
            client.close()
            memoryWriteDone(body)
            logInfo(method, "Created environment item: $nodeId")
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * What a write of the AI assistant's memory came to is in the body of its 200 (`data.status`): `ok` is done, and
     * `denied` is its no (CSD-002). Any other word, or none, does not say.
     */
    private fun memoryWriteDone(body: String) {
        val data = (Json.parseToJsonElement(body) as? JsonObject)?.get("data") as? JsonObject
        when ((data?.get("status") as? JsonPrimitive)?.contentOrNull) {
            "ok" -> Unit
            "denied" -> throw RuntimeActionDeclined("denied")
            else -> throw RuntimeException("API did not say what became of the write")
        }
    }

    override suspend fun deleteEnvironmentItem(nodeId: String) {
        val method = "deleteEnvironmentItem"
        logInfo(method, "Deleting environment item: $nodeId")

        try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true; isLenient = true })
                }
            }

            // Pass scope=environment to delete from correct graph scope
            val response = client.delete("$baseUrl/v1/memory/${nodeId.encodeURLPathPart()}?scope=environment") {
                authHeader()?.let { header("Authorization", it) }
            }

            if (response.status != HttpStatusCode.OK) {
                logError(method, "API returned non-success status: ${response.status}")
                client.close()
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.bodyAsText()
            client.close()
            memoryWriteDone(body)
            logInfo(method, "Deleted environment item: $nodeId")
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    // ===== Runtime Control API =====

    override suspend fun getRuntimeState(): RuntimeStateResponse {
        val method = "getRuntimeState"
        logDebug(method, "Fetching runtime state via 'state' action")

        return try {
            val request = ai.ciris.api.models.RuntimeAction(reason = null)
            val response = systemApi.controlRuntimeV1SystemRuntimeActionPost(
                action = "state",
                runtimeAction = request,
                authorization = authHeader()
            )
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")

            logInfo(method, "Runtime state: processorState=${data.processorState}, " +
                    "cognitiveState=${data.cognitiveState}, queueDepth=${data.queueDepth}")

            RuntimeStateResponse(
                processorState = data.processorState,
                cognitiveState = data.cognitiveState,
                queueDepth = data.queueDepth,
                activeTasks = emptyList() // Active tasks not in current API response
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    override suspend fun pauseRuntime(): RuntimeControlResponse {
        val method = "pauseRuntime"
        logInfo(method, "Pausing runtime")

        return try {
            val request = ai.ciris.api.models.RuntimeAction(reason = "Mobile app pause request")
            val response = systemApi.controlRuntimeV1SystemRuntimeActionPost(
                action = "pause",
                runtimeAction = request,
                authorization = authHeader()
            )
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")

            logInfo(method, "Runtime paused: processorState=${data.processorState}, success=${data.success}")
            // A 200 that says `success: false` ("Not paused") is a refusal,
            // not a done act — it used to be reported as "Runtime paused" (CSD-024).
            if (!data.success) throw RuntimeActionDeclined(data.message)

            RuntimeControlResponse(
                processorState = data.processorState,
                message = data.message,
                currentStep = data.currentStep,
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    override suspend fun resumeRuntime(): RuntimeControlResponse {
        val method = "resumeRuntime"
        logInfo(method, "Resuming runtime")

        return try {
            val request = ai.ciris.api.models.RuntimeAction(reason = "Mobile app resume request")
            val response = systemApi.controlRuntimeV1SystemRuntimeActionPost(
                action = "resume",
                runtimeAction = request,
                authorization = authHeader()
            )
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            val data = body.`data` ?: throw RuntimeException("API returned null data")

            logInfo(method, "Runtime resumed: processorState=${data.processorState}, success=${data.success}")
            // A 200 that says `success: false` ("Not paused") is a refusal,
            // not a done act — it used to be reported as "Runtime resumed" (CSD-024).
            if (!data.success) throw RuntimeActionDeclined(data.message)

            RuntimeControlResponse(
                processorState = data.processorState,
                message = data.message
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    override suspend fun singleStepProcessor(): SingleStepResponse {
        val method = "singleStepProcessor"
        logInfo(method, "Executing single step")

        // `POST /v1/system/runtime/step` (system_extensions.py:292, ADMIN) answers
        // a SingleStepResponse; read it as one ([parseRuntimeStepBody]).
        val client = agentHttpClient {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; isLenient = true }) }
        }
        return try {
            val response = client.post("$baseUrl/v1/system/runtime/step") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody("""{"reason":"Mobile app single step"}""")
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) {
                logError(method, "API returned non-success status: ${response.status.value}")
                throw answered(response, "API error: HTTP ${response.status.value}")
            }
            val step = parseRuntimeStepBody(raw)
            logInfo(method, "Single step completed: stepPoint=${step.stepPoint}, ms=${step.processingTimeMs}")
            step
        } catch (e: Exception) {
            logException(method, e)
            throw e
        } finally {
            client.close()
        }
    }

    // ===== Users API =====

    /**
     * List users with optional filtering and pagination.
     */
    suspend fun listUsers(
        page: Int = 1,
        pageSize: Int = 20,
        search: String? = null,
        authType: String? = null,
        apiRole: ai.ciris.api.models.APIRole? = null,
        waRole: ai.ciris.api.models.WARole? = null,
        isActive: Boolean? = null
    ): ai.ciris.api.models.PaginatedResponseUserSummary {
        val method = "listUsers"
        logInfo(method, "Listing users: page=$page, pageSize=$pageSize, search=${search?.length ?: 0} characters, authType=$authType, apiRole=$apiRole")

        return try {
            val response = usersApi.listUsersV1UsersGet(
                page = page,
                pageSize = pageSize,
                search = search,
                authType = authType,
                apiRole = apiRole,
                waRole = waRole,
                isActive = isActive,
                authorization = authHeader()
            )
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            logInfo(method, "Users: total=${body.total}, page=${body.page}/${body.pages}")

            body
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Get a specific user by ID.
     */
    suspend fun getUser(userId: String): ai.ciris.api.models.UserDetail {
        val method = "getUser"
        logInfo(method, "Fetching user: $userId")

        return try {
            val response = usersApi.getUserV1UsersUserIdGet(userId, authHeader())
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val body = response.body()
            logInfo(method, "User fetched: userId=${body.userId}, role=${body.apiRole}")

            body
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    // ===== Tickets API =====

    /**
     * List all tickets with optional filtering.
     */
    suspend fun listTickets(
        sop: String? = null,
        ticketType: String? = null,
        statusFilter: String? = null,
        email: String? = null,
        limit: Int? = 50
    ): List<TicketData> {
        val method = "listTickets"
        logInfo(method, "Listing tickets: sop=$sop, type=$ticketType, status=$statusFilter, limit=$limit")

        return try {
            val response = ticketsApi.listAllTicketsV1TicketsGet(
                sop = sop,
                ticketType = ticketType,
                statusFilter = statusFilter,
                email = email,
                limit = limit
            )
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val tickets = response.body()
            logInfo(method, "Fetched ${tickets.size} tickets")

            tickets.map { ticket ->
                TicketData(
                    ticketId = ticket.ticketId,
                    sop = ticket.sop,
                    ticketType = ticket.ticketType,
                    status = ticket.status,
                    priority = ticket.priority,
                    email = ticket.email,
                    userIdentifier = ticket.userIdentifier,
                    submittedAt = ticket.submittedAt,
                    deadline = ticket.deadline,
                    lastUpdated = ticket.lastUpdated,
                    completedAt = ticket.completedAt,
                    notes = ticket.notes,
                    automated = ticket.automated,
                    metadata = ticket.metadata
                )
            }
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Get a specific ticket by ID.
     */
    suspend fun getTicket(ticketId: String): TicketData {
        val method = "getTicket"
        logInfo(method, "Fetching ticket: $ticketId")

        return try {
            val response = ticketsApi.getTicketByIdV1TicketsTicketIdGet(ticketId)
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val ticket = response.body()
            logInfo(method, "Ticket fetched: ${ticket.ticketId}, status=${ticket.status}")

            TicketData(
                ticketId = ticket.ticketId,
                sop = ticket.sop,
                ticketType = ticket.ticketType,
                status = ticket.status,
                priority = ticket.priority,
                email = ticket.email,
                userIdentifier = ticket.userIdentifier,
                submittedAt = ticket.submittedAt,
                deadline = ticket.deadline,
                lastUpdated = ticket.lastUpdated,
                completedAt = ticket.completedAt,
                notes = ticket.notes,
                automated = ticket.automated,
                metadata = ticket.metadata
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Update a ticket's status (and optionally its notes).
     *
     * Used by the HITL approval surface to **promote** an agent proposal
     * (`blocked` → `pending`, which is what actually starts the work) or to
     * refuse it (`blocked` → `cancelled`). Granting a budget does neither —
     * approving money and starting work are separate decisions.
     *
     * @return what came of it; [TicketUpdateOutcome.UNKNOWN][ai.ciris.mobile.shared.approvals.TicketUpdateOutcome.UNKNOWN]
     *   when nobody answered, which is not a no. Any other refusal (the owner's stop, an ended session) is thrown
     *   as the [AnsweredError] that says why.
     */
    suspend fun updateTicketStatus(
        ticketId: String,
        status: String,
        notes: String? = null,
        expectedStatus: String? = null,
    ): ai.ciris.mobile.shared.approvals.TicketUpdateOutcome {
        val method = "updateTicketStatus"
        logInfo(method, "Updating ticket $ticketId -> status=$status expected=$expectedStatus")
        // A raw call: the generated UpdateTicketRequest predates `expected_status`.
        val client = agentHttpClient {}
        return try {
            val body = buildJsonObject {
                put("status", status)
                notes?.let { put("notes", it) }
                expectedStatus?.let { put("expected_status", it) }
            }.toString()
            val response = client.patch("$baseUrl/v1/tickets/$ticketId") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            val code = response.status.value
            logDebug(method, "Response: status=$code")
            when {
                code in 200..299 -> ai.ciris.mobile.shared.approvals.TicketUpdateOutcome.OK
                code == 403 -> ai.ciris.mobile.shared.approvals.TicketUpdateOutcome.NOT_ALLOWED
                code == 409 || code == 404 -> ai.ciris.mobile.shared.approvals.TicketUpdateOutcome.CHANGED
                code >= 500 -> ai.ciris.mobile.shared.approvals.TicketUpdateOutcome.UNKNOWN
                else -> throw decisionAnswered(response, "API error: HTTP $code")
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: AnsweredError) {
            throw e
        } catch (e: Exception) {
            logException(method, e, "ticketId=$ticketId status=$status")
            ai.ciris.mobile.shared.approvals.TicketUpdateOutcome.UNKNOWN
        } finally {
            client.close()
        }
    }

    /**
     * Issue a human-approved budget envelope against a proposal ticket.
     *
     * `POST /v1/tickets/{ticket_id}/budget/grant` — requires the AUTHORITY role
     * (level 3; ADMIN at level 2 is not sufficient). This is the *issuance
     * event* for the budget envelope described in #938/#939: it is what turns a
     * fail-closed denial into a bounded permission.
     *
     * Issued through a raw Ktor call rather than the generated SDK because the
     * endpoint post-dates the current OpenAPI snapshot. Wire shapes and the
     * status→error mapping live in
     * [ai.ciris.mobile.shared.approvals.BudgetApprovalSeam]; this method only
     * moves bytes.
     */
    suspend fun grantTicketBudget(
        ticketId: String,
        amount: String,
        currency: String,
        purpose: String,
        expiresInHours: Int
    ): ai.ciris.mobile.shared.approvals.BudgetGrantOutcome {
        val method = "grantTicketBudget"
        logInfo(method, "Granting budget on ticket=$ticketId amount=$amount $currency expiry=${expiresInHours}h")

        val client = agentHttpClient {
            install(ContentNegotiation) {
                json(Json {
                    ignoreUnknownKeys = true
                    isLenient = true
                })
            }
        }

        return try {
            val path = ai.ciris.mobile.shared.approvals.BudgetApprovalSeam.grantPath(ticketId)
            val response = client.post("$baseUrl$path") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(
                    ai.ciris.mobile.shared.approvals.BudgetApprovalSeam.buildGrantBody(
                        amount = amount,
                        currency = currency,
                        purpose = purpose,
                        expiresInHours = expiresInHours
                    )
                )
            }
            val statusCode = response.status.value
            val bodyText = response.bodyAsText()
            logDebug(method, "Response: status=$statusCode")

            if (statusCode !in 200..299) {
                val refusal = agentRefusal(statusCode, bodyText)
                if (noAnswerFor(statusCode, refusal.reasonId)) {
                    logError(method, "Grant not known: status=$statusCode")
                    return ai.ciris.mobile.shared.approvals.BudgetGrantOutcome(
                        ok = false,
                        error = ai.ciris.mobile.shared.approvals.BudgetGrantError.NO_ANSWER
                    )
                }
                val error = ai.ciris.mobile.shared.approvals.BudgetApprovalSeam
                    .classifyHttpError(statusCode, bodyText)
                logError(method, "Grant refused: status=$statusCode error=$error")
                return ai.ciris.mobile.shared.approvals.BudgetGrantOutcome(
                    ok = false,
                    error = error,
                    // A 403 here is about the account's role, which its own sentence says.
                    reason = refusedBecause(
                        refusal, heldKindOf(statusCode, bodyText),
                        carriedSession = response.request.headers[HttpHeaders.Authorization] != null,
                    ).takeUnless { it == RefusedText.NOT_THE_OWNER },
                    message = refusal.detail
                )
            }

            val root = Json.parseToJsonElement(bodyText).jsonObject
            val data = root["data"]?.jsonObject ?: root
            val granted = ai.ciris.mobile.shared.approvals.BudgetApprovalSeam.parseGrantResponse(data)
                // A yes this app cannot read: it is not known what was granted.
                ?: return ai.ciris.mobile.shared.approvals.BudgetGrantOutcome(
                    ok = false,
                    error = ai.ciris.mobile.shared.approvals.BudgetGrantError.NO_ANSWER
                )

            logInfo(method, "Budget granted: ${granted.grantedAmount} ${granted.grantedCurrency}, signed=${granted.signed}")
            ai.ciris.mobile.shared.approvals.BudgetGrantOutcome(ok = true, granted = granted)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logException(method, e, "ticketId=$ticketId")
            ai.ciris.mobile.shared.approvals.BudgetGrantOutcome(
                ok = false,
                error = ai.ciris.mobile.shared.approvals.BudgetGrantError.NO_ANSWER
            )
        } finally {
            client.close()
        }
    }

    /**
     * Read the full budget state of a ticket, including remaining trust headroom.
     *
     * `GET /v1/tickets/{ticket_id}/budget` (OBSERVER). The headroom it returns is
     * resolved through the wallet tool service's own `_resolve_trust_envelope` —
     * the same code the spend gate runs — so the figure shown to an operator
     * cannot drift from the figure enforced when money moves. Approving an
     * amount with no view of the remaining envelope is not meaningful consent,
     * which is why this is a separate read rather than an inference from
     * ticket metadata.
     *
     * Returns null when the endpoint is absent or the body is unrecognized; the
     * caller then falls back to what ticket metadata already provided rather
     * than blanking a dialog the operator is reading.
     */
    suspend fun getTicketBudget(
        ticketId: String
    ): ai.ciris.mobile.shared.approvals.TicketBudgetState? {
        val method = "getTicketBudget"
        logInfo(method, "Fetching budget state for ticket=$ticketId")

        val client = agentHttpClient {
            install(ContentNegotiation) {
                json(Json {
                    ignoreUnknownKeys = true
                    isLenient = true
                })
            }
        }

        return try {
            val path = ai.ciris.mobile.shared.approvals.BudgetApprovalSeam.budgetPath(ticketId)
            val response = client.get("$baseUrl$path") {
                authHeader()?.let { header("Authorization", it) }
            }
            val statusCode = response.status.value
            val bodyText = response.bodyAsText()
            logDebug(method, "Response: status=$statusCode")

            if (statusCode !in 200..299) {
                logWarn(method, "Budget state unavailable: status=$statusCode")
                return null
            }

            val root = Json.parseToJsonElement(bodyText).jsonObject
            val data = root["data"]?.jsonObject ?: root
            ai.ciris.mobile.shared.approvals.BudgetApprovalSeam.parseTicketBudgetState(data)
        } catch (e: Exception) {
            // Non-fatal by construction: headroom is an enhancement to the
            // dialog, never a precondition for rendering it.
            logWarn(method, "Failed to fetch budget state for $ticketId: ${e.message}")
            null
        } finally {
            client.close()
        }
    }

    /**
     * List supported SOPs for this agent.
     */
    suspend fun listSupportedSops(): List<String> {
        val method = "listSupportedSops"
        logInfo(method, "Listing supported SOPs")

        return try {
            val response = ticketsApi.listSupportedSopsV1TicketsSopsGet()
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val sops = response.body().filterNotNull()
            logInfo(method, "Supported SOPs: $sops")

            sops
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Get metadata for a specific SOP (stages, required fields, deadline, etc.)
     */
    suspend fun getSopMetadata(sop: String): SOPMetadataData {
        val method = "getSopMetadata"
        logInfo(method, "Fetching SOP metadata for: $sop")

        return try {
            val response = ticketsApi.getSopMetadataV1TicketsSopsSopGet(sop)
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val metadata = response.body()
            val result = SOPMetadataData(
                sop = metadata.sop,
                ticketType = metadata.ticketType,
                requiredFields = metadata.requiredFields,
                deadlineDays = metadata.deadlineDays,
                priorityDefault = metadata.priorityDefault,
                description = metadata.description ?: "",
                stageCount = metadata.stages.size
            )
            logInfo(method, "SOP metadata: $sop, deadline=${result.deadlineDays} days, ${result.stageCount} stages")

            result
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Create a new ticket with a specific SOP.
     */
    suspend fun createTicket(
        sop: String,
        email: String,
        userIdentifier: String? = null,
        priority: Int? = null,
        notes: String? = null
    ): TicketData {
        val method = "createTicket"
        logInfo(method, "Creating ticket: sop=$sop")

        return try {
            val request = ai.ciris.api.models.CreateTicketRequest(
                sop = sop,
                email = email,
                userIdentifier = userIdentifier,
                priority = priority,
                notes = notes
            )

            val response = ticketsApi.createNewTicketV1TicketsPost(request)
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val ticket = response.body()
            val result = TicketData(
                ticketId = ticket.ticketId,
                sop = ticket.sop,
                ticketType = ticket.ticketType ?: "dsar",
                status = ticket.status,
                priority = ticket.priority,
                email = ticket.email,
                userIdentifier = ticket.userIdentifier,
                submittedAt = ticket.submittedAt,
                deadline = ticket.deadline,
                lastUpdated = ticket.lastUpdated,
                completedAt = ticket.completedAt,
                automated = ticket.automated ?: false,
                notes = ticket.notes
            )
            logInfo(method, "Created ticket: ${result.ticketId}")

            result
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Get ticket statistics summary.
     */
    suspend fun getTicketStats(): TicketStatsData {
        val method = "getTicketStats"
        logInfo(method, "Fetching ticket statistics")

        return try {
            // Fetch all tickets and compute stats
            val allTickets = listTickets(limit = 1000)

            val pending = allTickets.count { it.status == "pending" }
            val inProgress = allTickets.count { it.status == "in_progress" }
            val completed = allTickets.count { it.status == "completed" }
            val failed = allTickets.count { it.status == "failed" || it.status == "cancelled" }
            val urgent = allTickets.count { it.priority >= 8 }

            val stats = TicketStatsData(
                total = allTickets.size,
                pending = pending,
                inProgress = inProgress,
                completed = completed,
                failed = failed,
                urgent = urgent
            )
            logInfo(method, "Ticket stats: total=${stats.total}, pending=$pending, inProgress=$inProgress, completed=$completed")

            stats
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    // ===== Play Integrity (Android Device Attestation) =====

    /**
     * Get a nonce for Play Integrity verification from Python backend.
     * The backend calls CIRISVerify FFI to get the nonce from the registry.
     */
    suspend fun getPlayIntegrityNonce(): PlayIntegrityNonceResult {
        val method = "getPlayIntegrityNonce"
        logInfo(method, "Requesting Play Integrity nonce from Python API")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 30000
                    connectTimeoutMillis = 15000
                    socketTimeoutMillis = 30000
                }
            }

            val response = client.get("$baseUrl/v1/setup/play-integrity/nonce") {
                headers {
                    accessToken?.let { append(HttpHeaders.Authorization, "Bearer $it") }
                }
            }

            client.close()

            if (response.status.isSuccess()) {
                val body = response.bodyAsText()
                logDebug(method, "Response body: ${body.length} characters")

                // Parse response - expect {"data": {"nonce": "..."}}
                val json = Json { ignoreUnknownKeys = true }
                val parsed = json.decodeFromString<PlayIntegrityNonceApiResponse>(body)
                val nonce = parsed.data?.get("nonce")

                if (nonce != null) {
                    logInfo(method, "Got nonce: ${nonce.take(20)}...")
                    PlayIntegrityNonceResult(nonce = nonce)
                } else {
                    logError(method, "No nonce in response")
                    PlayIntegrityNonceResult(error = "No nonce in response")
                }
            } else {
                val errorBody = response.bodyAsText()
                logError(method, "HTTP ${response.status}: ${answerForLog(errorBody)}")
                PlayIntegrityNonceResult(error = "HTTP ${response.status}: $errorBody")
            }
        } catch (e: Exception) {
            logException(method, e)
            PlayIntegrityNonceResult(error = e.message ?: "Unknown error")
        }
    }

    /**
     * Verify a Play Integrity token via Python backend.
     * The backend calls CIRISVerify FFI to verify the token with the registry.
     */
    suspend fun verifyPlayIntegrity(token: String, nonce: String): PlayIntegrityVerifyResult {
        val method = "verifyPlayIntegrity"
        logInfo(method, "Verifying Play Integrity token via Python API")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 45000
                    connectTimeoutMillis = 15000
                    socketTimeoutMillis = 45000
                }
            }

            val response = client.post("$baseUrl/v1/setup/play-integrity/verify") {
                headers {
                    accessToken?.let { append(HttpHeaders.Authorization, "Bearer $it") }
                }
                contentType(ContentType.Application.Json)
                setBody("""{"token": "$token", "nonce": "$nonce"}""")
            }

            client.close()

            if (response.status.isSuccess()) {
                val body = response.bodyAsText()
                logDebug(method, "Response body: ${body.length} characters")

                val json = Json { ignoreUnknownKeys = true }
                val parsed = json.decodeFromString<PlayIntegrityVerifyApiResponse>(body)
                val data = parsed.data

                if (data != null) {
                    logInfo(method, "Verification result: verified=${data.verified}, verdict=${data.verdict}")
                    PlayIntegrityVerifyResult(
                        verified = data.verified,
                        verdict = data.verdict,
                        meetsStrongIntegrity = data.meetsStrongIntegrity,
                        meetsDeviceIntegrity = data.meetsDeviceIntegrity,
                        meetsBasicIntegrity = data.meetsBasicIntegrity
                    )
                } else {
                    logError(method, "No data in response")
                    PlayIntegrityVerifyResult(error = "No data in response")
                }
            } else {
                val errorBody = response.bodyAsText()
                logError(method, "HTTP ${response.status}: ${answerForLog(errorBody)}")
                PlayIntegrityVerifyResult(error = "HTTP ${response.status}: $errorBody")
            }
        } catch (e: Exception) {
            logException(method, e)
            PlayIntegrityVerifyResult(error = e.message ?: "Unknown error")
        }
    }

    /**
     * Report Play Integrity token acquisition failure.
     * Called when Google Play Integrity API fails (e.g., error -16).
     * This allows CIRISVerify to mark device attestation as failed (not pending).
     * Added in CIRISVerify 1.5.3.
     */
    suspend fun reportPlayIntegrityFailed(errorCode: Int, errorMessage: String): Boolean {
        val method = "reportPlayIntegrityFailed"
        logInfo(method, "Reporting Play Integrity failure: code=$errorCode")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 15000
                    connectTimeoutMillis = 10000
                    socketTimeoutMillis = 15000
                }
            }

            // Properly escape error message for JSON (handles newlines, quotes, control chars)
            val escapedMessage = errorMessage
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t")

            val response = client.post("$baseUrl/v1/setup/play-integrity/failed") {
                headers {
                    accessToken?.let { append(HttpHeaders.Authorization, "Bearer $it") }
                }
                contentType(ContentType.Application.Json)
                setBody("""{"error_code": $errorCode, "error_message": "$escapedMessage"}""")
            }

            client.close()

            if (response.status.isSuccess()) {
                logInfo(method, "Successfully reported Play Integrity failure")
                true
            } else {
                val errorBody = response.bodyAsText()
                logError(method, "Failed to report: HTTP ${response.status}: ${answerForLog(errorBody)}")
                false
            }
        } catch (e: Exception) {
            logException(method, e)
            false
        }
    }

    // ===== Scheduler Methods =====

    /**
     * List scheduled tasks.
     */
    suspend fun getScheduledTasks(
        status: String? = null,
        limit: Int = 50
    ): ScheduledTasksListData {
        val method = "getScheduledTasks"
        logInfo(method, "Fetching scheduled tasks (status=$status, limit=$limit)")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 30000
                    connectTimeoutMillis = 15000
                    socketTimeoutMillis = 30000
                }
            }

            val urlBuilder = StringBuilder("$baseUrl/v1/scheduler/tasks?limit=$limit")
            if (status != null) {
                urlBuilder.append("&status=$status")
            }

            val response = client.get(urlBuilder.toString()) {
                headers {
                    accessToken?.let { append(HttpHeaders.Authorization, "Bearer $it") }
                }
            }

            client.close()

            if (response.status.isSuccess()) {
                val body = response.bodyAsText()
                logDebug(method, "Response body: ${body.length} characters")

                val json = Json { ignoreUnknownKeys = true }
                val parsed = json.decodeFromString<ScheduledTasksApiResponse>(body)
                val data = parsed.data

                if (data != null) {
                    logInfo(method, "Fetched ${data.tasks.size} tasks")
                    data
                } else {
                    // No envelope is no reading, not a scheduler that holds no task.
                    throw Exception("Scheduled tasks: API returned null data")
                }
            } else {
                val errorBody = response.bodyAsText()
                logError(method, "HTTP ${response.status}: ${answerForLog(errorBody)}")
                throw answered(response, "Failed to fetch scheduled tasks: HTTP ${response.status}")
            }
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Get scheduler statistics.
     */
    suspend fun getSchedulerStats(): SchedulerStatsData {
        val method = "getSchedulerStats"
        logInfo(method, "Fetching scheduler stats")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 30000
                    connectTimeoutMillis = 15000
                    socketTimeoutMillis = 30000
                }
            }

            val response = client.get("$baseUrl/v1/scheduler/stats") {
                headers {
                    accessToken?.let { append(HttpHeaders.Authorization, "Bearer $it") }
                }
            }

            client.close()

            if (response.status.isSuccess()) {
                val body = response.bodyAsText()
                logDebug(method, "Response body: ${body.length} characters")

                val json = Json { ignoreUnknownKeys = true }
                val parsed = json.decodeFromString<SchedulerStatsApiResponse>(body)
                val data = parsed.data

                if (data != null) {
                    logInfo(method, "Stats: pending=${data.tasksPending}, completed=${data.tasksCompletedTotal}")
                    data
                } else {
                    // No envelope is no reading — not a scheduler that did nothing.
                    throw Exception("Scheduler stats: API returned null data")
                }
            } else {
                val errorBody = response.bodyAsText()
                logError(method, "HTTP ${response.status}: ${answerForLog(errorBody)}")
                throw answered(response, "Failed to fetch scheduler stats: HTTP ${response.status}")
            }
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Create a new scheduled task.
     */
    suspend fun createScheduledTask(
        name: String,
        goalDescription: String,
        triggerPrompt: String,
        deferUntil: String? = null,
        scheduleCron: String? = null
    ): ScheduledTaskData {
        val method = "createScheduledTask"
        logInfo(method, "Creating a scheduled task")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 30000
                    connectTimeoutMillis = 15000
                    socketTimeoutMillis = 30000
                }
            }

            val requestBody = schedulerCreateBody(name, goalDescription, triggerPrompt, deferUntil, scheduleCron)

            val response = client.post("$baseUrl/v1/scheduler/tasks") {
                headers {
                    accessToken?.let { append(HttpHeaders.Authorization, "Bearer $it") }
                }
                contentType(ContentType.Application.Json)
                setBody(requestBody)
            }

            client.close()

            if (response.status.isSuccess()) {
                val body = response.bodyAsText()
                logDebug(method, "Response body: ${body.length} characters")

                val json = Json { ignoreUnknownKeys = true }
                val parsed = json.decodeFromString<ScheduledTaskApiResponse>(body)
                val data = parsed.data

                if (data != null) {
                    logInfo(method, "Created task: ${data.taskId}")
                    data
                } else {
                    throw Exception("No task data in response")
                }
            } else {
                val errorBody = response.bodyAsText()
                logError(method, "HTTP ${response.status}: ${answerForLog(errorBody)}")
                throw answered(response, "Failed to create task: HTTP ${response.status}")
            }
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Cancel a scheduled task. Returns when the AI assistant cancelled it; any other answer, and none, is thrown.
     */
    suspend fun cancelScheduledTask(taskId: String) {
        val method = "cancelScheduledTask"
        logInfo(method, "Cancelling task: $taskId")

        try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true })
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = 30000
                    connectTimeoutMillis = 15000
                    socketTimeoutMillis = 30000
                }
            }

            val response = client.delete("$baseUrl/v1/scheduler/tasks/$taskId") {
                headers {
                    accessToken?.let { append(HttpHeaders.Authorization, "Bearer $it") }
                }
            }

            client.close()

            if (response.status.isSuccess()) {
                logInfo(method, "Task cancelled successfully")
            } else {
                val errorBody = response.bodyAsText()
                logError(method, "HTTP ${response.status}: ${answerForLog(errorBody)}")
                throw answered(response, "Failed to cancel task: HTTP ${response.status}")
            }
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    // ===== Telemetry Export Destinations API =====

    /**
     * Get all telemetry export destinations.
     */
    suspend fun getExportDestinations(): List<ExportDestination> {
        val method = "getExportDestinations"
        logInfo(method, "Fetching export destinations")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 30000
                connectTimeoutMillis = 10000
            }
        }

        return try {
            val response = client.get("$baseUrl/v1/telemetry/export/destinations") {
                authHeader()?.let { header("Authorization", it) }
            }

            logDebug(method, "Response: status=${response.status}")

            if (!response.status.isSuccess()) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val apiResponse: DestinationsListApiResponse = response.body()
            val data = apiResponse.data ?: throw RuntimeException("API returned null data")
            logInfo(method, "Fetched ${data.total} export destinations")

            data.destinations
        } catch (e: Exception) {
            logException(method, e)
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Get a specific export destination by ID.
     */
    suspend fun getExportDestination(destinationId: String): ExportDestination {
        val method = "getExportDestination"
        logInfo(method, "Fetching export destination: $destinationId")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 30000
                connectTimeoutMillis = 10000
            }
        }

        return try {
            val response = client.get("$baseUrl/v1/telemetry/export/destinations/$destinationId") {
                authHeader()?.let { header("Authorization", it) }
            }

            logDebug(method, "Response: status=${response.status}")

            if (!response.status.isSuccess()) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val apiResponse: ExportDestinationResponse = response.body()
            apiResponse.data ?: throw RuntimeException("API returned null data")
        } catch (e: Exception) {
            logException(method, e)
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Create a new export destination.
     */
    suspend fun createExportDestination(destination: ExportDestinationCreate): ExportDestination {
        val method = "createExportDestination"
        logInfo(method, "Creating an export destination")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 30000
                connectTimeoutMillis = 10000
            }
        }

        return try {
            val response = client.post("$baseUrl/v1/telemetry/export/destinations") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(destination)
            }

            logDebug(method, "Response: status=${response.status}")

            if (!response.status.isSuccess()) {
                // Not the body: a 422 repeats what was sent, and the credential may be in it.
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val apiResponse: ExportDestinationResponse = response.body()
            val data = apiResponse.data ?: throw RuntimeException("API returned null data")
            logInfo(method, "Created export destination: ${data.id}")

            data
        } catch (e: Exception) {
            logException(method, e)
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Update an existing export destination: only what [update] names changes, and with [clearCredential] the stored
     * credential goes too ([ai.ciris.mobile.shared.models.updateBody]).
     */
    suspend fun updateExportDestination(destinationId: String, update: ExportDestinationUpdate, clearCredential: Boolean = false): ExportDestination {
        val method = "updateExportDestination"
        logInfo(method, "Updating export destination: $destinationId")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 30000
                connectTimeoutMillis = 10000
            }
        }

        return try {
            val response = client.put("$baseUrl/v1/telemetry/export/destinations/$destinationId") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(ai.ciris.mobile.shared.models.updateBody(update, clearCredential))
            }

            logDebug(method, "Response: status=${response.status}")

            if (!response.status.isSuccess()) {
                // Not the body: a 422 repeats what was sent, and the credential may be in it.
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val apiResponse: ExportDestinationResponse = response.body()
            val data = apiResponse.data ?: throw RuntimeException("API returned null data")
            logInfo(method, "Updated export destination: ${data.id}")

            data
        } catch (e: Exception) {
            logException(method, e)
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Delete an export destination. THROWS what the answer was: a no ([AnsweredError]) and no answer are told apart by
     * the caller, and used to be the same `false`.
     */
    suspend fun deleteExportDestination(destinationId: String) {
        val method = "deleteExportDestination"
        logInfo(method, "Deleting export destination: $destinationId")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 30000
                connectTimeoutMillis = 10000
            }
        }

        try {
            val response = client.delete("$baseUrl/v1/telemetry/export/destinations/$destinationId") {
                authHeader()?.let { header("Authorization", it) }
            }

            logDebug(method, "Response: status=${response.status}")

            if (!response.status.isSuccess()) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            logInfo(method, "Deleted export destination: $destinationId")
        } catch (e: Exception) {
            logException(method, e)
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Test connectivity to an export destination: what the AI assistant said the endpoint did. THROWS when the AI
     * assistant said no to the test, and when it did not answer: neither is the endpoint failing.
     */
    suspend fun testExportDestination(destinationId: String): TestResult {
        val method = "testExportDestination"
        logInfo(method, "Testing export destination: $destinationId")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 30000
                connectTimeoutMillis = 10000
            }
        }

        return try {
            val response = client.post("$baseUrl/v1/telemetry/export/destinations/$destinationId/test") {
                authHeader()?.let { header("Authorization", it) }
            }

            logDebug(method, "Response: status=${response.status}")

            if (!response.status.isSuccess()) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val apiResponse: TestResultApiResponse = response.body()
            val data = apiResponse.data ?: throw RuntimeException("API returned null data")
            logInfo(method, "Test result: success=${data.success}, message=${data.message}")

            data
        } catch (e: Exception) {
            logException(method, e)
            throw e
        } finally {
            client.close()
        }
    }

    // ===== My Data API (DSAR Self-Service) =====

    /**
     * Get lens identifier and accord metrics status.
     * Returns the hashed agent ID used in CIRISLens traces.
     */
    suspend fun getLensIdentifier(): LensIdentifierData {
        val method = "getLensIdentifier"
        logInfo(method, "Fetching lens identifier")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 15000
                connectTimeoutMillis = 10000
            }
        }

        return try {
            val response = client.get("$baseUrl/v1/my-data/lens-identifier") {
                authHeader()?.let { header("Authorization", it) }
            }

            logDebug(method, "Response: status=${response.status}")

            if (!response.status.isSuccess()) {
                logError(method, "API returned non-success status: ${response.status}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val apiResponse: MyDataApiResponse = response.body()
            val data = apiResponse.data ?: throw RuntimeException("API returned null data")
            logInfo(method, "Lens identifier fetched: hash=${data.agentIdHash?.take(8)}...")

            LensIdentifierData(
                agentIdHash = data.agentIdHash ?: "",
                agentId = data.agentId ?: "",
                consentGiven = data.consentGiven ?: false,
                consentTimestamp = data.consentTimestamp,
                traceLevel = data.traceLevel,
                tracesSent = data.tracesSent ?: 0,
                endpointUrl = data.endpointUrl,
                captureOnAgent = data.federationConsents?.capture,
                federationConsentsPresent = data.federationConsents != null,
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Request deletion of CIRISLens traces (DSAR Article 17 self-service).
     * This is irreversible - all traces associated with this agent are deleted.
     */
    suspend fun deleteLensTraces(reason: String? = null): LensDeletionResult {
        val method = "deleteLensTraces"
        logInfo(method, "Requesting deletion of lens traces")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 30000
                connectTimeoutMillis = 10000
            }
        }

        return try {
            val response = client.delete("$baseUrl/v1/my-data/lens-traces") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(LensDeletionRequest(confirm = true, reason = reason))
            }

            logDebug(method, "Response: status=${response.status}")

            if (!response.status.isSuccess()) {
                val errorBody = response.bodyAsText()
                logError(method, "API returned non-success status: ${response.status}")
                val refusal = NodeRefusal.fromBody(response.status.value, errorBody)
                return LensDeletionResult(
                    success = false,
                    agentIdHash = null,
                    status = "error",
                    message = "API error: HTTP ${response.status}",
                    lensRequestAccepted = false,
                    localConsentRevoked = false,
                    noAnswer = noAnswerFor(response.status.value, refusal.reasonId),
                    reasonId = refusal.reasonId,
                    refusal = answered(response, "API error: HTTP ${response.status}"),
                )
            }

            val apiResponse: DeletionApiResponse = response.body()
            val data = apiResponse.data
            logInfo(method, "Deletion result: status=${data?.status}, lensAccepted=${data?.lensRequestAccepted}")

            LensDeletionResult(
                refusal = if (apiResponse.success == true) null
                    else AnsweredError("Deletion not taken", NodeRefusal(null, data?.message ?: apiResponse.message, response.status.value)),
                success = apiResponse.success ?: false,
                agentIdHash = data?.agentIdHash,
                status = data?.status ?: "unknown",
                message = data?.message ?: apiResponse.message ?: "Unknown response",
                lensRequestAccepted = data?.lensRequestAccepted ?: false,
                localConsentRevoked = data?.localConsentRevoked ?: false
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logException(method, e)
            // Nothing came back: the request may have been filed.
            LensDeletionResult(
                success = false,
                agentIdHash = null,
                status = "error",
                message = "No answer",
                lensRequestAccepted = false,
                localConsentRevoked = false,
                noAnswer = true,
            )
        } finally {
            client.close()
        }
    }

    /**
     * Get current accord metrics settings.
     */
    suspend fun getAccordSettings(): AccordSettingsData {
        val method = "getAccordSettings"
        logInfo(method, "Fetching accord settings")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 15000
                connectTimeoutMillis = 10000
            }
        }

        return try {
            val response = client.get("$baseUrl/v1/my-data/accord-settings") {
                authHeader()?.let { header("Authorization", it) }
            }

            logDebug(method, "Response: status=${response.status}")

            if (!response.status.isSuccess()) {
                val errorBody = response.bodyAsText()
                logError(method, "API returned non-success status: ${response.status}, answer: ${answerForLog(errorBody)}")
                // 404 means adapter not loaded from API's perspective
                if (response.status.value == 404) {
                    logWarn(method, "Accord adapter not found by API - may not be registered with RuntimeAdapterManager")
                }
                throw answered(response, "API error: HTTP ${response.status}")
            }

            // Log raw response for debugging
            val rawBody = response.bodyAsText()
            logDebug(method, "Raw response body: ${rawBody.length} characters")

            // Re-parse since we consumed the body
            val apiResponse: AccordSettingsApiResponse = jsonConfig.decodeFromString(rawBody)
            val data = apiResponse.data
            if (data == null) {
                logError(method, "API returned success but data is null: ${answerForLog(rawBody)}")
                throw RuntimeException("API returned null data")
            }
            logInfo(method, "Accord settings: consent=${data.consentGiven}, level=${data.traceLevel}, " +
                    "eventsSent=${data.eventsSent}, agentIdHash=${data.agentIdHash?.take(8)}...")

            AccordSettingsData(
                agentIdHash = data.agentIdHash ?: "",
                consentGiven = data.consentGiven ?: false,
                consentTimestamp = data.consentTimestamp,
                traceLevel = data.traceLevel,
                endpointUrl = data.endpointUrl,
                eventsSent = data.eventsSent ?: 0,
                eventsReceived = data.eventsReceived ?: 0,
                eventsQueued = data.eventsQueued ?: 0
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Get the CIRIS capacity (ratchet) score for this agent's template.
     *
     * Used by the Interact-screen cell visualization as ambient state —
     * the five CIRIS factor scores drive visual dials (nucleus opacity,
     * bus-arc crispness, breathing steadiness, opening churn, mote warmth).
     *
     * Proxied through the agent backend, which caches for 15 minutes
     * against the enrichment cache. Safe to call on every Interact entry.
     */
    suspend fun getCapacity(): CapacityData {
        val method = "getCapacity"
        logInfo(method, "Fetching CIRIS capacity (scope=both)")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                // Generous timeouts: backend lens call can take 8s, plus
                // Chaquopy async overhead on Android. Socket timeout must
                // match request timeout or Ktor defaults to 10s.
                requestTimeoutMillis = 20000
                connectTimeoutMillis = 10000
                socketTimeoutMillis = 20000
            }
        }

        return try {
            // scope=both returns fleet (composite_score/factors) AND the
            // per-occurrence local_score. Fleet-only clients stay
            // compatible — the backend ignores unknown scope values
            // as a 400, but this known value is always safe.
            val response = client.get("$baseUrl/v1/my-data/capacity?scope=both") {
                authHeader()?.let { header("Authorization", it) }
            }

            if (!response.status.isSuccess()) {
                val errorBody = response.bodyAsText()
                logError(method, "API returned non-success: ${response.status} answer=${answerForLog(errorBody)}")
                throw answered(response, "API error: HTTP ${response.status}")
            }

            val apiResponse: CapacityApiResponse = response.body()
            val data = apiResponse.data ?: throw RuntimeException("API returned null data")
            val factors = data.factors

            logInfo(method, "Capacity: ${data.agentName} ${data.category} " +
                    "fleet=${data.compositeScore} local=${data.localScore} cached=${data.cached}")

            // ONE PATH, TWO PAYLOADS. The agent answers this URL with
            // {composite_score, factors{…}}; CIRISServer answers the SAME URL
            // with {subjects[{rows[…]}], unscored, truncated} (capacity_read.rs,
            // CIRISServer#580) — a list of attestations, not a score. Every
            // field used to fall through `?: 0.0`, so a node build rendered a
            // composite of 0.00 and five factors at 0.00 under the live marker
            // because the fetch "succeeded" (CSD-004). Reading a missing value
            // as a zero is a score where there is none: an unrecognised payload
            // RAISES, and the page says the read failed. Reconciling
            // the two shapes is CIRISServer#659.
            val composite = data.compositeScore
            val c = factors?.C?.score
            val iInt = factors?.iInt?.score
            val r = factors?.R?.score
            val iInc = factors?.iInc?.score
            val s = factors?.S?.score
            if (composite == null || c == null || iInt == null || r == null || iInc == null || s == null) {
                throw CapacityPayloadUnrecognised(
                    "capacity payload carries no composite score and five factors " +
                        "(composite=$composite, factors=${factors != null}); " +
                        "not scored rather than scored zero (CIRISServer#659)"
                )
            }

            CapacityData(
                agentName = data.agentName ?: "",
                compositeScore = composite,
                fragilityIndex = data.fragilityIndex,
                category = data.category,
                c = c,
                iInt = iInt,
                r = r,
                iInc = iInc,
                s = s,
                windowStart = data.metadata?.windowStart,
                windowEnd = data.metadata?.windowEnd,
                cached = data.cached ?: false,
                localScore = data.localScore,
                localCategory = data.localCategory,
                scope = apiResponse.metadata?.scope,
            )
        } finally {
            client.close()
        }
    }

    /**
     * Update accord metrics settings (consent and/or trace level).
     */
    suspend fun updateAccordSettings(
        consentGiven: Boolean? = null,
        traceLevel: String? = null,
        edition: ai.ciris.mobile.shared.models.capability.NodeEdition =
            ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN,
    ): AccordSettingsUpdateResult {
        val method = "updateAccordSettings"
        // On edition 2 the capture switch is the node's: consent_given is not sent
        // (the agent answers 409 to it) and trace_level goes alone.
        val requestBody = accordSettingsBody(edition, consentGiven, traceLevel)
        if (requestBody == null) {
            logInfo(method, "Nothing to send for edition=$edition")
            return AccordSettingsUpdateResult(success = true, message = "Nothing to send", changes = emptyList(), nothingToSend = true)
        }
        logInfo(method, "Updating accord settings: consent=${requestBody.consentGiven}, level=$traceLevel")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 15000
                connectTimeoutMillis = 10000
            }
        }

        return try {
            val response = client.put("$baseUrl/v1/my-data/accord-settings") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(requestBody)
            }

            logDebug(method, "Response: status=${response.status}")

            if (!response.status.isSuccess()) {
                val errorBody = response.bodyAsText()
                logError(method, "API returned non-success status: ${response.status}")
                // 409 capture_switch_is_node_config is an ANSWER (the setting is the
                // node's), read by member; the agent's message is not kept.
                val refusal = TraceCaptureWire.readSwitchRefusal(response.status.value, errorBody)
                val said = answered(response, "API error: HTTP ${response.status}")
                return AccordSettingsUpdateResult(
                    success = false,
                    message = "API error: HTTP ${response.status}",
                    changes = emptyList(),
                    captureRefusal = refusal,
                    refusal = said,
                    noAnswer = noAnswerFor(said.status, said.refusal.reasonId),
                )
            }

            val apiResponse: AccordUpdateApiResponse = response.body()
            logInfo(method, "Settings updated: ${apiResponse.data?.changes}")

            AccordSettingsUpdateResult(
                success = apiResponse.success ?: false,
                message = apiResponse.message ?: "Settings updated",
                changes = apiResponse.data?.changes ?: emptyList()
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logException(method, e)
            AccordSettingsUpdateResult(
                success = false,
                message = "Error: ${e.message}",
                changes = emptyList(),
                noAnswer = true,
            )
        } finally {
            client.close()
        }
    }

    /**
     * Read the capture switch on the NODE: `GET {nodeUrl}/v1/config/traces.capture`
     * with the owner session. 200 entry is its value; 404 is OFF (unset); anything
     * else, or no answer, is NOT_KNOWN. Logs the status only.
     */
    suspend fun getTraceCapture(
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): CaptureSetting {
        val method = "getTraceCapture"
        val client = federationHttpClient(requestTimeoutMillis = 15_000)
        return try {
            val response = client.get("$nodeUrl/v1/config/traces.capture") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val raw = response.bodyAsText()
            logInfo(method, "GET v1/config/traces.capture -> ${response.status.value}")
            TraceCaptureWire.readNodeEntry(response.status.value, raw)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logInfo(method, "GET v1/config/traces.capture -> no answer (${e::class.simpleName})")
            CaptureSetting.NOT_KNOWN
        } finally {
            client.close()
        }
    }

    /**
     * Write the capture switch on the NODE: `PUT {nodeUrl}/v1/config/traces.capture
     * {"value": true|false}` with the owner session. 200 is done; a refusal keeps its
     * status and `reason_id` (the node's sentence is not kept); no answer is no answer.
     * Logs status and reason id only.
     */
    suspend fun putTraceCapture(
        value: Boolean,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): CaptureWrite {
        val method = "putTraceCapture"
        val client = federationHttpClient(requestTimeoutMillis = 20_000)
        return try {
            val response = client.put("$nodeUrl/v1/config/traces.capture") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody("{\"value\":$value}")
            }
            val raw = response.bodyAsText()
            val status = response.status.value
            if (response.status.isSuccess()) {
                logInfo(method, "PUT v1/config/traces.capture -> $status")
                CaptureWrite.Done(value)
            } else {
                val refusal = NodeRefusal.fromBody(status, raw)
                logInfo(method, "PUT v1/config/traces.capture -> $status reason=${refusal.reasonId}")
                // A bare 404 (empty body) is a node without the route; a GET 404 is a different
                // thing (the key is unset = off) and is read as such by getTraceCapture.
                if (status == 404 && raw.isBlank()) CaptureWrite.NotServed else CaptureWrite.Refused(status, refusal.reasonId)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logInfo(method, "PUT v1/config/traces.capture -> no answer (${e::class.simpleName})")
            CaptureWrite.NoAnswer
        } finally {
            client.close()
        }
    }

    /**
     * The owner's consent to analysis of their agent's traces on a 0.6 node
     * ([CAPACITY_ANALYSIS_PATH]): [verb] is GET, POST or DELETE. The POST sends `{}` and no
     * recipient key. Logs status and reason id only; never resends: a caller that gets
     * [CapacityAnswer.NoAnswer] reads once with GET and says "not known" if that fails too.
     */
    private suspend fun capacityCall(
        verb: io.ktor.http.HttpMethod,
        nodeUrl: String,
        token: String?,
    ): CapacityAnswer {
        val method = "capacityAnalysis"
        val client = federationHttpClient(requestTimeoutMillis = 20_000)
        return try {
            val response = client.request("$nodeUrl$CAPACITY_ANALYSIS_PATH") {
                this.method = verb
                token?.let { header("Authorization", "Bearer $it") }
                if (verb == io.ktor.http.HttpMethod.Post) {
                    contentType(ContentType.Application.Json)
                    setBody("{}")
                }
            }
            val status = response.status.value
            val answer = capacityAnswerOf(status, response.bodyAsText())
            logInfo(method, "${verb.value} $CAPACITY_ANALYSIS_PATH -> $status" + ((answer as? CapacityAnswer.Refused)?.let { " reason=${it.reasonId}" } ?: ""))
            answer
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logInfo(method, "${verb.value} $CAPACITY_ANALYSIS_PATH -> no answer (${e::class.simpleName})")
            CapacityAnswer.NoAnswer
        } finally {
            client.close()
        }
    }

    /** Grant analysis of this agent's traces: POST to [CAPACITY_ANALYSIS_PATH] with `{}`. */
    suspend fun grantCapacityAnalysis(nodeUrl: String = LOCAL_NODE_URL, token: String? = accessToken): CapacityAnswer =
        capacityCall(io.ktor.http.HttpMethod.Post, nodeUrl, token)

    /** Withdraw it: DELETE on [CAPACITY_ANALYSIS_PATH]. */
    suspend fun withdrawCapacityAnalysis(nodeUrl: String = LOCAL_NODE_URL, token: String? = accessToken): CapacityAnswer =
        capacityCall(io.ktor.http.HttpMethod.Delete, nodeUrl, token)

    /** Read the stance: GET on [CAPACITY_ANALYSIS_PATH]. */
    suspend fun readCapacityAnalysis(nodeUrl: String = LOCAL_NODE_URL, token: String? = accessToken): CapacityAnswer =
        capacityCall(io.ktor.http.HttpMethod.Get, nodeUrl, token)

    // ===== Data Management API (Admin-protected) =====

    /**
     * Reset account data while PRESERVING signing key.
     *
     * This operation:
     * - Deletes databases, logs, and cached data
     * - Deletes .env configuration (triggers setup wizard)
     * - PRESERVES the signing key
     *
     * Requires ADMIN role.
     *
     * @param reason Optional reason for reset (for audit logging)
     * @return ResetAccountResult with success/failure status
     */
    suspend fun resetAccount(reason: String = "User requested reset"): ResetAccountResult {
        val method = "resetAccount"
        logInfo(method, "Requesting account reset (preserving signing key)")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 30000
                connectTimeoutMillis = 10000
            }
        }

        return try {
            val response = client.post("$baseUrl/v1/system/data/reset-account") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("confirm", true)
                    put("reason", reason)
                })
            }

            logDebug(method, "Response: status=${response.status}")

            if (!response.status.isSuccess()) {
                val errorBody = response.bodyAsText()
                logError(method, "API returned non-success status: ${response.status}")
                val refusal = NodeRefusal.fromBody(response.status.value, errorBody)
                return ResetAccountResult(
                    success = false,
                    message = "API error: HTTP ${response.status}",
                    signingKeyPreserved = false,
                    noAnswer = noAnswerFor(response.status.value, refusal.reasonId),
                    reasonId = refusal.reasonId,
                )
            }

            val apiResponse: ResetAccountApiResponse = response.body()
            // Note: SuccessResponse wrapper doesn't have top-level success - it's in data
            val dataSuccess = apiResponse.data?.success ?: false
            logInfo(method, "Reset result: success=$dataSuccess, preserved=${apiResponse.data?.signingKeyPreserved}")

            ResetAccountResult(
                reasonId = apiResponse.data?.reasonId,
                places = apiResponse.data?.notRemovedPlaces?.map { it.id },
                success = dataSuccess,
                message = apiResponse.data?.message ?: apiResponse.message ?: "Unknown response",
                signingKeyPreserved = apiResponse.data?.signingKeyPreserved ?: true,
                notRemoved = apiResponse.data?.notRemoved.orEmpty(),
                finishesOnRestart = apiResponse.data?.finishesOnRestart == true,
                answered = true,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logException(method, e)
            // Nothing came back: the node may have cleared its home.
            ResetAccountResult(
                success = false,
                message = "No answer",
                signingKeyPreserved = false,
                noAnswer = true,
            )
        } finally {
            client.close()
        }
    }

    /**
     * DANGER: Wipe signing key and ALL data.
     *
     * WARNING: THIS ACTION IS IRREVERSIBLE!
     *
     * This operation:
     * - DESTROYS the signing key
     * - Deletes ALL data (databases, logs, cache)
     * - Deletes .env configuration
     *
     * Anything that only this key can open is gone with it.
     *
     * Requires ADMIN role.
     *
     * @param reason Optional reason for wipe (for audit logging)
     * @return WipeSigningKeyResult with success/failure status
     */
    suspend fun wipeSigningKey(reason: String = "User requested complete identity wipe"): WipeSigningKeyResult {
        val method = "wipeSigningKey"
        logWarn(method, "DANGER: Requesting signing key wipe - the key will be DESTROYED")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 30000
                connectTimeoutMillis = 10000
            }
        }

        return try {
            val response = client.post("$baseUrl/v1/system/data/wipe-signing-key") {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("confirm", true)
                    // WIRE NAME, NOT A WALLET ROUTE. The wallet feature was
                    // removed (owner's ruling, 2026-12-13), and this route is
                    // the signing key's, so it stays. The server REQUIRES
                    // `confirm_wallet_loss: true` today and answers
                    // `data.wallet_access_destroyed`. It will accept
                    // `confirm_key_loss` in its next release; both names go
                    // from here then, not before.
                    put("confirm_wallet_loss", true)
                    put("reason", reason)
                })
            }

            logDebug(method, "Response: status=${response.status}")

            if (!response.status.isSuccess()) {
                val errorBody = response.bodyAsText()
                logError(method, "API returned non-success status: ${response.status}")
                val refusal = NodeRefusal.fromBody(response.status.value, errorBody)
                return WipeSigningKeyResult(
                    success = false,
                    message = "API error: HTTP ${response.status}",
                    walletAccessDestroyed = false,
                    noAnswer = noAnswerFor(response.status.value, refusal.reasonId),
                    reasonId = refusal.reasonId,
                )
            }

            val apiResponse: WipeSigningKeyApiResponse = response.body()
            // Note: SuccessResponse wrapper doesn't have top-level success - it's in data
            val dataSuccess = apiResponse.data?.success ?: false
            logWarn(method, "Wipe result: success=$dataSuccess, walletDestroyed=${apiResponse.data?.walletAccessDestroyed}")

            WipeSigningKeyResult(
                reasonId = apiResponse.data?.reasonId,
                places = apiResponse.data?.notRemovedPlaces?.map { it.id },
                success = dataSuccess,
                message = apiResponse.data?.message ?: apiResponse.message ?: "Unknown response",
                walletAccessDestroyed = apiResponse.data?.walletAccessDestroyed ?: true,
                notRemoved = apiResponse.data?.notRemoved.orEmpty(),
                finishesOnRestart = apiResponse.data?.finishesOnRestart == true,
                answered = true,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logException(method, e)
            // Nothing came back: the key may be gone.
            WipeSigningKeyResult(
                success = false,
                message = "No answer",
                walletAccessDestroyed = false,
                noAnswer = true,
            )
        } finally {
            client.close()
        }
    }

    /**
     * Update the user's preferred language on the backend.
     * Call this when the user changes language in settings to sync with server.
     *
     * @param languageCode ISO 639-1 language code (e.g., 'en', 'am', 'es')
     * @return true if successful, false otherwise
     */
    suspend fun updateUserLanguage(languageCode: String): Boolean {
        val method = "updateUserLanguage"
        logInfo(method, "Updating user language to: $languageCode")

        return try {
            val request = ai.ciris.api.models.UpdateUserSettingsRequest(
                preferredLanguage = languageCode
            )
            val response = usersApi.updateMySettingsV1UsersMeSettingsPut(
                updateUserSettingsRequest = request,
                authorization = authHeader()
            )
            logDebug(method, "Response: status=${response.status}")

            if (!response.success) {
                logError(method, "API returned non-success status: ${response.status}")
                return false
            }

            logInfo(method, "User language updated successfully to: $languageCode")
            true
        } catch (e: Exception) {
            logException(method, e, "languageCode=$languageCode")
            false
        }
    }

    // ===== Location Search API =====

    /**
     * Search for cities by name (typeahead autocomplete).
     * Uses GeoNames cities15000 data (33K+ cities with population > 15,000).
     *
     * @param query Search query (city name or partial)
     * @param countryCode Optional ISO 3166-1 alpha-2 country code to filter by
     * @param limit Maximum number of results (1-50, default 10)
     * @return LocationSearchResponse with matching cities
     */
    override suspend fun searchLocations(
        query: String,
        countryCode: String?,
        limit: Int
    ): LocationSearchResponse {
        val method = "searchLocations"
        // What a person types here is where they are: no log carries it.
        logInfo(method, "Searching locations: ${query.length} characters, countryCode=$countryCode, limit=$limit")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 10000
                connectTimeoutMillis = 5000
            }
        }

        return try {
            val urlBuilder = StringBuilder("$baseUrl/v1/setup/location-search?q=${query.encodeURLParameter()}")
            if (countryCode != null) {
                urlBuilder.append("&country=$countryCode")
            }
            urlBuilder.append("&limit=$limit")

            val response = client.get(urlBuilder.toString())
            if (!response.status.isSuccess()) throw answered(response, "Location search failed: ${response.status}")

            val body = response.body<LocationSearchApiResponse>()
            logDebug(method, "Found ${body.count} places")

            LocationSearchResponse(
                results = body.results.map { result ->
                    LocationResultData(
                        city = result.city,
                        region = result.region,
                        country = result.country,
                        countryCode = result.countryCode,
                        latitude = result.latitude,
                        longitude = result.longitude,
                        population = result.population,
                        timezone = result.timezone,
                        displayName = result.displayName
                    )
                },
                query = body.query,
                count = body.count
            )
        } catch (e: Exception) {
            // The address of the request carries the search, so only the kind of failure is logged. Typing on lets the
            // older search go, which is no failure.
            if (e !is kotlinx.coroutines.CancellationException) logError(method, "Location search failed: ${e::class.simpleName}")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Get list of all countries with currency information.
     * Returns 252 countries sorted alphabetically by name.
     */
    override suspend fun getCountries(): CountriesResponse {
        val method = "getCountries"
        logDebug(method, "Fetching countries list")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 15000
                connectTimeoutMillis = 10000
            }
        }

        return try {
            val response = client.get("$baseUrl/v1/setup/countries")

            if (!response.status.isSuccess()) {
                logError(method, "API returned error: ${response.status}")
                return CountriesResponse(countries = emptyList(), count = 0)
            }

            val body = response.body<CountriesApiResponse>()
            logDebug(method, "Got ${body.count} countries")

            CountriesResponse(
                countries = body.countries.map { country ->
                    CountryInfoData(
                        code = country.code,
                        name = country.name,
                        currencyCode = country.currencyCode,
                        currencyName = country.currencyName
                    )
                },
                count = body.count
            )
        } catch (e: Exception) {
            logException(method, e)
            CountriesResponse(countries = emptyList(), count = 0)
        }
    }

    /**
     * Update user's location in the .env file. `success = false` is the AI assistant's own no; any other no is
     * thrown with its status, and no answer as what it was (CSD-022).
     */
    override suspend fun updateUserLocation(location: LocationResultData): UpdateLocationResult {
        val method = "updateUserLocation"
        logInfo(method, "Saving the picked place")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 10000
                connectTimeoutMillis = 5000
            }
        }

        // Use a proper @Serializable data class instead of Map<String, Any>
        // to avoid "Serializer for subclass 'LinkedHashMap' is not found" errors
        @Serializable
        data class LocationUpdateRequest(
            val city: String,
            val region: String,
            val country: String,
            @SerialName("country_code") val countryCode: String,
            val latitude: Double,
            val longitude: Double,
            val timezone: String
        )

        val requestBody = LocationUpdateRequest(
            city = location.city,
            region = location.region ?: "",
            country = location.country,
            countryCode = location.countryCode,
            latitude = location.latitude,
            longitude = location.longitude,
            timezone = location.timezone ?: ""
        )

        return try {
            val response = client.post("$baseUrl/v1/setup/location") {
                header("Authorization", authHeader())
                contentType(ContentType.Application.Json)
                setBody(requestBody)
            }

            if (!response.status.isSuccess()) throw answered(response, "Location update failed: ${response.status}")

            @Serializable
            data class LocationUpdateResponse(
                val success: Boolean,
                val message: String,
                @SerialName("location_display") val locationDisplay: String
            )

            val body = response.body<LocationUpdateResponse>()
            logInfo(method, "The picked place: saved=${body.success}")

            UpdateLocationResult(
                success = body.success,
                message = body.message,
                locationDisplay = body.locationDisplay
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * Get current location from .env file. A failed read is thrown: it is not "no place set".
     */
    override suspend fun getCurrentLocation(): CurrentLocationData {
        val method = "getCurrentLocation"
        logDebug(method, "Fetching current location from backend")

        val client = agentHttpClient {
            install(ContentNegotiation) { json(jsonConfig) }
            install(HttpTimeout) {
                requestTimeoutMillis = 10000
                connectTimeoutMillis = 5000
            }
        }

        return try {
            val response = client.get("$baseUrl/v1/setup/location") {
                header("Authorization", authHeader())
            }

            if (!response.status.isSuccess()) throw answered(response, "Location read failed: ${response.status}")

            @Serializable
            data class CurrentLocationResponse(
                val configured: Boolean,
                val city: String? = null,
                val region: String? = null,
                val country: String? = null,
                val latitude: Double? = null,
                val longitude: Double? = null,
                val timezone: String? = null,
                @SerialName("display_name") val displayName: String? = null
            )

            val body = response.body<CurrentLocationResponse>()
            logDebug(method, "Location configured=${body.configured}")

            CurrentLocationData(
                configured = body.configured,
                city = body.city,
                region = body.region,
                country = body.country,
                latitude = body.latitude,
                longitude = body.longitude,
                timezone = body.timezone,
                displayName = body.displayName
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        } finally {
            client.close()
        }
    }

    // ===== Skill Import API =====

    /**
     * Preview an OpenClaw skill import without committing.
     */
    suspend fun previewSkillImport(skillMdContent: String, sourceUrl: String? = null): ai.ciris.mobile.shared.models.SkillPreviewData {
        val method = "previewSkillImport"
        val url = "$baseUrl/v1/system/adapters/import-skill/preview"
        val auth = authHeader()
        logInfo(method, "POST $url")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
            }
            val body = buildJsonObject {
                put("skill_md_content", JsonPrimitive(skillMdContent))
                sourceUrl?.let { put("source_url", JsonPrimitive(it)) }
            }

            val response: HttpResponse = client.post(url) {
                auth?.let { headers { append("Authorization", it) } }
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }

            if (response.status.value !in 200..299) {
                client.close()
                throw answered(response, "Skill preview failed: ${response.status}")
            }

            val responseText = response.body<String>()
            client.close()

            val json = Json { ignoreUnknownKeys = true }
            val obj = json.parseToJsonElement(responseText).jsonObject

            // One parse for the whole wire, `security` included (CSD-015).
            SkillImportWire.preview(obj)
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Validate an OpenClaw skill without importing.
     *
     * Parses the SKILL.md content, runs security scans, and returns
     * validation results without writing any files. Used by Skill Studio
     * for real-time validation feedback.
     */
    suspend fun validateSkill(skillMdContent: String): ai.ciris.mobile.shared.models.SkillValidateResult {
        val method = "validateSkill"
        val url = "$baseUrl/v1/system/adapters/import-skill/validate"
        val auth = authHeader()
        logInfo(method, "POST $url")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
            }
            val body = buildJsonObject {
                put("skill_md_content", JsonPrimitive(skillMdContent))
            }

            val response: HttpResponse = client.post(url) {
                auth?.let { headers { append("Authorization", it) } }
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }

            if (response.status.value !in 200..299) {
                client.close()
                throw answered(response, "Skill check failed: ${response.status}")
            }

            val responseText = response.body<String>()
            client.close()

            val json = Json { ignoreUnknownKeys = true }
            val obj = json.parseToJsonElement(responseText).jsonObject

            // Fails closed: a report with no verdict is not a pass (CSD-015).
            val security = SkillImportWire.securityReport(obj["security"]?.jsonObject)
                ?: ai.ciris.mobile.shared.models.SecurityReport()
            // `null` for every skill it does not clear: that answer is a report, not a failure.
            val preview = (obj["preview"] as? JsonObject)?.let { SkillImportWire.preview(it, security) }

            ai.ciris.mobile.shared.models.SkillValidateResult(
                valid = obj["valid"]?.jsonPrimitive?.boolean ?: false,
                errors = obj["errors"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                warnings = obj["warnings"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                security = security,
                preview = preview
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Import an OpenClaw skill as a CIRIS adapter.
     */
    suspend fun importSkill(skillMdContent: String, sourceUrl: String? = null, autoLoad: Boolean = true): ai.ciris.mobile.shared.models.SkillImportResult {
        val method = "importSkill"
        val url = "$baseUrl/v1/system/adapters/import-skill"
        val auth = authHeader()
        logInfo(method, "POST $url")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
            }
            val body = buildJsonObject {
                put("skill_md_content", JsonPrimitive(skillMdContent))
                sourceUrl?.let { put("source_url", JsonPrimitive(it)) }
                put("auto_load", JsonPrimitive(autoLoad))
            }

            val response: HttpResponse = client.post(url) {
                auth?.let { headers { append("Authorization", it) } }
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }

            if (response.status.value !in 200..299) {
                client.close()
                throw answered(response, "Skill import failed: ${response.status}")
            }

            val responseText = response.body<String>()
            client.close()

            val json = Json { ignoreUnknownKeys = true }
            val obj = json.parseToJsonElement(responseText).jsonObject

            val preview = (obj["preview"] as? JsonObject)?.let { SkillImportWire.preview(it) }

            ai.ciris.mobile.shared.models.SkillImportResult(
                success = obj["success"]?.jsonPrimitive?.boolean ?: false,
                moduleName = obj["module_name"]?.jsonPrimitive?.content ?: "",
                adapterPath = obj["adapter_path"]?.jsonPrimitive?.content ?: "",
                toolsCreated = obj["tools_created"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                message = obj["message"]?.jsonPrimitive?.content ?: "",
                autoLoaded = obj["auto_loaded"]?.jsonPrimitive?.boolean ?: false,
                preview = preview
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * List all previously imported skills.
     */
    suspend fun listImportedSkills(): List<ai.ciris.mobile.shared.models.ImportedSkillData> {
        val method = "listImportedSkills"
        val url = "$baseUrl/v1/system/adapters/imported-skills"
        val auth = authHeader()
        logInfo(method, "GET $url")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
            }
            val response: HttpResponse = client.get(url) {
                auth?.let { headers { append("Authorization", it) } }
            }

            if (response.status.value !in 200..299) {
                client.close()
                throw answered(response, "Failed to list imported skills: ${response.status}")
            }

            val responseText = response.body<String>()
            client.close()

            val json = Json { ignoreUnknownKeys = true }
            val obj = json.parseToJsonElement(responseText).jsonObject
            val skills = SkillImportWire.importedSkills(obj)

            logInfo(method, "Found ${skills.size} imported skills")
            skills
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    /**
     * Delete a previously imported skill.
     */
    suspend fun deleteImportedSkill(moduleName: String): Boolean {
        val method = "deleteImportedSkill"
        val url = "$baseUrl/v1/system/adapters/imported-skills/$moduleName"
        val auth = authHeader()
        logInfo(method, "DELETE $url")

        return try {
            val client = agentHttpClient {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                    })
                }
            }
            val response: HttpResponse = client.delete(url) {
                auth?.let { headers { append("Authorization", it) } }
            }
            // A refused removal RAISES with the agent's reason (404: not an
            // imported skill; 500: rmtree failed). It used to return false and
            // the screen could only say "failed" (CSD-015).
            if (response.status.value !in 200..299) {
                client.close()
                throw answered(response, "Skill removal failed: ${response.status}")
            }
            client.close()
            true
        } catch (e: Exception) {
            logException(method, e)
            throw e
        }
    }

    // ─── The operator surface (/v1/node/state) — CIRISServer #356/#369/#370 ───
    //
    // One read that answers "how is this node?": persist's node-state fold, edge's
    // withhold ledger, the trace-plane liveness band (#369) and the ingest refusal
    // rate (#370). `src/operator_surface.rs`. OWNER-gated.
    //
    // WHY THIS ONE RETURNS A RESULT INSTEAD OF THROWING, unlike its neighbours:
    // the surface's entire purpose is that "could not ask" and "there is nothing"
    // must not render the same. An unreachable node and a `red` node are exactly
    // that pair one level up — `red` is a real reading FROM A REACHABLE NODE — and
    // an exception erases which one happened by the time the UI sees it. So the
    // read outcome is modelled, not thrown: NodeStateReadout has five arms and the
    // caller must handle each.

    /**
     * Read the composed operator surface — `GET {nodeUrl}/v1/node/state`.
     *
     * Never throws for a reachable-but-unhappy node: a refusal (401/403/owner
     * unbound) is [NodeStateReadout.Refused], any other answer that is not the
     * reading (a 5xx; a 404, since every node this client serves mounts the
     * route) is [NodeStateReadout.Failed], an undecodable body is
     * [NodeStateReadout.Malformed], and no answer at all is
     * [NodeStateReadout.Unreachable]. Only [NodeStateReadout.Present] carries a
     * band, and only then does `green`/`yellow`/`red`/`unknown` mean anything.
     */
    suspend fun getNodeOperatorState(
        nodeUrl: String = baseUrl,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.NodeStateReadout {
        val method = "getNodeOperatorState"
        val client = federationHttpClient()
        return try {
            val response = client.get("$nodeUrl/v1/node/state") {
                token?.let { header("Authorization", "Bearer $it") }
            }
            val no = if (response.status.isSuccess()) null else answered(response, "API error: HTTP ${response.status}")
            val why = no?.let { refusedBecause(it.refusal, it.heldKind, it.carriedSession) }
            val raw = response.bodyAsText()
            when {
                // The node answered and declined. It is UP. Not a health reading,
                // and emphatically not `red`. The sentence follows from what was sent.
                why != null -> ai.ciris.mobile.shared.models.NodeStateReadout.Refused(why)
                // An answer all the same: "it did not answer" would be untrue.
                no != null -> ai.ciris.mobile.shared.models.NodeStateReadout.Failed(
                    "HTTP ${response.status.value}: ${raw.take(300)}", because = brokeBecause(no.refusal),
                )
                raw.isBlank() ->
                    ai.ciris.mobile.shared.models.NodeStateReadout.Malformed("empty body")
                else -> try {
                    ai.ciris.mobile.shared.models.NodeStateReadout.Present(
                        decodeFederationEnvelope(
                            raw,
                            ai.ciris.mobile.shared.models.NodeOperatorState.serializer(),
                        ),
                    )
                } catch (e: Exception) {
                    logException(method, e, "nodeUrl=$nodeUrl, decode")
                    ai.ciris.mobile.shared.models.NodeStateReadout.Malformed(
                        "${e::class.simpleName}: ${e.message}",
                    )
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            // The screen was left: nobody asked any more, and that is not "it did not answer".
            throw e
        } catch (e: Exception) {
            // No answer at all: transport, DNS, refused connection, timeout. THE
            // fifth state — it must not be dressed as a band.
            logException(method, e, "nodeUrl=$nodeUrl")
            ai.ciris.mobile.shared.models.NodeStateReadout.Unreachable(
                detail = "${e::class.simpleName}: ${e.message ?: "no response"}",
            )
        } finally {
            client.close()
        }
    }

    // ─── HOUSEHOLDS (/v1/families) — CSD-100 / CSD-101 ──────────────────────
    //
    // The node's nine household routes (CIRISServer 0.5.216, src/family_api.rs:1624-1632).
    // NODE-OWNED: every call takes the node URL, never $baseUrl (on a with-AI
    // install that is the agent, which does not proxy them — CIRISAgent#1213).
    // Every non-2xx throws NodeRefusal with the node's `family.*` id; a bare 404
    // with no id is a node that predates the routes. Reached through
    // [HouseholdsApi] / [ClientHouseholds], never directly from a screen.

    /** One household call: send, refuse by id on a non-2xx, return the body. */
    private suspend fun familyCall(
        method: String,
        verb: HttpMethod,
        nodeUrl: String,
        path: String,
        body: JsonObject? = null,
        query: Map<String, String> = emptyMap(),
        requestTimeoutMillis: Long = 30_000,
    ): String {
        logInfo(method, "${verb.value} $nodeUrl$path")
        val client = federationHttpClient(requestTimeoutMillis)
        return try {
            val response = client.request("$nodeUrl$path") {
                this.method = verb
                url { query.forEach { (k, v) -> parameters.append(k, v) } }
                authHeader()?.let { header("Authorization", it) }
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body.toString())
                }
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
            raw
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    private fun familyPath(familyId: String, tail: String = ""): String =
        "/v1/families/${familyId.encodeURLPathPart()}$tail"

    private fun familySignatures(signatures: List<ai.ciris.mobile.shared.models.federation.FamilySignatureDto>): JsonElement =
        jsonConfig.encodeToJsonElement(
            kotlinx.serialization.builtins.ListSerializer(ai.ciris.mobile.shared.models.federation.FamilySignatureDto.serializer()),
            signatures,
        )

    /** `GET /v1/families?after=` — one page; `resume` names the next. */
    suspend fun listFamilies(after: String?, nodeUrl: String = LOCAL_NODE_URL): ai.ciris.mobile.shared.models.federation.FamilyListResponse {
        val raw = familyCall("listFamilies", HttpMethod.Get, nodeUrl, "/v1/families", query = after?.let { mapOf("after" to it) } ?: emptyMap())
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.FamilyListResponse.serializer(), raw)
    }

    /** `POST /v1/families` — the caller becomes the founder; `members` are further founding members. */
    suspend fun createFamily(
        name: String,
        consensusProtocol: String?,
        members: List<String>,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.FamilyDto {
        val body = buildJsonObject {
            put("name", name)
            consensusProtocol?.let { put("consensus_protocol", it) }
            if (members.isNotEmpty()) put("members", JsonArray(members.map { JsonPrimitive(it) }))
        }
        val raw = familyCall("createFamily", HttpMethod.Post, nodeUrl, "/v1/families", body)
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.FamilyDto.serializer(), raw)
    }

    /** `DELETE /v1/families/{id}`. */
    suspend fun dissolveFamily(familyId: String, nodeUrl: String = LOCAL_NODE_URL) {
        familyCall("dissolveFamily", HttpMethod.Delete, nodeUrl, familyPath(familyId))
    }

    /**
     * `POST /v1/families/{id}/members` `{key_id, role?}`. Null when the node
     * ADDED them (0.5.216–0.5.217); the [InviteSent] when it answered 202
     * `{state: "invited"}` instead, which 0.5.218's alias for `…/invites` does —
     * an invitation, never a membership (CSD-106).
     */
    suspend fun addFamilyMember(
        familyId: String,
        keyId: String,
        role: String?,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.InviteSent? {
        val body = buildJsonObject { put("key_id", keyId); role?.let { put("role", it) } }
        val raw = familyCall("addFamilyMember", HttpMethod.Post, nodeUrl, familyPath(familyId, "/members"), body)
        return if (isInvitation(raw)) {
            jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.InviteSent.serializer(), raw)
        } else null
    }

    /** `DELETE /v1/families/{id}/members/{key_id}`. */
    suspend fun removeFamilyMember(familyId: String, keyId: String, nodeUrl: String = LOCAL_NODE_URL) {
        familyCall("removeFamilyMember", HttpMethod.Delete, nodeUrl, familyPath(familyId, "/members/${keyId.encodeURLPathPart()}"))
    }

    /** `POST /v1/families/{id}/members/{key_id}/role` `{role}`. */
    suspend fun changeFamilyRole(familyId: String, keyId: String, role: String, nodeUrl: String = LOCAL_NODE_URL) {
        val body = buildJsonObject { put("role", role) }
        familyCall("changeFamilyRole", HttpMethod.Post, nodeUrl, familyPath(familyId, "/members/${keyId.encodeURLPathPart()}/role"), body)
    }

    /** `POST /v1/families/{id}/leave`. */
    suspend fun leaveFamily(familyId: String, nodeUrl: String = LOCAL_NODE_URL) {
        familyCall("leaveFamily", HttpMethod.Post, nodeUrl, familyPath(familyId, "/leave"), buildJsonObject { })
    }

    /** `POST /v1/families/{id}/changes/envelope` `{action, key_id?, role?}`. */
    suspend fun proposeFamilyChange(
        familyId: String,
        action: String,
        keyId: String?,
        role: String?,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.FamilyChangeProposal {
        val body = buildJsonObject {
            put("action", action)
            keyId?.let { put("key_id", it) }
            role?.let { put("role", it) }
        }
        val raw = familyCall("proposeFamilyChange", HttpMethod.Post, nodeUrl, familyPath(familyId, "/changes/envelope"), body)
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.FamilyChangeProposal.serializer(), raw)
    }

    /** `POST /v1/families/{id}/changes/cosign` `{change_envelope, signatures}`. */
    suspend fun cosignFamilyChange(
        familyId: String,
        envelope: JsonObject,
        signatures: List<ai.ciris.mobile.shared.models.federation.FamilySignatureDto>,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.FamilyCosignResponse {
        val body = buildJsonObject { put("change_envelope", envelope); put("signatures", familySignatures(signatures)) }
        val raw = familyCall("cosignFamilyChange", HttpMethod.Post, nodeUrl, familyPath(familyId, "/changes/cosign"), body)
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.FamilyCosignResponse.serializer(), raw)
    }

    /** `POST /v1/families/{id}/changes/assemble` `{change_envelope, signatures}`. */
    suspend fun assembleFamilyChange(
        familyId: String,
        envelope: JsonObject,
        signatures: List<ai.ciris.mobile.shared.models.federation.FamilySignatureDto>,
        nodeUrl: String = LOCAL_NODE_URL,
    ) {
        val body = buildJsonObject { put("change_envelope", envelope); put("signatures", familySignatures(signatures)) }
        familyCall("assembleFamilyChange", HttpMethod.Post, nodeUrl, familyPath(familyId, "/changes/assemble"), body)
    }

    /**
     * `POST /v1/families/{id}/invites` `{key_id, role?}` → 202 [InviteSent]
     * (CIRISServer 0.5.218, `family_api.rs::invite`). ONE inviter signs: a
     * founder under `founder_only`, any member under a quorum. A bare 404 is a
     * node older than 0.5.218 (CSD-106).
     */
    suspend fun inviteFamilyMember(
        familyId: String,
        keyId: String,
        role: String?,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.InviteSent {
        val body = buildJsonObject { put("key_id", keyId); role?.let { put("role", it) } }
        val raw = familyCall("inviteFamilyMember", HttpMethod.Post, nodeUrl, familyPath(familyId, "/invites"), body)
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.InviteSent.serializer(), raw)
    }

    /** `GET /v1/families/{id}/invites` — every invitation into the household and its state. */
    suspend fun listFamilyInvites(
        familyId: String,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.GroupInviteList {
        val raw = familyCall("listFamilyInvites", HttpMethod.Get, nodeUrl, familyPath(familyId, "/invites"))
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.GroupInviteList.serializer(), raw)
    }

    /** `DELETE /v1/families/{id}/invites/{proposal_id}` — the proposer withdraws a pending invitation. */
    suspend fun withdrawFamilyInvite(
        familyId: String,
        proposalId: String,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.InviteWithdrawn {
        val raw = familyCall(
            "withdrawFamilyInvite", HttpMethod.Delete, nodeUrl,
            familyPath(familyId, "/invites/${proposalId.encodeURLPathPart()}"),
        )
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.InviteWithdrawn.serializer(), raw)
    }

    // ─── THE INVITEE'S INBOX (/v1/self/invites) — CSD-106 ───────────────────
    //
    // CIRISServer 0.5.218 `src/membership_invites.rs::router`. Node-owned and
    // owner-gated like the household routes, so they ride the same call. A
    // delegate may read the inbox; only the owner's own session answers.

    /** `GET /v1/self/invites` — every live, unanswered invitation naming this node's owner. */
    suspend fun listMyInvites(nodeUrl: String = LOCAL_NODE_URL): ai.ciris.mobile.shared.models.federation.InviteInbox =
        // People, its requests, the groups' inbox and every request to a person ask this one: one open at a time (OpenReads).
        openReads.join("GET /v1/self/invites", nodeUrl, accessToken) { readMyInvites(nodeUrl) }

    private suspend fun readMyInvites(nodeUrl: String): ai.ciris.mobile.shared.models.federation.InviteInbox {
        val raw = familyCall("listMyInvites", HttpMethod.Get, nodeUrl, "/v1/self/invites")
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.InviteInbox.serializer(), raw)
    }

    /** `POST /v1/self/invites/{proposal_id}/accept` — signed with the invitee's own key. Accepted is not joined. */
    suspend fun acceptInvite(proposalId: String, nodeUrl: String = LOCAL_NODE_URL): ai.ciris.mobile.shared.models.federation.InviteAnswer {
        val raw = familyCall(
            "acceptInvite", HttpMethod.Post, nodeUrl,
            "/v1/self/invites/${proposalId.encodeURLPathPart()}/accept", buildJsonObject { },
        )
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.InviteAnswer.serializer(), raw)
    }

    /** `GET /v1/contacts/connect-requests`: the requests this node keeps, both directions. */
    suspend fun listConnectRequests(nodeUrl: String = LOCAL_NODE_URL): List<ai.ciris.mobile.shared.models.federation.ConnectRequest> =
        openReads.join("GET /v1/contacts/connect-requests", nodeUrl, accessToken) { readConnectRequests(nodeUrl) }

    private suspend fun readConnectRequests(nodeUrl: String): List<ai.ciris.mobile.shared.models.federation.ConnectRequest> {
        val raw = familyCall("listConnectRequests", HttpMethod.Get, nodeUrl, "/v1/contacts/connect-requests")
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.ConnectRequestList.serializer(), raw).requests
    }

    /** `POST /v1/contacts/connect-requests/{request_id}/try`: try now, before the node's own next try. */
    suspend fun tryConnectRequest(requestId: String, nodeUrl: String = LOCAL_NODE_URL) {
        familyCall("tryConnectRequest", HttpMethod.Post, nodeUrl, "/v1/contacts/connect-requests/${requestId.encodeURLPathPart()}/try", buildJsonObject { })
    }

    /** `DELETE /v1/contacts/connect-requests/{request_id}`: the node stops trying. What a mail node already has is not called back. */
    suspend fun cancelConnectRequest(requestId: String, nodeUrl: String = LOCAL_NODE_URL) {
        familyCall("cancelConnectRequest", HttpMethod.Delete, nodeUrl, "/v1/contacts/connect-requests/${requestId.encodeURLPathPart()}")
    }

    /** `POST /v1/self/invites/{proposal_id}/decline` — final: joining later takes a new invitation. */
    suspend fun declineInvite(proposalId: String, nodeUrl: String = LOCAL_NODE_URL): ai.ciris.mobile.shared.models.federation.InviteAnswer {
        val raw = familyCall(
            "declineInvite", HttpMethod.Post, nodeUrl,
            "/v1/self/invites/${proposalId.encodeURLPathPart()}/decline", buildJsonObject { },
        )
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.InviteAnswer.serializer(), raw)
    }

    // ─── LOG DOWNLOAD (CIRISAgent 2.17.0) — CIRISClient#249 ─────────────────

    /**
     * `GET {baseUrl}/v1/telemetry/logs/download?tail_kib=N` — the AGENT's zip of
     * agent and node log tails. At [baseUrl], never the node URL: the node does
     * not proxy it. 404 is an agent older than the route; 403 is not the owner.
     */
    suspend fun downloadLogsZip(tailKib: Int = LogsDownloadApi.DEFAULT_TAIL_KIB): LogsDownload {
        val method = "downloadLogsZip"
        val kib = tailKib.coerceIn(1, 8192)
        val client = agentHttpClient {
            install(io.ktor.client.plugins.HttpTimeout) {
                requestTimeoutMillis = 120_000
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 120_000
            }
        }
        return try {
            logInfo(method, "GET $baseUrl/v1/telemetry/logs/download?tail_kib=$kib")
            val response = client.get("$baseUrl/v1/telemetry/logs/download") {
                url { parameters.append("tail_kib", kib.toString()) }
                authHeader()?.let { header("Authorization", it) }
            }
            when (val code = response.status.value) {
                in 200..299 -> {
                    val bytes = response.readRawBytes()
                    val name = dispositionFileName(response.headers["Content-Disposition"]) ?: "ciris-logs.zip"
                    val count = response.headers["X-CIRIS-Log-Files"]?.trim()?.toIntOrNull()
                    logInfo(method, "got $name: ${bytes.size} bytes, ${count ?: "?"} log file(s)")
                    LogsDownload.Got(bytes, name, count)
                }
                404 -> LogsDownload.AgentTooOld
                403 -> LogsDownload.NotOwner(detailOf(response.bodyAsText()))
                else -> {
                    val body = response.bodyAsText()
                    if (isNodeGatewayRefusal(code, body)) {
                        logInfo(method, "502 from the node's proxy: the agent behind it did not answer")
                        LogsDownload.AgentNotAnswering
                    } else LogsDownload.Failed(code, detailOf(body), NodeRefusal.fromBody(code, body).reasonId)
                }
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            logException(method, e)
            LogsDownload.Failed(0, e.message ?: e::class.simpleName)
        } finally {
            client.close()
        }
    }

    /**
     * `GET {nodeUrl}/v1/node/telemetry/logs` — a 0.6 node's OWN logs (rev 21; operator-gated, so the
     * owner's session). Asked only of a node reporting `edition` 2 ([logsAsks]); an earlier node
     * serves its logs at `/v1/telemetry/logs`.
     */
    suspend fun getNodeOwnLogs(
        level: String? = null,
        service: String? = null,
        limit: Int = 100,
        nodeUrl: String = LOCAL_NODE_URL,
    ): SystemLogsData {
        val query = buildMap {
            level?.let { put("level", it) }
            service?.let { put("service", it) }
            put("limit", limit.toString())
        }
        return parseNodeLogs(familyCall("getNodeOwnLogs", HttpMethod.Get, nodeUrl, "/v1/node/telemetry/logs", query = query))
    }

    /** `detail` / `error` from a JSON refusal body, else null. */
    private fun detailOf(raw: String): String? = runCatching {
        val o = Json.parseToJsonElement(raw).jsonObject
        (o["detail"] ?: o["error"])?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    // ─── CONTACT REQUESTS (/v1/contacts/requests) — CSD-109 ─────────────────
    //
    // CIRISServer 0.5.237 (#819, #820). Node-owned, at the node URL, owner-gated
    // like the inbox; a delegate may read but not answer
    // (`contacts.delegate_may_not_answer`). Accept is CSD-005's own add
    // (`POST /v1/contacts`), so it is not repeated here.

    /** `GET /v1/contacts/requests` — who added this owner and has not been added back, and who was ignored. */
    suspend fun listContactRequests(nodeUrl: String = LOCAL_NODE_URL): ai.ciris.mobile.shared.models.federation.ContactRequestList =
        openReads.join("GET /v1/contacts/requests", nodeUrl, accessToken) { readContactRequests(nodeUrl) }

    private suspend fun readContactRequests(nodeUrl: String): ai.ciris.mobile.shared.models.federation.ContactRequestList {
        val raw = familyCall("listContactRequests", HttpMethod.Get, nodeUrl, "/v1/contacts/requests")
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.ContactRequestList.serializer(), raw)
    }

    /** `POST /v1/contacts/requests/{grant_attestation_id}/ignore` — private: the requester is never told. */
    suspend fun ignoreContactRequest(grantAttestationId: String, nodeUrl: String = LOCAL_NODE_URL): ai.ciris.mobile.shared.models.federation.ContactRequestIgnoreAnswer {
        val raw = familyCall(
            "ignoreContactRequest", HttpMethod.Post, nodeUrl,
            "/v1/contacts/requests/${grantAttestationId.encodeURLPathPart()}/ignore", buildJsonObject { },
        )
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.ContactRequestIgnoreAnswer.serializer(), raw)
    }

    /** `DELETE /v1/contacts/requests/{grant_attestation_id}/ignore` — back into the requests. */
    suspend fun unignoreContactRequest(grantAttestationId: String, nodeUrl: String = LOCAL_NODE_URL): ai.ciris.mobile.shared.models.federation.ContactRequestIgnoreAnswer {
        val raw = familyCall(
            "unignoreContactRequest", HttpMethod.Delete, nodeUrl,
            "/v1/contacts/requests/${grantAttestationId.encodeURLPathPart()}/ignore",
        )
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.ContactRequestIgnoreAnswer.serializer(), raw)
    }
    // ─── end HOUSEHOLDS ─────────────────────────────────────────────────────

    // ===== Data (CSD-039): erasure on the node, and the receipt that proves it =====
    //
    // Node-owned calls go to the NODE ([LOCAL_NODE_URL]), never [baseUrl]: on a
    // with-AI install [baseUrl] is the agent, which does not proxy them
    // (CIRISAgent#1213). The verification (receipt) routes are the agent's and go
    // to [baseUrl]; the Data card shows them only when an agent is attached.
    //
    // Every non-2xx is raised as a [NodeRefusal] so the card can tell "this host
    // has no such route" from "this host refused you" from "the call failed"
    // ([ai.ciris.mobile.shared.models.ErasureFailure.of]) — three different facts.

    /**
     * **Erase one agent's traces on this node** — `POST {nodeUrl}/v1/federation/erase-agent-traces`
     * (CIRISServer `src/federation_admin.rs` ~:477, mounted ~:907). Owner session +
     * the `Peer` verb; `agent_id_hash` and `reason` both mandatory. TRACES ONLY: it
     * reaches nothing else the node holds (CIRISPersist#914).
     */
    suspend fun eraseAgentTraces(
        agentIdHash: String,
        reason: String,
        nodeUrl: String = LOCAL_NODE_URL,
        token: String? = accessToken,
    ): ai.ciris.mobile.shared.models.TraceErasureResult {
        val method = "eraseAgentTraces"
        logInfo(method, "POST $nodeUrl/v1/federation/erase-agent-traces agent_id_hash=${agentIdHash.take(8)}…")
        val client = federationHttpClient()
        return try {
            val body = buildJsonObject {
                put("agent_id_hash", JsonPrimitive(agentIdHash.trim()))
                put("reason", JsonPrimitive(reason.trim()))
            }
            val response = client.post("$nodeUrl/v1/federation/erase-agent-traces") {
                token?.let { header("Authorization", "Bearer $it") }
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw NodeRefusal.fromBody(response.status.value, raw)
            val obj = ai.ciris.mobile.shared.models.decodeErasure(raw)
                ?: throw RuntimeException("erase-agent-traces: unreadable body")
            ai.ciris.mobile.shared.models.decodeErasure(
                ai.ciris.mobile.shared.models.TraceErasureResult.serializer(), obj,
            )
        } catch (e: Exception) {
            logException(method, e, "nodeUrl=$nodeUrl")
            throw e
        } finally {
            client.close()
        }
    }

    /** `GET {baseUrl}/v1/verification/keys/current` — CIRISAgent `routes/verification.py:432`. */
    suspend fun getDeletionSigningKey(): ai.ciris.mobile.shared.models.DeletionSigningKey {
        val method = "getDeletionSigningKey"
        val client = federationHttpClient()
        return try {
            val response = client.get("$baseUrl/v1/verification/keys/current")
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw NodeRefusal.fromBody(response.status.value, raw)
            val data = ai.ciris.mobile.shared.models.standardData(raw)
                ?: throw RuntimeException("keys/current: no data in the response")
            ai.ciris.mobile.shared.models.decodeErasure(
                ai.ciris.mobile.shared.models.DeletionSigningKey.serializer(), data,
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * `GET {baseUrl}/v1/verification/keys/{key_id}.pub` — CIRISAgent
     * `routes/verification.py:349`. Plain text: the raw 32-byte Ed25519 public key,
     * base64. 404 when [keyId] is not the agent's CURRENT key.
     */
    suspend fun getDeletionPublicKey(keyId: String): String {
        val method = "getDeletionPublicKey"
        val client = federationHttpClient()
        return try {
            val response = client.get("$baseUrl/v1/verification/keys/${keyId.trim()}.pub")
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw NodeRefusal.fromBody(response.status.value, raw)
            raw.trim()
        } catch (e: Exception) {
            logException(method, e)
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * **Check a deletion receipt** — `POST {baseUrl}/v1/verification/deletion`
     * (CIRISAgent `routes/verification.py:184`). HTTP 200 either way; `valid` is the
     * answer. The proof is sent back as it was read: the agent re-canonicalizes it
     * (RFC 8785), and any rewrite of a value would change what the signature covers.
     */
    suspend fun verifyDeletionProof(
        proof: ai.ciris.mobile.shared.models.DeletionProof,
    ): ai.ciris.mobile.shared.models.DeletionVerification {
        val method = "verifyDeletionProof"
        val client = federationHttpClient()
        return try {
            val body = buildJsonObject {
                put(
                    "deletion_proof",
                    jsonConfig.encodeToJsonElement(ai.ciris.mobile.shared.models.DeletionProof.serializer(), proof),
                )
            }
            val response = client.post("$baseUrl/v1/verification/deletion") {
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw NodeRefusal.fromBody(response.status.value, raw)
            val data = ai.ciris.mobile.shared.models.standardData(raw)
                ?: throw RuntimeException("verification: no data in the response")
            ai.ciris.mobile.shared.models.decodeErasure(
                ai.ciris.mobile.shared.models.DeletionVerification.serializer(), data,
            )
        } catch (e: Exception) {
            logException(method, e)
            throw e
        } finally {
            client.close()
        }
    }
    // ===== end: Data (CSD-039) erasure and receipts =====

    // ─── The router switch (CSD-150) ─────────────────────────────────────────

    /** `GET {nodeUrl}/v1/self/network/port-mapping`, the owner's: see [ai.ciris.mobile.shared.models.PortMapping]. */
    suspend fun getPortMapping(nodeUrl: String): ai.ciris.mobile.shared.models.PortMapping {
        val url = "$nodeUrl/v1/self/network/port-mapping"
        val raw = communityCall("getPortMapping", url) { it.get(url) { authHeader()?.let { h -> header("Authorization", h) } } }
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.PortMapping.serializer(), raw)
    }

    /** `PUT {nodeUrl}/v1/self/network/port-mapping {"enabled"}`: stores the owner's answer, and answers as the read does. */
    suspend fun putPortMapping(enabled: Boolean, nodeUrl: String): ai.ciris.mobile.shared.models.PortMapping {
        val url = "$nodeUrl/v1/self/network/port-mapping"
        val raw = communityCall("putPortMapping", url) {
            it.put(url) {
                authHeader()?.let { h -> header("Authorization", h) }
                contentType(ContentType.Application.Json)
                setBody("{\"enabled\":$enabled}")
            }
        }
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.PortMapping.serializer(), raw)
    }

    // ─── Communities and affiliations (CSD-102, CSD-103) ─────────────────────
    //
    // CIRISServer `src/communities.rs` (0.5.216): N-member rooms at the
    // `community` or `affiliations` tier, governed by each room's own
    // `consensus_protocol`, read through the roster FOLD. NODE-OWNED, so every
    // call goes to [nodeUrl] (the local node by default), never [baseUrl]: on a
    // with-AI install [baseUrl] is the agent, which does not proxy these
    // (CIRISAgent#1213). Refusals are thrown as [NodeRefusal] with the id
    // intact; a bare 404 with no id is the route missing on this node.

    /**
     * `GET {nodeUrl}/v1/communities` — every room the caller is ACTIVE in, pair rooms included.
     * Callers that ask while a request for it is open share that request ([OpenReads]).
     */
    suspend fun listCommunities(
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.CommunityRoomList =
        openReads.join("GET /v1/communities", nodeUrl, accessToken) { readCommunities(nodeUrl, after = null) }

    /** One page of the room list, on a request of its own. */
    private suspend fun readCommunities(nodeUrl: String, after: String?): ai.ciris.mobile.shared.models.federation.CommunityRoomList {
        val method = "listCommunities"
        val url = "$nodeUrl/v1/communities" + (after?.let { "?after=${it.encodeURLParameter()}" } ?: "")
        logInfo(method, "GET $url")
        return communityCall(method, url) { client ->
            client.get(url) { authHeader()?.let { header("Authorization", it) } }
        }.let { raw ->
            val list = jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.CommunityRoomList.serializer(), raw)
            val labelled = ai.ciris.mobile.shared.models.federation.servedMember(raw, "communities", "label")
            list.copy(communities = list.communities.mapIndexed { i, room -> room.withServedName().copy(labelServed = labelled.getOrNull(i) == true) })
                .also { l -> l.communities.forEach { ai.ciris.mobile.shared.ceg.PersonNames.learnRoomMembers(it.memberNames()) } }
        }
    }

    /**
     * **The owner's label for a person**: `PUT {nodeUrl}/v1/contacts/{key_id}/name {"display_name"}` (server
     * 0.6.7, `src/names.rs`). It stays on this node and wins over the person's own name for this owner; null or
     * blank clears it. Refusals: `names.not_a_name`, `names.not_a_person` (400), `names.store_unavailable` (503).
     */
    suspend fun putContactName(keyId: String, name: String?, nodeUrl: String = LOCAL_NODE_URL) =
        putName("putContactName", "$nodeUrl/v1/contacts/${keyId.encodeURLPathPart()}/name", name)

    /**
     * **The owner's label for a room**: `PUT {nodeUrl}/v1/communities/{community_id}/name {"display_name"}`
     * (server 0.6.7). It stays on this node; the room's shared name is the one its founding states, and there
     * is no shared rename. Null or blank clears it.
     */
    suspend fun putRoomName(communityId: String, name: String?, nodeUrl: String = LOCAL_NODE_URL) =
        putName("putRoomName", "$nodeUrl/v1/communities/${communityId.encodeURLPathPart()}/name", name)

    private suspend fun putName(method: String, url: String, name: String?) {
        logInfo(method, "PUT $url")
        val client = federationHttpClient()
        try {
            val response = client.put(url) {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(
                    kotlinx.serialization.json.buildJsonObject {
                        put("display_name", name?.trim()?.takeIf { it.isNotEmpty() }?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
                    }.toString(),
                )
            }
            val raw = response.bodyAsText()
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw)
        } finally {
            client.close()
        }
    }

    /** `GET {nodeUrl}/v1/communities/{id}` — record + effective roster + roles + appointed moderators. */
    suspend fun getCommunity(
        communityId: String,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.CommunityRoom =
        // An open chat and its group's page ask for the same room: one open at a time (OpenReads).
        openReads.join("GET /v1/communities/$communityId", nodeUrl, accessToken) { readCommunity(communityId, nodeUrl) }

    private suspend fun readCommunity(communityId: String, nodeUrl: String): ai.ciris.mobile.shared.models.federation.CommunityRoom {
        val method = "getCommunity"
        val url = "$nodeUrl/v1/communities/${communityId.encodeURLPathPart()}"
        logInfo(method, "GET $url")
        val raw = communityCall(method, url) { client ->
            client.get(url) { authHeader()?.let { header("Authorization", it) } }
        }
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.CommunityRoom.serializer(), raw).withServedName()
            .copy(labelServed = ai.ciris.mobile.shared.models.federation.servedMemberOfObject(raw, "label"))
            .also { ai.ciris.mobile.shared.ceg.PersonNames.learnRoomMembers(it.memberNames()) }
    }

    /**
     * `POST {nodeUrl}/v1/communities` `{name, members, tier, consensus_protocol?, cohort_subkind?}`
     * — found a room; the caller is its founder, each initial member must be a
     * contact whose grant covers `chat:`. A quorum room is founded with its whole
     * roster, because a quorum's N is its roster size. [cohortSubkind] asks for
     * a geographic room; a node without CIRISServer#852 ignores it.
     */
    suspend fun createCommunity(
        name: String,
        tier: String,
        members: List<String> = emptyList(),
        consensusProtocol: String? = null,
        cohortSubkind: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.CommunityRoom {
        val method = "createCommunity"
        val url = "$nodeUrl/v1/communities"
        logInfo(method, "POST $url tier=$tier members=${members.size} protocol=${consensusProtocol ?: "(default)"}")
        val body = buildJsonObject {
            put("name", name)
            put("tier", tier)
            put("members", kotlinx.serialization.json.JsonArray(members.map { kotlinx.serialization.json.JsonPrimitive(it) }))
            consensusProtocol?.let { put("consensus_protocol", it) }
            cohortSubkind?.let { put("cohort_subkind", it) }
        }
        val raw = communityCall(method, url) { client ->
            client.post(url) {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        }
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.CommunityRoom.serializer(), raw).withServedName()
            .copy(labelServed = ai.ciris.mobile.shared.models.federation.servedMemberOfObject(raw, "label"))
            .also { ai.ciris.mobile.shared.ceg.PersonNames.learnRoomMembers(it.memberNames()) }
    }

    /** `POST {nodeUrl}/v1/communities/{id}/members` `{key_id, role?}` — widen the roster by one. */
    suspend fun addCommunityMember(
        communityId: String,
        keyId: String,
        role: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.CommunityChangeOutcome {
        val url = "$nodeUrl/v1/communities/${communityId.encodeURLPathPart()}/members"
        val body = buildJsonObject {
            put("key_id", keyId)
            role?.let { put("role", it) }
        }
        return communityChange("addCommunityMember", url) { client ->
            client.post(url) {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        }
    }

    /** `DELETE {nodeUrl}/v1/communities/{id}/members/{key_id}` — remove a member (naming yourself is leaving). */
    suspend fun removeCommunityMember(
        communityId: String,
        keyId: String,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.CommunityChangeOutcome {
        val url = "$nodeUrl/v1/communities/${communityId.encodeURLPathPart()}/members/${keyId.encodeURLPathPart()}"
        return communityChange("removeCommunityMember", url) { client ->
            client.delete(url) { authHeader()?.let { header("Authorization", it) } }
        }
    }

    /** `POST {nodeUrl}/v1/communities/{id}/members/{key_id}/role` `{role}` — the roster's word, never a duty. */
    suspend fun changeCommunityRole(
        communityId: String,
        keyId: String,
        role: String,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.CommunityChangeOutcome {
        val url = "$nodeUrl/v1/communities/${communityId.encodeURLPathPart()}/members/${keyId.encodeURLPathPart()}/role"
        val body = buildJsonObject { put("role", role) }
        return communityChange("changeCommunityRole", url) { client ->
            client.post(url) {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        }
    }

    /** `POST {nodeUrl}/v1/communities/{id}/leave` — always your own act, never put to a quorum. */
    suspend fun leaveCommunity(
        communityId: String,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.CommunityChangeApplied {
        val method = "leaveCommunity"
        val url = "$nodeUrl/v1/communities/${communityId.encodeURLPathPart()}/leave"
        logInfo(method, "POST $url")
        val raw = communityCall(method, url) { client ->
            client.post(url) { authHeader()?.let { header("Authorization", it) } }
        }
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.CommunityChangeApplied.serializer(), raw)
    }

    /** `DELETE {nodeUrl}/v1/communities/{id}` — every active member revoked; nobody left who can change it. */
    suspend fun dissolveCommunity(
        communityId: String,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.CommunityChangeOutcome {
        val url = "$nodeUrl/v1/communities/${communityId.encodeURLPathPart()}"
        return communityChange("dissolveCommunity", url) { client ->
            client.delete(url) { authHeader()?.let { header("Authorization", it) } }
        }
    }

    /**
     * `POST {nodeUrl}/v1/communities/{id}/changes/cosign` `{change_envelope}` —
     * this node's OWNER signs a change another member built, after the node
     * checks it still describes the room. Stateless: it returns the signature.
     */
    suspend fun cosignCommunityChange(
        communityId: String,
        changeEnvelope: kotlinx.serialization.json.JsonObject,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.CommunityCosignature {
        val method = "cosignCommunityChange"
        val url = "$nodeUrl/v1/communities/${communityId.encodeURLPathPart()}/changes/cosign"
        logInfo(method, "POST $url")
        val body = buildJsonObject { put("change_envelope", changeEnvelope) }
        val raw = communityCall(method, url) { client ->
            client.post(url) {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        }
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.CommunityCosignature.serializer(), raw)
    }

    /**
     * `POST {nodeUrl}/v1/communities/{id}/changes/assemble` `{change_envelope,
     * signatures}` — count them against the room's rule and, when met, apply.
     * Still short comes back as [CommunityChangeOutcome.Pending] with the count.
     */
    suspend fun assembleCommunityChange(
        communityId: String,
        changeEnvelope: kotlinx.serialization.json.JsonObject,
        signatures: List<kotlinx.serialization.json.JsonElement>,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.CommunityChangeOutcome {
        val url = "$nodeUrl/v1/communities/${communityId.encodeURLPathPart()}/changes/assemble"
        val body = buildJsonObject {
            put("change_envelope", changeEnvelope)
            put("signatures", kotlinx.serialization.json.JsonArray(signatures))
        }
        return communityChange("assembleCommunityChange", url) { client ->
            client.post(url) {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        }
    }

    /** One community round-trip: the body on 2xx, a typed [NodeRefusal] otherwise. */
    private suspend fun communityCall(
        method: String,
        url: String,
        timeoutMs: Long = 30_000,
        send: suspend (io.ktor.client.HttpClient) -> io.ktor.client.statement.HttpResponse,
    ): String {
        val client = federationHttpClient(timeoutMs)
        return try {
            val response = send(client)
            val raw = response.bodyAsText()
            // `Retry-After` comes with 409 `community.seating`: the group's page asks again after that time (CSD-103).
            if (!response.status.isSuccess()) throw nodeRefusal(method, response.status, raw, response.headers["Retry-After"])
            raw
        } catch (e: Exception) {
            logException(method, e, "url=$url")
            throw e
        } finally {
            client.close()
        }
    }

    /**
     * A governed roster write. `community.quorum_pending` is NOT a failure: the
     * node signed the caller's share and hands back the envelope to collect the
     * rest on, so it is returned as [CommunityChangeOutcome.Pending] — reading it
     * as a refusal would drop the only copy of the pending change.
     */
    private suspend fun communityChange(
        method: String,
        url: String,
        send: suspend (io.ktor.client.HttpClient) -> io.ktor.client.statement.HttpResponse,
    ): ai.ciris.mobile.shared.models.federation.CommunityChangeOutcome {
        logInfo(method, url)
        val client = federationHttpClient()
        return try {
            val response = send(client)
            val raw = response.bodyAsText()
            communityChangeOutcome(response.status.value, raw)
                ?: throw nodeRefusal(method, response.status, raw)
        } catch (e: Exception) {
            logException(method, e, "url=$url")
            throw e
        } finally {
            client.close()
        }
    }

    /** Pure, so the pending-vs-refused split is testable without a socket. Null = a refusal. */
    internal fun communityChangeOutcome(
        status: Int,
        raw: String,
    ): ai.ciris.mobile.shared.models.federation.CommunityChangeOutcome? = when {
        // 0.5.218: `POST …/members` is an alias for `…/invites` and answers 202
        // `{state: "invited"}` — an invitation, never an applied add (CSD-106).
        status in 200..299 && isInvitation(raw) -> ai.ciris.mobile.shared.models.federation.CommunityChangeOutcome.Invited(
            jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.InviteSent.serializer(), raw),
        )
        status in 200..299 -> ai.ciris.mobile.shared.models.federation.CommunityChangeOutcome.Applied(
            jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.CommunityChangeApplied.serializer(), raw),
        )
        NodeRefusal.fromBody(status, raw).reasonId == COMMUNITY_QUORUM_PENDING ->
            ai.ciris.mobile.shared.models.federation.CommunityChangeOutcome.Pending(
                jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.CommunityPendingChange.serializer(), raw),
            )
        else -> null
    }
    /** A 2xx body that is an invitation (`state: "invited"`), not a change applied. */
    private fun isInvitation(raw: String): Boolean =
        ((runCatching { jsonConfig.parseToJsonElement(raw) }.getOrNull() as? JsonObject)?.get("state") as? JsonPrimitive)
            ?.content == ai.ciris.mobile.shared.models.federation.InviteSent.STATE_INVITED

    /**
     * `POST {nodeUrl}/v1/communities/{id}/invites` `{key_id, role?}` → 202
     * [InviteSent] (CIRISServer 0.5.218, `communities.rs::invite`). One inviter:
     * a founder under `founder_only`, any member otherwise. From 0.6 on only a
     * contact can be invited (403 `community.not_a_contact`). A bare 404 is a
     * node older than 0.5.218 (CSD-106).
     */
    suspend fun inviteCommunityMember(
        communityId: String,
        keyId: String,
        role: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.InviteSent {
        val method = "inviteCommunityMember"
        val url = "$nodeUrl/v1/communities/${communityId.encodeURLPathPart()}/invites"
        logInfo(method, "POST $url")
        val body = buildJsonObject {
            put("key_id", keyId)
            role?.let { put("role", it) }
        }
        val raw = communityCall(method, url, START_CHAT_TIMEOUT_MS) { client ->
            client.post(url) {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        }
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.InviteSent.serializer(), raw)
    }

    /** `GET {nodeUrl}/v1/communities/{id}/invites` — every invitation into the room and its state. */
    suspend fun listCommunityInvites(
        communityId: String,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.GroupInviteList {
        val method = "listCommunityInvites"
        val url = "$nodeUrl/v1/communities/${communityId.encodeURLPathPart()}/invites"
        logInfo(method, "GET $url")
        val raw = communityCall(method, url) { client ->
            client.get(url) { authHeader()?.let { header("Authorization", it) } }
        }
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.GroupInviteList.serializer(), raw)
    }

    /** `DELETE {nodeUrl}/v1/communities/{id}/invites/{proposal_id}` — the proposer withdraws it. */
    suspend fun withdrawCommunityInvite(
        communityId: String,
        proposalId: String,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.InviteWithdrawn {
        val method = "withdrawCommunityInvite"
        val url = "$nodeUrl/v1/communities/${communityId.encodeURLPathPart()}/invites/${proposalId.encodeURLPathPart()}"
        logInfo(method, "DELETE $url")
        val raw = communityCall(method, url) { client ->
            client.delete(url) { authHeader()?.let { header("Authorization", it) } }
        }
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.InviteWithdrawn.serializer(), raw)
    }

    /**
     * `GET {nodeUrl}/v1/self/decisions[?circle=]` — what the signed-in person can
     * decide, from THEIR NODE's queue (CIRISServer 0.5.246+; seats, and from
     * 0.5.247 the agent's deferrals). Not the agent's `/v1/wa/deferrals`. A bare
     * 404 is a node without the route ([isInviteRouteMissing] reads it).
     */
    suspend fun listMyDecisions(
        circle: String? = null,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.NodeDecisionList {
        val method = "listMyDecisions"
        val url = "$nodeUrl/v1/self/decisions" +
            (circle?.let { "?circle=" + it.encodeURLParameter() } ?: "")
        logInfo(method, "GET $url")
        val raw = communityCall(method, url) { client ->
            client.get(url) { authHeader()?.let { header("Authorization", it) } }
        }
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.NodeDecisionList.serializer(), raw)
    }

    /**
     * `POST {nodeUrl}/v1/self/decisions/{id}/answer {answer}` → 200 `applied`, or
     * 202 `decisions.awaiting_members` (recorded; the room's rule needs more
     * voices). Both are answers, returned as [DecisionAnswered]; anything else
     * is a [NodeRefusal] (`decisions.not_found` when it closed meanwhile).
     */
    suspend fun answerDecision(
        decisionId: String,
        approve: Boolean,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.DecisionAnswered {
        val method = "answerDecision"
        val url = "$nodeUrl/v1/self/decisions/${decisionId.encodeURLPathPart()}/answer"
        logInfo(method, "POST $url answer=${if (approve) "approve" else "decline"}")
        val body = buildJsonObject {
            put("answer", if (approve) ai.ciris.mobile.shared.models.federation.NodeDecision.APPROVE else ai.ciris.mobile.shared.models.federation.NodeDecision.DECLINE)
        }
        val raw = communityCall(method, url) { client ->
            client.post(url) {
                authHeader()?.let { header("Authorization", it) }
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        }
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.DecisionAnswered.serializer(), raw)
    }

    /**
     * `GET {nodeUrl}/v1/chat/{room}/pending` — a room's held widenings and removals (0.6; CSD-106 R7).
     * On 0.6 this is where a person's waiting seats are, in place of `/v1/self/decisions`.
     */
    suspend fun listRoomPending(
        communityId: String,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.RoomPendingList {
        val method = "listRoomPending"
        val url = "$nodeUrl/v1/chat/${communityId.encodeURLPathPart()}/pending"
        logInfo(method, "GET $url")
        val raw = communityCall(method, url) { client ->
            client.get(url) { authHeader()?.let { header("Authorization", it) } }
        }
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.RoomPendingList.serializer(), raw)
    }

    /**
     * `POST {nodeUrl}/v1/chat/{room}/pending/{row}/voice` (no body) — this person's voice on a held
     * widening or removal (0.6; CSD-106 R8). 200 `concluded` true means the change took effect; the
     * caller reads the room and the pending list again.
     */
    suspend fun voiceRoomPending(
        communityId: String,
        row: String,
        nodeUrl: String = LOCAL_NODE_URL,
    ): ai.ciris.mobile.shared.models.federation.RoomVoiced {
        val method = "voiceRoomPending"
        val url = "$nodeUrl/v1/chat/${communityId.encodeURLPathPart()}/pending/${row.encodeURLPathPart()}/voice"
        logInfo(method, "POST $url")
        val raw = communityCall(method, url) { client ->
            client.post(url) { authHeader()?.let { header("Authorization", it) } }
        }
        return jsonConfig.decodeFromString(ai.ciris.mobile.shared.models.federation.RoomVoiced.serializer(), raw)
    }
    // ─── end Communities and affiliations ────────────────────────────────────

    // ── Partnership queue (CSD-054 §7) + connectors (CSD-020 §7) ────────────
    // Agent-owned, admin-gated routes, so they go to $baseUrl and answer in
    // three ways — read, "administrators only", failed — never collapsed to an
    // empty list (AgentRead). On a bare node none of them exist; the call is
    // not made and the card says so (RouteNotOnThisHost → NotOnThisNode).

    suspend fun partnershipOptions(): AgentRead<PartnershipOptionsDto> =
        agentRead("partnershipOptions", HttpMethod.Get, "/v1/partnership/options", PartnershipOptionsDto.serializer())

    suspend fun partnershipPending(): AgentRead<PartnershipPendingDto> =
        agentRead("partnershipPending", HttpMethod.Get, "/v1/partnership/pending", PartnershipPendingDto.serializer())

    suspend fun partnershipMetrics(): AgentRead<PartnershipMetricsDto> =
        agentRead("partnershipMetrics", HttpMethod.Get, "/v1/partnership/metrics", PartnershipMetricsDto.serializer())

    suspend fun partnershipHistory(userId: String): AgentRead<PartnershipHistoryDto> =
        agentRead(
            "partnershipHistory", HttpMethod.Get,
            "/v1/partnership/history/${userId.encodeURLPathPart()}", PartnershipHistoryDto.serializer(),
        )

    suspend fun listConnectors(): AgentRead<ConnectorListDto> =
        agentRead("listConnectors", HttpMethod.Get, "/v1/connectors", ConnectorListDto.serializer())

    /** `POST /v1/connectors/{id}/test`. A failed test is HTTP 200 with `success: false` in `data`. */
    suspend fun testConnector(connectorId: String): AgentRead<ConnectorTestDto> =
        agentRead(
            "testConnector", HttpMethod.Post,
            "/v1/connectors/${connectorId.encodeURLPathPart()}/test", ConnectorTestDto.serializer(),
        )

    /** `DELETE /v1/connectors/{id}` — removes the route's record only (`connectors.py:582-584`). */
    suspend fun deleteConnector(connectorId: String): AgentRead<kotlinx.serialization.json.JsonObject> =
        agentRead(
            "deleteConnector", HttpMethod.Delete,
            "/v1/connectors/${connectorId.encodeURLPathPart()}", kotlinx.serialization.json.JsonObject.serializer(),
        )

    private suspend fun <T> agentRead(
        method: String,
        verb: HttpMethod,
        path: String,
        serializer: kotlinx.serialization.KSerializer<T>,
    ): AgentRead<T> {
        if (nodeSkip(method)) {
            return AgentRead.Failed(ai.ciris.mobile.shared.ui.screens.ReadFailure.of(RouteNotOnThisHost(path)))
        }
        logInfo(method, "${verb.value} $baseUrl$path")
        val client = federationHttpClient()
        return try {
            val response = client.request("$baseUrl$path") {
                this.method = verb
                authHeader()?.let { header("Authorization", it) }
            }
            agentReadOf(response.status.value, response.bodyAsText(), serializer)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            logException(method, e)
            AgentRead.Failed(ai.ciris.mobile.shared.ui.screens.ReadFailure.of(e))
        } finally {
            client.close()
        }
    }

    override fun close() {
    logInfo("close", "Closing CIRISApiClient")
    }
}

/** The one refusal id a governed community write answers that is not a refusal. */
const val COMMUNITY_QUORUM_PENDING = "community.quorum_pending"

// ===== Scheduler Data Models =====

@Serializable
data class ScheduledTasksApiResponse(
    val data: ScheduledTasksListData? = null
)

@Serializable
data class SchedulerStatsApiResponse(
    val data: SchedulerStatsData? = null
)

@Serializable
data class ScheduledTaskApiResponse(
    val data: ScheduledTaskData? = null
)

@Serializable
data class ScheduledTasksListData(
    /** Without a default: an answer that lists nothing is not one that says there is nothing. */
    val tasks: List<ScheduledTaskData>,
    val total: Int = 0,
    @SerialName("active_count")
    val activeCount: Int = 0,
    @SerialName("recurring_count")
    val recurringCount: Int = 0
)

@Serializable
data class ScheduledTaskData(
    @SerialName("task_id")
    val taskId: String,
    val name: String,
    @SerialName("goal_description")
    val goalDescription: String,
    val status: String,
    @SerialName("defer_until")
    val deferUntil: String? = null,
    @SerialName("schedule_cron")
    val scheduleCron: String? = null,
    @SerialName("created_at")
    val createdAt: String,
    @SerialName("last_triggered_at")
    val lastTriggeredAt: String? = null,
    @SerialName("deferral_count")
    val deferralCount: Int = 0,
    @SerialName("is_recurring")
    val isRecurring: Boolean = false
)

@Serializable
data class SchedulerStatsData(
    @SerialName("tasks_scheduled_total")
    val tasksScheduledTotal: Int = 0,
    // The numbers the page draws are null when the answer did not carry them: a missing one is not a 0.
    @SerialName("tasks_completed_total")
    val tasksCompletedTotal: Int? = null,
    @SerialName("tasks_failed_total")
    val tasksFailedTotal: Int = 0,
    @SerialName("tasks_pending")
    val tasksPending: Int? = null,
    @SerialName("recurring_tasks")
    val recurringTasks: Int? = null,
    @SerialName("oneshot_tasks")
    val oneshotTasks: Int = 0,
    @SerialName("scheduler_uptime_seconds")
    val schedulerUptimeSeconds: Double = 0.0,
    /**
     * Tasks the scheduler gave up on and quarantined (`scheduler.py:80` on
     * CIRISAgent main). Null when the reading did not carry it — it was dropped
     * outright, so a scheduler quietly dead-lettering tasks looked clean (CSD-012).
     */
    @SerialName("tasks_dead_lettered")
    val tasksDeadLettered: Int? = null,
)

// ===== Play Integrity Data Models =====

@Serializable
data class PlayIntegrityNonceApiResponse(
    val data: Map<String, String>? = null
)

@Serializable
data class PlayIntegrityVerifyApiResponse(
    val data: PlayIntegrityVerifyData? = null
)

@Serializable
data class PlayIntegrityVerifyData(
    val verified: Boolean = false,
    val verdict: String? = null,
    @SerialName("meets_strong_integrity")
    val meetsStrongIntegrity: Boolean = false,
    @SerialName("meets_device_integrity")
    val meetsDeviceIntegrity: Boolean = false,
    @SerialName("meets_basic_integrity")
    val meetsBasicIntegrity: Boolean = false
)

data class PlayIntegrityNonceResult(
    val nonce: String? = null,
    val error: String? = null
)

data class PlayIntegrityVerifyResult(
    val verified: Boolean = false,
    val verdict: String? = null,
    val meetsStrongIntegrity: Boolean = false,
    val meetsDeviceIntegrity: Boolean = false,
    val meetsBasicIntegrity: Boolean = false,
    val error: String? = null
)

// ===== Config Data Models =====

data class ConfigListData(
    val configs: List<ConfigItemData>,
    val total: Int
)

// ===== Consent Data Models =====

data class ConsentStatusData(
    val hasConsent: Boolean,
    val userId: String,
    val stream: String?,
    val grantedAt: String?,
    val expiresAt: String?
)

data class ConsentStreamsData(
    val streams: Map<String, StreamMetadataData>,
    val default: String
)

data class StreamMetadataData(
    val name: String,
    val description: String,
    val durationDays: Int?,
    val autoForget: Boolean,
    val learningEnabled: Boolean,
    val identityRemoved: Boolean,
    val requiresCategories: Boolean
)

data class ConsentImpactReportData(
    val userId: String,
    val totalInteractions: Int,
    val patternsContributed: Int,
    val usersHelped: Int,
    val impactScore: Double
)

data class ConsentAuditEntryApiData(
    val entryId: String,
    val userId: String,
    val timestamp: String,
    val previousStream: String,
    val newStream: String,
    val initiatedBy: String,
    val reason: String?
)

data class PartnershipStatusData(
    val status: String,
    val requestedAt: String?,
    val decidedAt: String?,
    val reason: String?
)

// ===== System Data Models =====

/**
 * System warning that requires user attention.
 */
/**
 * Outcome of [CIRISApiClient.linkOAuthIdentity].
 *
 * [linked] is false for a re-link, which is a no-op — the node says so rather
 * than reporting a success indistinguishable from the first time.
 */
data class OAuthLinkResult(
    val provider: String,
    val linked: Boolean,
    val isPrimary: Boolean,
)

data class SystemWarning(
    val code: String,
    val message: String,
    val severity: String = "warning",
    val actionUrl: String? = null,
)

/**
 * The `warnings` array of a `/v1/system/health` envelope.
 *
 * Shared by the brain's [CIRISApiClient.getSystemHealth] and the node's
 * [parseNodeHealth] because they are the same wire shape from two different
 * processes — and because the surfaces that consume warnings have to be able to
 * ask the RIGHT one. `federation.*` codes are emitted by the node walking its
 * own `federation_keys`; a folded agent's brain answers on a different port and
 * knows nothing about them.
 */
internal fun parseWarnings(data: kotlinx.serialization.json.JsonObject): List<SystemWarning> =
    data["warnings"]?.jsonArray?.mapNotNull { element ->
        runCatching {
            val w = element.jsonObject
            val actionUrl = w["action_url"]?.jsonPrimitive?.contentOrNull
            SystemWarning(
                code = w["code"]?.jsonPrimitive?.content ?: "",
                message = w["message"]?.jsonPrimitive?.content ?: "",
                severity = w["severity"]?.jsonPrimitive?.content ?: "warning",
                actionUrl = actionUrl,
            )
        }.getOrNull()
    } ?: emptyList()

data class SystemHealthData(
    val status: String,
    /** Null is no state (e.g. while the owner's stop holds the agent); never a made-up word. */
    val cognitiveState: String?,
    val warnings: List<SystemWarning> = emptyList(),
    val degradedMode: Boolean = false  // True when no working LLM provider
)

/**
 * NODE VENDOR DRIFT #26 (restored after the 2.9.28 re-vendor dropped it):
 * the node's merged health from `/v1/system/health` — the facts the universal
 * client's node-vs-agent gate keys off (see [ai.ciris.mobile.shared.models.ClientMode]).
 * A bare node reports `role="fabric-node"` with no [cognitiveState] and an empty
 * service map; a folded agent's [cognitiveState] + services are merged over the
 * node's own health by the server (0.5.168, CIRISServer#390).
 *
 * [agentFolded]/[agentReachable] carry the server's THREE-state verdict
 * (`data.agent.{folded,reachable}`): no brain, brain answering, and brain
 * attached-but-not-answering are different facts. The defaults are `false` so a
 * pre-0.5.168 envelope (no `agent` block) parses as "nothing known about a
 * brain" — the shape the two-arg `clientModeFrom` already handled.
 */
data class NodeHealth(
    val status: String,
    val role: String?,
    val version: String?,
    val cognitiveState: String?,
    val serviceCount: Int,
    val agentFolded: Boolean = false,
    val agentReachable: Boolean = false,
    /**
     * The node's own `warnings`, which are NOT the brain's.
     *
     * `federation.*` codes are raised by the node walking its `federation_keys`
     * (CIRISServer#490). In a folded-agent deployment the brain answers
     * `/v1/system/health` on a different port and knows nothing about them, so a
     * surface that asked [CIRISApiClient.getSystemHealth] for a federation
     * warning would find none and render nothing — silently, and only in the
     * deployment that matters most (Codex, PR #4).
     */
    val warnings: List<SystemWarning> = emptyList(),
)

/**
 * NODE VENDOR DRIFT #26 (restored after the 2.9.28 re-vendor dropped it):
 * parse a `/v1/system/health` response body into [NodeHealth]. Pure — split out
 * of [CIRISApiClient.getNodeHealth] so the wire contract is testable without
 * Ktor (the DeadmitRefusalWireTest pattern): the Kotlin read is pinned against
 * the envelopes the Rust side emits (`tests/folded_health.rs`).
 *
 * Tolerates a bare object (no `{"data":{…}}` envelope) for the same reason the
 * server's merge does (`src/health.rs`): being strict over a shape difference
 * would reintroduce the exact failure this surface exists to close — a real
 * agent rendered as a bare node.
 */
fun parseNodeHealth(body: String): NodeHealth {
    val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    val root = json.parseToJsonElement(body).jsonObject
    val data = root["data"]?.jsonObject ?: root

    var serviceCount = 0
    data["services"]?.jsonObject?.forEach { (_, _) -> serviceCount++ }
    val agent = data["agent"]?.jsonObject

    return NodeHealth(
        status = data["status"]?.jsonPrimitive?.contentOrNull ?: "unknown",
        role = data["role"]?.jsonPrimitive?.contentOrNull,
        version = data["version"]?.jsonPrimitive?.contentOrNull,
        cognitiveState = data["cognitive_state"]?.jsonPrimitive?.contentOrNull,
        serviceCount = serviceCount,
        agentFolded = agent?.get("folded")?.jsonPrimitive?.booleanOrNull ?: false,
        agentReachable = agent?.get("reachable")?.jsonPrimitive?.booleanOrNull ?: false,
        warnings = parseWarnings(data),
    )
}

data class UnifiedTelemetryData(
    /** What the overview carried: a null in it was not sent. No verdict on the node's health is made from it. */
    val overview: ai.ciris.mobile.shared.models.TelemetryOverview,
    val services: Map<String, ServiceInfoData>
) {
    /** The state as it was sent, "UNKNOWN" where none was. */
    val cognitiveState: String get() = overview.cognitiveState ?: "UNKNOWN"
}

data class ServiceInfoData(
    val healthy: Boolean,
    val available: Boolean,
    val serviceType: String?,
    val capabilities: List<String>
)

data class ChannelsData(
    val channels: List<ai.ciris.mobile.shared.models.AgentChannel>
)

// ===== Wise Authority Data Models =====

data class WAStatusData(
    val serviceHealthy: Boolean,
    val activeWAs: Int,
    val pendingDeferrals: Int,
    val deferrals24h: Int,
    val averageResolutionTimeMinutes: Double,
    val timestamp: String?,
    val subscribers: List<String> = emptyList()
)

data class DeferralData(
    val deferralId: String,
    val createdAt: String,
    val deferredBy: String,
    val taskId: String,
    val thoughtId: String,
    val reason: String,
    val channelId: String?,
    val userId: String?,
    val priority: String,
    val assignedWaId: String?,
    val requiresRole: String?,
    val status: String,
    val resolution: String?,
    val resolvedAt: String?,
    val question: String?,
    val context: Map<String, String>?,
    val timeoutAt: String?
)

data class ResolveDeferralData(
    val deferralId: String,
    val success: Boolean,
    val resolvedAt: String
)

// ===== Audit Data Models =====

data class AuditEntriesData(
    val entries: List<AuditEntryApiData>,
    val total: Int,
    val offset: Int = 0,
    val limit: Int = 100,
    /** `integrity_checked: true` (CIRISAgent 3.1): this agent checks entries, so an entry's `true` means intact. */
    val integrityChecked: Boolean = false,
)

data class AuditEntryApiData(
    val id: String,
    val action: String,
    val actor: String,
    val timestamp: String,
    val context: AuditContextApiData?,
    val signature: String? = null,
    val hashChain: String? = null,
    val storageSources: List<String>? = null,
    /** true intact, false not ([integrityWarnings]), null not checked or not sent (CIRISAgent 3.1). */
    val integrityValid: Boolean? = null,
    val integrityWarnings: List<String> = emptyList(),
)

@Serializable
data class AuditContextApiData(
    @SerialName("entity_id") val entityId: String? = null,
    @SerialName("entity_type") val entityType: String? = null,
    val operation: String? = null,
    val description: String? = null,
    @SerialName("request_id") val requestId: String? = null,
    @SerialName("correlation_id") val correlationId: String? = null,
    @SerialName("user_id") val userId: String? = null,
    @SerialName("ip_address") val ipAddress: String? = null,
    @SerialName("user_agent") val userAgent: String? = null,
    val result: String? = null,
    val error: String? = null,
    val metadata: JsonObject? = null,  // Dynamic JSON object for additional metadata
    // Additional fields used by AuditViewModel
    val outcome: String? = null,
    val details: String? = null,
    val service: String? = null
)

// ===== Logs Data Models =====

data class SystemLogsData(
    val logs: List<SystemLogApiData>,
    val total: Int,
    val hasMore: Boolean
)

data class SystemLogApiData(
    val timestamp: String,
    val level: String,
    val service: String,
    val message: String,
    val context: Map<String, String>? = null,
    val traceId: String? = null
)

// ===== Memory Data Models =====

data class MemoryStatsApiData(
    val totalNodes: Int,
    val nodesByType: Map<String, Int>,
    val nodesByScope: Map<String, Int>,
    val recentNodes24h: Int,
    val oldestNodeDate: String? = null,
    val newestNodeDate: String? = null
)

/**
 * Response containing graph visualization data (nodes and edges).
 */
data class GraphDataResponse(
    val nodes: List<ai.ciris.api.models.GraphNode>,
    val edges: List<ai.ciris.api.models.GraphEdge>,
    /** The range holds more memories than these (CIRISClient#627). */
    val cut: Boolean = false
)

// ===== Tickets Data Models =====

/**
 * Ticket data for display in the UI.
 */
data class TicketData(
    val ticketId: String,
    val sop: String,
    val ticketType: String,
    val status: String,
    val priority: Int,
    val email: String,
    val userIdentifier: String?,
    val submittedAt: String,
    val deadline: String?,
    val lastUpdated: String,
    val completedAt: String?,
    val notes: String?,
    val automated: Boolean,
    /**
     * Raw ticket metadata. Carries the reserved budget-envelope keys
     * (`__proposal__`, `__requested_budget__`, `__granted_budget__`,
     * `__budget_spent__`) that the HITL approval surface reads via
     * [ai.ciris.mobile.shared.approvals.BudgetApprovalSeam]. Defaulted so
     * existing construction sites are unaffected.
     */
    val metadata: Map<String, JsonElement> = emptyMap()
) {
    /**
     * Check if this ticket is urgent (priority >= 8)
     */
    val isUrgent: Boolean get() = priority >= 8

    /**
     * Human-readable status
     */
    val displayStatus: String get() = when (status) {
        "pending" -> "Pending"
        "in_progress" -> "In Progress"
        "completed" -> "Completed"
        "cancelled" -> "Cancelled"
        "failed" -> "Failed"
        else -> status.replaceFirstChar { it.uppercase() }
    }

    /**
     * Human-readable ticket type
     */
    val displayType: String get() = when (ticketType.lowercase()) {
        "dsar" -> "DSAR"
        "access" -> "Access Request"
        "delete" -> "Delete Request"
        "export" -> "Export Request"
        "correct" -> "Correction Request"
        else -> ticketType.replaceFirstChar { it.uppercase() }
    }
}

/**
 * Ticket statistics summary.
 */
data class TicketStatsData(
    val total: Int,
    val pending: Int,
    val inProgress: Int,
    val completed: Int,
    val failed: Int,
    val urgent: Int
)

/**
 * SOP (Standard Operating Procedure) metadata.
 */
data class SOPMetadataData(
    val sop: String,
    val ticketType: String,
    val requiredFields: List<String>,
    val deadlineDays: Int?,
    val priorityDefault: Int,
    val description: String,
    val stageCount: Int
)

// ===== Tools Data Models =====

/**
 * Tool information from the system.
 */
data class ToolInfoData(
    val name: String,
    val description: String,
    val provider: String,
    val category: String,
    /** The number as sent, without a unit: the wire names none. Null when there was none. */
    val cost: Double?,
    val whenToUse: String?,
    /** In the order sent; empty for a tool that takes none. */
    val parameters: List<ToolParameterData>
)

/** One parameter of a tool, by its name. */
data class ToolParameterData(val name: String, val required: Boolean)

/**
 * Result of fetching tools. The two counts are the AI assistant's own; null when it sent none.
 */
data class ToolsResult(
    val tools: List<ToolInfoData>,
    val providers: List<String>,
    val providerCount: Int?,
    val totalTools: Int?
)

// ===== My Data API (DSAR Self-Service) Data Models =====

/**
 * API response wrapper for my-data endpoints.
 */
@Serializable
data class MyDataApiResponse(
    val success: Boolean? = null,
    val data: MyDataPayload? = null,
    val message: String? = null
)

@Serializable
data class MyDataPayload(
    @SerialName("agent_id_hash")
    val agentIdHash: String? = null,
    @SerialName("agent_id")
    val agentId: String? = null,
    @SerialName("consent_given")
    val consentGiven: Boolean? = null,
    @SerialName("consent_timestamp")
    val consentTimestamp: String? = null,
    @SerialName("trace_level")
    val traceLevel: String? = null,
    @SerialName("traces_sent")
    val tracesSent: Int? = null,
    @SerialName("endpoint_url")
    val endpointUrl: String? = null,
    @SerialName("events_sent")
    val eventsSent: Int? = null,
    /** The agent's read of the node's capture switch (0.6): `capture` is true | false | null (could not be read). */
    @SerialName("federation_consents")
    val federationConsents: FederationConsentsPayload? = null,
)

/** `/v1/my-data` `federation_consents`. Only `capture` is read here; null is not known. */
@Serializable
data class FederationConsentsPayload(
    val capture: Boolean? = null,
)

/**
 * Lens identifier data (user-facing).
 */
data class LensIdentifierData(
    val agentIdHash: String,
    val agentId: String,
    val consentGiven: Boolean,
    val consentTimestamp: String?,
    val traceLevel: String?,
    val tracesSent: Int,
    val endpointUrl: String?,
    /** `federation_consents.capture` (true | false), or null when the agent could not read the switch or did not say. */
    val captureOnAgent: Boolean? = null,
    /** The agent sent a `federation_consents` member at all (a 0.6 agent), whatever its `capture` said. */
    val federationConsentsPresent: Boolean = false,
)

/**
 * Request body for lens trace deletion.
 */
@Serializable
data class LensDeletionRequest(
    val confirm: Boolean,
    val reason: String? = null
)

/**
 * API response for deletion.
 */
@Serializable
data class DeletionApiResponse(
    val success: Boolean? = null,
    val data: DeletionPayload? = null,
    val message: String? = null
)

@Serializable
data class DeletionPayload(
    @SerialName("agent_id_hash")
    val agentIdHash: String? = null,
    val status: String? = null,
    val message: String? = null,
    @SerialName("lens_request_accepted")
    val lensRequestAccepted: Boolean? = null,
    @SerialName("local_consent_revoked")
    val localConsentRevoked: Boolean? = null
)

/**
 * Lens deletion result (user-facing).
 */
data class LensDeletionResult(
    val success: Boolean,
    val agentIdHash: String?,
    val status: String,
    val message: String,
    val lensRequestAccepted: Boolean,
    val localConsentRevoked: Boolean,
    /** No answer (timeout, dropped connection, 5xx with no reason id): whether the request was filed is NOT known. */
    val noAnswer: Boolean = false,
    /** The agent's reason id when it refused with one. */
    val reasonId: String? = null,
    /** What the agent answered when it said no: the screen says it in words, never as a status. */
    val refusal: AnsweredError? = null,
)

/**
 * API response for accord settings GET.
 */
@Serializable
data class AccordSettingsApiResponse(
    val success: Boolean? = null,
    val data: AccordSettingsPayload? = null,
    val message: String? = null
)

@Serializable
data class AccordSettingsPayload(
    @SerialName("agent_id_hash")
    val agentIdHash: String? = null,
    @SerialName("consent_given")
    val consentGiven: Boolean? = null,
    @SerialName("consent_timestamp")
    val consentTimestamp: String? = null,
    @SerialName("trace_level")
    val traceLevel: String? = null,
    @SerialName("endpoint_url")
    val endpointUrl: String? = null,
    @SerialName("events_sent")
    val eventsSent: Int? = null,
    @SerialName("events_received")
    val eventsReceived: Int? = null,
    @SerialName("events_queued")
    val eventsQueued: Int? = null
)

/**
 * Accord settings data (user-facing).
 */
data class AccordSettingsData(
    val agentIdHash: String,
    val consentGiven: Boolean,
    val consentTimestamp: String?,
    val traceLevel: String?,
    val endpointUrl: String?,
    val eventsSent: Int,
    val eventsReceived: Int,
    val eventsQueued: Int
)

/**
 * Request body for accord settings update.
 */
@Serializable
data class AccordSettingsUpdateRequest(
    @SerialName("consent_given")
    val consentGiven: Boolean? = null,
    @SerialName("trace_level")
    val traceLevel: String? = null
)

/**
 * API response for accord settings update.
 */
@Serializable
data class AccordUpdateApiResponse(
    val success: Boolean? = null,
    val data: AccordUpdatePayload? = null,
    val message: String? = null
)

@Serializable
data class AccordUpdatePayload(
    val changes: List<String>? = null
)

/**
 * Accord settings update result (user-facing).
 */
data class AccordSettingsUpdateResult(
    val success: Boolean,
    val message: String,
    val changes: List<String>,
    /** The agent answered 409 `capture_switch_is_node_config`: this setting is the node's, so the write goes there. Not a failure. */
    val captureRefusal: CaptureSwitchRefusal? = null,
    /** Nothing was sent because nothing was left to send (edition 2 with `consent_given` dropped). */
    val nothingToSend: Boolean = false,
    /** What the agent answered when it said no. */
    val refusal: AnsweredError? = null,
    /** Nothing readable came back: whether the setting was changed is NOT known. */
    val noAnswer: Boolean = false,
)

// ===== CIRIS Capacity (Ratchet) Models =====
//
// Capacity = the C/I_int/R/I_inc/S score tuple that CIRISLens computes for
// each agent template over a 7-day window. Surfaced to the USER via the
// cell-viz ambient dials; NEVER injected into the agent's reasoning context
// (Goodhart / self-monitoring anxiety).

@Serializable
data class CapacityApiResponse(
    val success: Boolean? = null,
    val data: CapacityPayload? = null,
    val message: String? = null,
    val metadata: CapacityEnvelopePayload? = null,
)

/** The envelope's word on whose numbers `data` holds: `both`, or `local_fallback` when the scoring service did not answer. */
@Serializable
data class CapacityEnvelopePayload(
    val scope: String? = null,
)

@Serializable
data class CapacityPayload(
    @SerialName("agent_name")
    val agentName: String? = null,
    @SerialName("composite_score")
    val compositeScore: Double? = null,
    @SerialName("fragility_index")
    val fragilityIndex: Double? = null,
    val category: String? = null,
    val factors: CapacityFactorsPayload? = null,
    val metadata: CapacityMetadataPayload? = null,
    val cached: Boolean? = null,
    // Backend per-occurrence scores — populated when the request uses
    // ?scope=local|both. Null when scope=fleet (the default).
    @SerialName("local_score")
    val localScore: Double? = null,
    @SerialName("local_category")
    val localCategory: String? = null,
)

@Serializable
data class CapacityFactorsPayload(
    val C: CapacityFactorPayload? = null,
    @SerialName("I_int")
    val iInt: CapacityFactorPayload? = null,
    val R: CapacityFactorPayload? = null,
    @SerialName("I_inc")
    val iInc: CapacityFactorPayload? = null,
    val S: CapacityFactorPayload? = null
)

@Serializable
data class CapacityFactorPayload(
    val score: Double? = null,
    @SerialName("trace_count")
    val traceCount: Int? = null,
    val confidence: String? = null
    // components intentionally omitted — lens adds new fields over time and we
    // don't want to break parsing when it does. The five top-level scores
    // are the only thing the viz needs.
)

@Serializable
data class CapacityMetadataPayload(
    @SerialName("window_start")
    val windowStart: String? = null,
    @SerialName("window_end")
    val windowEnd: String? = null,
    @SerialName("total_traces")
    val totalTraces: Int? = null,
    @SerialName("non_exempt_traces")
    val nonExemptTraces: Int? = null
)

/**
 * User-facing CIRIS capacity reading, as the answer gives it. A factor is signed
 * (CC 3.1.8.1), so what feeds a visual dial is clamped there and not here.
 */
data class CapacityData(
    val agentName: String,
    val compositeScore: Double,
    val fragilityIndex: Double?,
    val category: String?,  // high_capacity | healthy | moderate | high_fragility
    val c: Double,          // Core identity / Consistency
    val iInt: Double,       // Integrity
    val r: Double,          // Resilience / Reliability
    val iInc: Double,       // Incompleteness / Incalibration (humility)
    val s: Double,          // Signalling gratitude / Steering
    val windowStart: String?,
    val windowEnd: String?,
    val cached: Boolean,
    /** This-occurrence score in [0, 1]; null when the request was scope=fleet. */
    val localScore: Double? = null,
    /** This-occurrence category; null when the request was scope=fleet. */
    val localCategory: String? = null,
    /** Whose numbers these are, by the answer's own word (`metadata.scope`); null when it does not say. */
    val scope: String? = null,
)

// ===== Data Management API Models =====

/** One place `data.not_removed_places` names as still on the device (CIRISServer 0.7.7). */
@Serializable
data class NotRemovedPlace(val id: String = "")

/**
 * Result of reset account operation (preserves signing key).
 */
data class ResetAccountResult(
    val success: Boolean,
    val message: String,
    val signingKeyPreserved: Boolean,
    /** No answer (timeout, dropped connection, 5xx with no reason id): whether it was done is NOT known. */
    val noAnswer: Boolean = false,
    /** The node's reason id when it refused with one. */
    val reasonId: String? = null,
    /** `data.not_removed` (CIRISServer 0.7.6): paths under the home still on disk when the node answered. Empty when all went or unsaid. */
    val notRemoved: List<String> = emptyList(),
    /** `data.finishes_on_restart` (CIRISServer 0.7.6): the node recorded what is left and clears it at its next start. */
    val finishesOnRestart: Boolean = false,
    /** The node answered 2xx: a [success] false here is its word that the reset did not complete, not a refusal. */
    val answered: Boolean = false,
    /** `data.not_removed_places` ids (CIRISServer 0.7.7): null when the node does not send the member, which is not "none". */
    val places: List<String>? = null,
)

/**
 * API response for reset account.
 */
@Serializable
data class ResetAccountApiResponse(
    val success: Boolean? = null,
    val message: String? = null,
    val data: ResetAccountApiData? = null
)

@Serializable
data class ResetAccountApiData(
    val success: Boolean? = null,
    val message: String? = null,
    @SerialName("signing_key_preserved")
    val signingKeyPreserved: Boolean? = null,
    @SerialName("not_removed")
    val notRemoved: List<String>? = null,
    @SerialName("finishes_on_restart")
    val finishesOnRestart: Boolean? = null,
    @SerialName("reason_id")
    val reasonId: String? = null,
    @SerialName("not_removed_places")
    val notRemovedPlaces: List<NotRemovedPlace>? = null,
)

/**
 * Result of wipe signing key operation (DANGER: destroys the signing key).
 * [walletAccessDestroyed] mirrors the server's `wallet_access_destroyed`; it goes when that does.
 */
data class WipeSigningKeyResult(
    val success: Boolean,
    val message: String,
    val walletAccessDestroyed: Boolean,
    /** No answer (timeout, dropped connection, 5xx with no reason id): whether the key was wiped is NOT known. */
    val noAnswer: Boolean = false,
    /** The node's reason id when it refused with one. */
    val reasonId: String? = null,
    /** `data.not_removed` (CIRISServer 0.7.6): paths under the home still on disk when the node answered. Empty when all went or unsaid. */
    val notRemoved: List<String> = emptyList(),
    /** `data.finishes_on_restart` (CIRISServer 0.7.6): the node recorded what is left and clears it at its next start. */
    val finishesOnRestart: Boolean = false,
    /** The node answered 2xx: a [success] false here is its word that the wipe did not complete, not a refusal. */
    val answered: Boolean = false,
    /** `data.not_removed_places` ids (CIRISServer 0.7.7): null when the node does not send the member, which is not "none". */
    val places: List<String>? = null,
)

/**
 * API response for wipe signing key.
 */
@Serializable
data class WipeSigningKeyApiResponse(
    val success: Boolean? = null,
    val message: String? = null,
    val data: WipeSigningKeyApiData? = null
)

@Serializable
data class WipeSigningKeyApiData(
    val success: Boolean? = null,
    val message: String? = null,
    /** The server's field name today; optional, and it goes with `confirm_wallet_loss` (see `wipeSigningKey`). */
    @SerialName("wallet_access_destroyed")
    val walletAccessDestroyed: Boolean? = null,
    @SerialName("not_removed")
    val notRemoved: List<String>? = null,
    @SerialName("finishes_on_restart")
    val finishesOnRestart: Boolean? = null,
    @SerialName("reason_id")
    val reasonId: String? = null,
    @SerialName("not_removed_places")
    val notRemovedPlaces: List<NotRemovedPlace>? = null,
)

// ===== Location Search API Models =====

/**
 * API response for location search.
 */
@Serializable
data class LocationSearchApiResponse(
    val results: List<LocationResultApiData> = emptyList(),
    val query: String,
    val count: Int
)

/**
 * Location result from API (snake_case).
 */
@Serializable
data class LocationResultApiData(
    val city: String,
    val region: String? = null,
    val country: String,
    @SerialName("country_code")
    val countryCode: String,
    val latitude: Double,
    val longitude: Double,
    val population: Int,
    val timezone: String? = null,
    @SerialName("display_name")
    val displayName: String
)

/**
 * API response for countries list.
 */
@Serializable
data class CountriesApiResponse(
    val countries: List<CountryInfoApiData> = emptyList(),
    val count: Int
)

/**
 * Country info from API (snake_case).
 */
@Serializable
data class CountryInfoApiData(
    val code: String,
    val name: String,
    @SerialName("currency_code")
    val currencyCode: String? = null,
    @SerialName("currency_name")
    val currencyName: String? = null
)
