package ai.ciris.mobile.shared.api

/**
 * **The agent's log download** — CIRISAgent 2.17.0
 * `GET /v1/telemetry/logs/download?tail_kib=N` (CIRISClient#249).
 *
 * Served by the AGENT only (:8080 on an embedded install; the node on :4243
 * does not proxy it). Owner (ADMIN) session. A zip of the tail of every agent
 * log and every node log under `<CIRIS_HOME>/logs`, redacted, with a
 * MANIFEST.txt; `Content-Disposition` names it `ciris-logs-<UTC>.zip` and
 * `X-CIRIS-Log-Files` counts the logs in it.
 */
sealed interface LogsDownload {
    /** The zip, the name the agent gave it, and how many log files it holds. */
    class Got(val bytes: ByteArray, val fileName: String, val fileCount: Int?) : LogsDownload
    /** 404: an agent before 2.17.0 has no such route. */
    data object AgentTooOld : LogsDownload
    /** 403: only the owner (ADMIN or above) may download the logs. */
    data class NotOwner(val detail: String?) : LogsDownload
    /**
     * 502 from the NODE, not the agent (CIRISClient#374). On a folded install (agent 3.0 behind a 0.6
     * node) `/v1/telemetry` is a brain prefix the node reverse-proxies; when the agent does not answer,
     * the node's proxy answers 502 with a plain-text body `upstream <url>: <error>` (CIRISServer
     * `src/proxy.rs` `gateway_err`). The node is up; the agent behind it is not answering.
     */
    data object AgentNotAnswering : LogsDownload
    /** Anything else: the status and the agent's own words, when it said any. */
    data class Failed(val status: Int, val detail: String?) : LogsDownload
}

/**
 * Is this the node's reverse proxy saying the agent behind it did not answer? Its 502 body is plain
 * text beginning `upstream `. The agent's own 502 (its proxy towards the node) is JSON with a
 * `detail`, and is not this.
 */
fun isNodeGatewayRefusal(status: Int, body: String): Boolean =
    status == 502 && body.trimStart().startsWith("upstream ")

/** What a log read is asked of: the brain's `/v1/telemetry/logs`, or the node's own `/v1/node/telemetry/logs`. */
enum class LogsRoute { BRAIN, NODE_OWN }

/**
 * Which route the Logs screen's source reads (CIRISClient#374). On a 0.6 node (`edition` 2, rev 21) the
 * node's own logs are at `/v1/node/telemetry/logs`, and `/v1/telemetry/logs` is the agent's, reached
 * through the node's proxy: asking it for the NODE's logs fails whenever the agent is down. On an
 * earlier node, or one whose edition is not read, `/v1/telemetry/logs` is the only route there is.
 */
fun logsRouteFor(
    source: ai.ciris.mobile.shared.ui.screens.LogsSource,
    edition: ai.ciris.mobile.shared.models.capability.NodeEdition,
): LogsRoute =
    if (source == ai.ciris.mobile.shared.ui.screens.LogsSource.NODE &&
        edition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2
    ) LogsRoute.NODE_OWN else LogsRoute.BRAIN

/** `GET /v1/node/telemetry/logs`'s body: `{data: {logs: [{timestamp, level, service, message}], total, has_more}}`. */
fun parseNodeLogs(raw: String): SystemLogsData {
    val data = kotlinx.serialization.json.Json.parseToJsonElement(raw).let { it as? kotlinx.serialization.json.JsonObject }
        ?.get("data") as? kotlinx.serialization.json.JsonObject
        ?: throw RuntimeException("node logs answer carries no data")
    fun text(o: kotlinx.serialization.json.JsonObject, k: String): String =
        (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
    val logs = (data["logs"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { e ->
        (e as? kotlinx.serialization.json.JsonObject)?.let { o ->
            SystemLogApiData(timestamp = text(o, "timestamp"), level = text(o, "level"), service = text(o, "service"), message = text(o, "message"))
        }
    }
    val total = (data["total"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull() ?: logs.size
    val more = (data["has_more"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "true"
    return SystemLogsData(logs = logs, total = total, hasMore = more)
}

/** The two log reads System Logs makes, as an interface so the view model is driven by a fake in tests. */
interface LogsReadApi {
    /** `GET {baseUrl}/v1/telemetry/logs`: the agent's, or an earlier node's own. */
    suspend fun brainLogs(level: String?, service: String?, limit: Int): SystemLogsData
    /** `GET {node}/v1/node/telemetry/logs`: a 0.6 node's own logs (owner session). */
    suspend fun nodeLogs(level: String?, service: String?, limit: Int): SystemLogsData
}

class ClientLogsRead(private val client: CIRISApiClient) : LogsReadApi {
    override suspend fun brainLogs(level: String?, service: String?, limit: Int): SystemLogsData =
        client.getSystemLogs(level = level, service = service, limit = limit)
    override suspend fun nodeLogs(level: String?, service: String?, limit: Int): SystemLogsData =
        client.getNodeOwnLogs(level = level, service = service, limit = limit)
}

/** What System Logs asks the agent for. An interface so the view model is driven by a fake in tests. */
interface LogsDownloadApi {
    suspend fun download(tailKib: Int = DEFAULT_TAIL_KIB): LogsDownload

    companion object {
        /** The agent's own default per file; its bounds are 1..8192. */
        const val DEFAULT_TAIL_KIB = 2048
    }
}

class ClientLogsDownload(private val client: CIRISApiClient) : LogsDownloadApi {
    override suspend fun download(tailKib: Int): LogsDownload = client.downloadLogsZip(tailKib)
}

/** The file name from a `Content-Disposition` header, or null. */
fun dispositionFileName(header: String?): String? =
    header?.let { Regex("""filename\*?=(?:UTF-8'')?"?([^";]+)"?""", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1)?.trim() }
        ?.substringAfterLast('/')?.substringAfterLast('\\')?.takeIf { it.isNotBlank() }
