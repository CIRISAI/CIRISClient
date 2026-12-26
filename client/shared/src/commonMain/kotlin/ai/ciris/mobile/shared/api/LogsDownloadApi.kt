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
     * the node's proxy answers 502 ([isNodeGatewayRefusal]). The node is up; the agent behind it is not
     * answering.
     */
    data object AgentNotAnswering : LogsDownload
    /**
     * Anything else: the status, the answer's own words when it said any, and the bundle's key for why: its reason id when
     * it named one, or the sentence for a no without an id (the owner's stop, too many requests, an ended session).
     */
    data class Failed(val status: Int, val detail: String?, val reasonId: String? = null) : LogsDownload
}

/**
 * Is this the node's reverse proxy saying the agent behind it did not answer? Since 0.7.7 its 502 names itself,
 * `proxy.agent_not_answering` (CIRISServer#1055); an earlier node sends plain text beginning `upstream `.
 * The agent's own 502 (its proxy towards the node) is JSON with a `detail`, and is not this; nor is
 * `proxy.agent_answer_not_passed`, where the agent did answer and the node could not pass it on.
 */
fun isNodeGatewayRefusal(status: Int, body: String): Boolean =
    status == 502 && (
        body.trimStart().startsWith("upstream ") ||
            NodeRefusal.fromBody(status, body).reasonId == "proxy.agent_not_answering"
        )

/** What a log read is asked of: the brain's `/v1/telemetry/logs`, or the node's own `/v1/node/telemetry/logs`. */
enum class LogsRoute { BRAIN, NODE_OWN }

/**
 * Where a log line came from, in the person's words (CIRISClient#477): this DEVICE (the node's own
 * log) or the AGENT on it. System Logs is one list; this is the label each line carries and the
 * thing the filter narrows by. There is no source to choose before a list is shown.
 */
enum class LogOrigin { DEVICE, AGENT }

/** One read the one stream makes: whose lines they are, and the route that serves them. */
data class LogsAsk(val origin: LogOrigin, val route: LogsRoute)

/**
 * The reads behind System Logs (CIRISClient#374, #477). On a 0.6 node (`edition` 2, rev 21) the
 * device's own lines are at `/v1/node/telemetry/logs`, which does not pass through the agent, and
 * the agent's are at `/v1/telemetry/logs` through the node's proxy: both are asked when there is an
 * agent, so a silent agent hides nothing of the device's. On an earlier node, or one whose edition
 * is not read, `/v1/telemetry/logs` is the only route and its host is the agent where there is one.
 */
fun logsAsks(
    hasAgent: Boolean,
    edition: ai.ciris.mobile.shared.models.capability.NodeEdition,
): List<LogsAsk> =
    if (edition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2) {
        listOfNotNull(
            LogsAsk(LogOrigin.DEVICE, LogsRoute.NODE_OWN),
            LogsAsk(LogOrigin.AGENT, LogsRoute.BRAIN).takeIf { hasAgent },
        )
    } else {
        listOf(LogsAsk(if (hasAgent) LogOrigin.AGENT else LogOrigin.DEVICE, LogsRoute.BRAIN))
    }

private val LOG_LEVEL_RANK = mapOf("TRACE" to 0, "DEBUG" to 1, "INFO" to 2, "WARN" to 3, "WARNING" to 3, "ERROR" to 4, "CRITICAL" to 5)

/** How severe a level is; WARN and WARNING are one. A level neither host names reads as INFO. */
fun logLevelRank(level: String): Int = LOG_LEVEL_RANK[level.trim().uppercase()] ?: 2

/**
 * The level spellings to ask [route] for, to get every line at or above [min]. Both hosts match a
 * level EXACTLY (CIRISServer `telemetry_logs.rs` `eq_ignore_ascii_case`; CIRISAgent
 * `telemetry_logs_reader.py` `entry.level != level.upper()`), so "INFO and above" is one request
 * per level. The node writes TRACE, DEBUG, INFO, WARN, ERROR; the agent DEBUG, INFO, WARNING,
 * ERROR, CRITICAL; before edition 2 the one route may be either host, so it is asked for both
 * spellings of a warning. Null asks for everything in one request.
 */
fun wireLevelsAtOrAbove(
    min: String?,
    route: LogsRoute,
    edition: ai.ciris.mobile.shared.models.capability.NodeEdition,
): List<String?> {
    if (min == null) return listOf(null)
    val spoken = when {
        route == LogsRoute.NODE_OWN -> listOf("TRACE", "DEBUG", "INFO", "WARN", "ERROR")
        edition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2 ->
            listOf("DEBUG", "INFO", "WARNING", "ERROR", "CRITICAL")
        else -> listOf("TRACE", "DEBUG", "INFO", "WARNING", "WARN", "ERROR", "CRITICAL")
    }
    return spoken.filter { logLevelRank(it) >= logLevelRank(min) }
}

/**
 * A log timestamp as microseconds since the epoch, or null when it is not a time. The node writes
 * RFC 3339 with microseconds and `Z`; the agent an ISO time with an offset, or with none.
 */
fun logTimeMicros(timestamp: String): Long? {
    val t = timestamp.trim().replace(' ', 'T')
    if (t.isEmpty()) return null
    val instant = runCatching { kotlinx.datetime.Instant.parse(t) }.getOrNull()
        ?: runCatching { kotlinx.datetime.Instant.parse(t + "Z") }.getOrNull()
        ?: return null
    return instant.epochSeconds * 1_000_000L + instant.nanosecondsOfSecond / 1_000L
}

/** Oldest first, whichever way the host sent them (the node answers newest first, the agent oldest first). */
private fun oldestFirst(lines: List<SystemLogApiData>): List<SystemLogApiData> {
    val first = lines.firstOrNull()?.let { logTimeMicros(it.timestamp) } ?: return lines
    val last = logTimeMicros(lines.last().timestamp) ?: return lines
    return if (first > last) lines.asReversed() else lines
}

/** One line of the one stream: the line and where it came from. */
data class OriginLine(val origin: LogOrigin, val line: SystemLogApiData)

/**
 * The `service` of every line the node wrote, in the AI assistant's answer (CIRISAgent 3.1.1,
 * `telemetry_logs_reader.py` `NODE_SERVICE`; its `service` filter selects them).
 */
const val NODE_SERVICE_AT_AGENT = "ciris_node"

/**
 * Whose each line is: who wrote it, not who handed it over. The AI assistant's answer holds the
 * node's lines as well ([NODE_SERVICE_AT_AGENT]), and those are this device's. Where the node's own
 * route answered with lines they are the same ones a second time, and go. Where it has none (a node
 * inside the assistant's process, as on every phone, writes no file of its own) or did not answer,
 * they are the only ones there are.
 */
fun linesByWriter(pages: Map<LogOrigin, List<SystemLogApiData>>): Map<LogOrigin, List<SystemLogApiData>> {
    val (nodes, own) = (pages[LogOrigin.AGENT] ?: return pages).partition { it.service == NODE_SERVICE_AT_AGENT }
    if (nodes.isEmpty()) return pages
    return mapOf(LogOrigin.DEVICE to pages[LogOrigin.DEVICE].orEmpty().ifEmpty { nodes }, LogOrigin.AGENT to own)
}

/**
 * **The one stream** (CIRISClient#477): every origin's page in one list, ordered by time, oldest
 * first, each line keeping its origin, cut to the newest [limit]. A line whose timestamp is not a
 * time sorts as the oldest. The sort is stable, so lines of one origin in one microsecond keep the
 * order their host wrote them in.
 */
fun mergeLogLines(pages: Map<LogOrigin, List<SystemLogApiData>>, limit: Int): List<OriginLine> =
    pages.flatMap { (origin, lines) -> lines.map { OriginLine(origin, it) } }
        .sortedBy { logTimeMicros(it.line.timestamp) ?: Long.MIN_VALUE }
        .takeLast(limit.coerceAtLeast(0))

/**
 * Reads one origin's page at or above a level, asking as little as the answers allow.
 *
 * With no level, one request. With one, the first request asks for everything: when the answer is
 * not a full page, or holds nothing below the level, it IS the page and that was the only request
 * (the usual case once the node's own filter is `info`, CIRISAgent 3.0.10). When lines below the
 * level crowd a full page (a node writing `PKT_TX` at DEBUG once a millisecond), the origin is
 * remembered as crowded and asked once per level at or above the one wanted
 * ([wireLevelsAtOrAbove]) from then on, until [forget].
 */
class LogsPageReader(private val reads: LogsReadApi) {
    private val crowded = mutableSetOf<LogsAsk>()

    /** Ask for everything first again: a manual refresh, a changed filter, the screen opening. */
    fun forget() = crowded.clear()

    suspend fun page(
        ask: LogsAsk,
        edition: ai.ciris.mobile.shared.models.capability.NodeEdition,
        min: String?,
        service: String?,
        limit: Int,
    ): List<SystemLogApiData> {
        suspend fun get(level: String?): List<SystemLogApiData> = oldestFirst(
            if (ask.route == LogsRoute.NODE_OWN) reads.nodeLogs(level, service, limit).logs
            else reads.brainLogs(level, service, limit).logs,
        )
        if (min == null) return get(null)
        val floor = logLevelRank(min)
        if (ask !in crowded) {
            val all = get(null)
            val kept = all.filter { logLevelRank(it.level) >= floor }
            if (kept.size == all.size || all.size < limit) return kept
            crowded += ask
        }
        return wireLevelsAtOrAbove(min, ask.route, edition).flatMap { get(it) }
    }
}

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

/**
 * What a line's writer sent with it, for the open line: who and what it is about, what went wrong, then the rest, by
 * the writer's own names. A correlation id that is the trace's own is not said twice, a value the audit trail repeats
 * under a name already said is not either, and an empty value is not said at all.
 */
internal fun logDetails(
    trace: String?,
    correlation: String?,
    user: String?,
    entity: String?,
    error: Map<String, kotlinx.serialization.json.JsonElement>,
    rest: Map<String, kotlinx.serialization.json.JsonElement>,
): Map<String, String> {
    fun plain(v: kotlinx.serialization.json.JsonElement): String =
        if (v is kotlinx.serialization.json.JsonNull) "" else (v as? kotlinx.serialization.json.JsonPrimitive)?.content ?: v.toString()
    val said = linkedMapOf<String, String>()
    fun say(name: String, value: String?) {
        if (!value.isNullOrBlank() && value != "{}" && value != "[]" && name !in said) said[name] = value
    }
    say("correlation_id", correlation?.takeIf { it != trace })
    say("user_id", user)
    say("entity_id", entity)
    error.forEach { (name, value) -> say(name, plain(value)) }
    rest.forEach { (name, value) -> if (name != "error_details" || error.isEmpty()) say(name, plain(value)) }
    return said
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
