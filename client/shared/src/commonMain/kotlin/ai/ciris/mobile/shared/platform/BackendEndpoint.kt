package ai.ciris.mobile.shared.platform

/**
 * WHERE THE BACKEND IS, AND HOW TO ASK IT IF IT IS READY.
 *
 * There are two, and which one serves depends on a choice the person made in the
 * setup wizard:
 *
 *   WITH an AI assistant — the agent runs, serving `:8080`. Readiness is
 *   `/v1/system/health`, whose payload drives the startup screen's per-service
 *   progress.
 *
 *   WITHOUT one (CIRISAgent#1149, from 2.11.0) — the brain shuts down and the
 *   process becomes the node. Only `:4243` serves; `:8080` goes away.
 *
 * ONE PLACE, DELIBERATELY. Both mobile actuals hard-coded the host and the path
 * as constants, and desktop has its own. Three copies of "where is the backend"
 * is how the automation layer ended up with three copies of one rule and a fix
 * landing in two of them (CIRISClient#33). The actuals consult this instead.
 *
 * THIS FILE DOES NOT DECIDE WHICH MODE IS IN EFFECT. It only maps the answer to
 * an address, so it stays a pure function that can be tested without a device —
 * which matters because getting it wrong shows the user a spinner forever, with
 * no way to tell a slow boot from a dead one.
 */
data class BackendEndpoint(
    /** TCP port the backend listens on. */
    val port: Int,
    /** Path to poll for readiness. */
    val healthPath: String,
) {
    /**
     * THE HOST IS THE CALLER'S, NOT OURS.
     *
     * Android must say `localhost` and not `127.0.0.1` — the WebView's
     * Same-Origin Policy treats them as different origins, and the loopback
     * literal breaks it. iOS uses `127.0.0.1`. Baking either into this file
     * would have silently broken the other, so the port and the path are shared
     * and the host stays where the constraint lives.
     */
    fun baseUrl(host: String): String = "http://$host:$port"

    fun healthUrl(host: String): String = baseUrl(host) + healthPath
}

/** The agent, with a brain. Its health payload carries per-service progress. */
val AGENT_ENDPOINT = BackendEndpoint(port = 8080, healthPath = "/v1/system/health")

/**
 * The node alone, after a run-without-AI setup.
 *
 * 200 MEANS SERVING, AND THAT IS SETTLED (CIRISServer#548).
 *
 * This was written provisionally, on the worry that a 200 might also mean "still
 * opening its stores" — the absence-read-as-a-positive that produced
 * CIRISClient#21 and #34. The node team checked and the worry does not apply
 * here: `/health` serves a CONSTANT `"status": "ok"` (`health.rs::plain_health`),
 * and `"starting"` has no producer anywhere in the node. The one place that word
 * appears is the desktop wheel launcher's own allowance, which was a leftover
 * rather than a contract and is being removed. So there is no intermediate state
 * to miss: refused while coming up, 200 once serving.
 *
 * DO NOT key on `"starting"`. If a richer answer is ever wanted,
 * `node.standing == "identified"` is the field, and `/v1/health` — not this
 * route — is where a bare node serves `services`, `warnings`, `degraded_mode`
 * and the rest. `/health` is deliberately the small one, polled by every watcher
 * in the mesh on a timer, which is exactly our use.
 *
 * `degraded` IS a serving state on `/v1/health`, so a future switch to that route
 * must treat `ok|degraded` as ready and must not read `degraded` as down.
 */
val NODE_ONLY_ENDPOINT = BackendEndpoint(port = 4243, healthPath = "/health")

/**
 * Which backend this install talks to.
 *
 * @param runWithoutAi the wizard's answer, read back from `CIRIS_RUN_WITHOUT_AI`
 *        in the home's `.env`. **Absent means false**, and that is correct only
 *        while the legacy default is brain-present: every install predating the
 *        flag serves `:8080`. If that default ever inverts, this has to become
 *        three-state rather than silently reading "unknown" as "with AI".
 */
fun backendEndpoint(runWithoutAi: Boolean): BackendEndpoint =
    if (runWithoutAi) NODE_ONLY_ENDPOINT else AGENT_ENDPOINT

/**
 * Read the wizard's answer out of `.env` content.
 *
 * Tolerant of what a shell-ish file actually contains — quotes, spacing,
 * comments, casing — because a mis-parse here does not fail loudly. It sends the
 * client to a port nothing is listening on, and the user sees a spinner.
 */
/**
 * Did the home RECORD an answer, and which one?
 *
 * `true`/`false` when `CIRIS_RUN_WITHOUT_AI` is present; **null when it is
 * absent** — a first run, a wiped home, a file we could not read, or a home
 * the flag has not been written to yet. Distinguishing the third state is the
 * whole point: [runWithoutAiFromEnv] answers a Boolean and so cannot tell
 * "the owner said no" from "nobody has said anything", and reading the second
 * as the first is how a recorded hand-off got undone (CIRISClient#48).
 */
fun runWithoutAiRecorded(envContent: String?): Boolean? =
    envValue(envContent, "CIRIS_RUN_WITHOUT_AI")?.let { it.lowercase() in RUN_WITHOUT_AI_TRUE }

fun runWithoutAiFromEnv(envContent: String?): Boolean = runWithoutAiRecorded(envContent) == true

// EXACTLY the set the agent's reader accepts — no wider, no narrower.
//
// This is not a detail. Reviewing this file, the agent found their own
// reader also accepted `on`, so `CIRIS_RUN_WITHOUT_AI=on` in a
// hand-edited .env would have sent the agent to :4243 while we polled
// :8080 — a dead app, with nothing in either log saying why. They
// narrowed to match (CIRISAgent da584bc1d). A widening on either side
// desynchronises the two, so the negative cases are tested here too.
private val RUN_WITHOUT_AI_TRUE = setOf("true", "1", "yes")

/**
 * What `.env` content records for [key]: the value of the first line that names
 * it, quotes and spacing removed, or null when no line does. A line that names
 * the key and gives it nothing answers the empty string, which is not null:
 * "recorded as empty" and "never recorded" are different answers.
 *
 * This is the client's reader for the wizard's answer above. It is NOT how the
 * agent reads the file where a file is unusual (a key named twice, a name in
 * another case, quotes inside quotes); [envValueAsAgentReads] is.
 */
fun envValue(envContent: String?, key: String): String? =
    envLines(envContent).firstOrNull { it.first.equals(key, ignoreCase = true) }
        ?.second?.removeSurrounding("\"")?.removeSurrounding("'")?.trim()

/**
 * What the AGENT's launcher reads for [key] out of the same content, for a value
 * the two must agree on to the character: the node's key id (`CIRIS_NODE_KEY_ID`,
 * desktop's `NodeLaunchArgs`), where a different answer is a different node.
 *
 * CIRISAgent `ciris_engine/node_only.py` (`read_env_file`, then
 * `node_only_config`), read at 0e977bc4. Its rule, kept line for line:
 *  - a line is trimmed; blank lines, lines that start with `#` and lines with no
 *    `=` are skipped;
 *  - the name is what is before the first `=`, trimmed, and is matched EXACTLY;
 *  - the value is what is after it, trimmed, with ONE pair of matching quotes
 *    taken off when it starts and ends with the same one;
 *  - the LAST line that names the key wins, and it wins even when it is empty;
 *  - the value is then trimmed again, and an empty one is no value.
 *
 * Null when the content records no value for [key] by that rule.
 */
fun envValueAsAgentReads(envContent: String?, key: String): String? =
    envLines(envContent).lastOrNull { it.first == key }?.second?.let { value ->
        val quoted = value.length >= 2 && value.first() == value.last() && value.first() in "\"'"
        (if (quoted) value.substring(1, value.length - 1) else value).trim().takeIf { it.isNotEmpty() }
    }

/** The `name=value` lines of `.env` content, each side trimmed: the one place a line of that file is taken apart. */
private fun envLines(envContent: String?): List<Pair<String, String>> =
    envContent.orEmpty().lineSequence().map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") && '=' in it }
        .map { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
        .filter { it.first.isNotEmpty() }
        .toList()

/**
 * The endpoint this process is using, resolved once the home's `.env` has been read.
 *
 * A single holder rather than a constructor parameter threaded through both
 * mobile runtimes: those are `actual` classes built by platform factories, and
 * widening their construction would mean editing four platform files to carry a
 * value that is the same everywhere. It mirrors `TestAutomationState`, which is
 * a singleton for the same reason.
 *
 * DEFAULTS TO THE AGENT, and that default is load-bearing. If the `.env` cannot
 * be read at all — a first run, a wiped home, a platform that has not wired
 * [resolveFrom] yet — the client must go to `:8080`, because that is where every
 * install predating CIRIS_RUN_WITHOUT_AI serves. Defaulting the other way would
 * point a working install at a port nothing is listening on.
 */
object ActiveBackend {
    @kotlin.concurrent.Volatile
    var endpoint: BackendEndpoint = AGENT_ENDPOINT
        private set

    /** Read the wizard's answer out of `.env` content and select the endpoint. */
    /**
     * Select the backend from `.env` content.
     *
     * THREE STATES, NOT TWO (CIRISClient#48, second cut). This used to read
     * `runWithoutAiFromEnv`, which answers a Boolean and therefore folds
     * "absent" into "false" — correct for a FIRST read, and wrong for every
     * one after it. A re-resolve over an unreadable or not-yet-written `.env`
     * silently moved the client back to the agent port, undoing a hand-off
     * that had already happened, and nothing logged that it had.
     *
     * So absence now means KEEP WHAT WE HAVE. Only an explicit
     * `CIRIS_RUN_WITHOUT_AI=false` moves back to the agent — that is the
     * documented one-run override, and it is a statement rather than a
     * silence. This is the endpoint half of the invariant the agent asked for
     * on #43: once run-without-AI is recorded, nothing may quietly put the
     * client back on the agent port.
     */
    fun resolveFrom(envContent: String?) {
        endpoint = when (runWithoutAiRecorded(envContent)) {
            true -> NODE_ONLY_ENDPOINT
            false -> AGENT_ENDPOINT
            null -> endpoint
        }
    }

    /** Back to the default. For tests, and for a wipe that removes the home. */
    fun reset() {
        endpoint = AGENT_ENDPOINT
    }

    /**
     * A backend is ALREADY ANSWERING at [endpoint] on the loopback, and this
     * process is going to be its client rather than start its own. What is
     * serving outranks what `.env` predicts: the `.env` answers "which port
     * would our backend use", and an answering port has already settled it.
     * [resolveFrom] still applies afterwards — an explicit
     * `CIRIS_RUN_WITHOUT_AI` moves the client as documented; an absent one
     * keeps this.
     */
    fun attach(answering: BackendEndpoint) {
        endpoint = answering
    }
}

/**
 * THE LOOPBACK NAME THIS PLATFORM MUST USE.
 *
 * Android has to say `localhost`: the WebView's Same-Origin Policy treats it
 * and `127.0.0.1` as different origins, and the literal breaks it. Everywhere
 * else `127.0.0.1` is the honest answer. Both call sites used to hardcode
 * their own, which was fine while only `PythonRuntime` needed one and became a
 * trap the moment a second reader appeared.
 */
expect val LOOPBACK_HOST: String

/**
 * Point the client at the backend the home's `.env` says is running.
 *
 * THE SWITCH WAS BUILT AND NEVER PLUGGED IN (CIRISClient#43). `ActiveBackend`
 * and `runWithoutAiFromEnv` shipped in 0.5.203 with tests that call
 * `resolveFrom` directly — and NOTHING IN PRODUCTION CALLED IT, on any
 * platform. So `ActiveBackend.endpoint` stayed at its `AGENT_ENDPOINT` default
 * forever: a run-without-AI install polled `:8080` after the agent had already
 * handed off to the node on `:4243`, and the user watched "Restarting your
 * node…" for as long as they were willing to.
 *
 * Call this at startup AND when setup completes. The second is not optional:
 * the hand-off replaces the AGENT process, not the client, so a client that
 * only resolves at startup has already decided before the answer exists.
 *
 * THE NODE URL IS ONLY FORCED IN THE RUN-WITHOUT-AI DIRECTION. Anything else
 * would stamp on `CIRIS_NODE_URL` and on operators attached to someone else's
 * node — the exact defect CIRISClient#26 was about. The invariant this
 * enforces is the narrow one: once run-without-AI is recorded, no path may
 * leave the client talking to the agent port.
 *
 * @return the endpoint now in effect.
 */
suspend fun syncBackendFromEnv(
    updater: EnvFileUpdater,
    apiClient: ai.ciris.mobile.shared.api.CIRISApiClient,
): BackendEndpoint =
    syncBackendFrom(
        object : EnvReader {
            override suspend fun readRawEnv(): String? = updater.readRawEnv()
        },
        apiClient,
    )

/**
 * What [syncBackendFromEnv] needs from a home: its `.env`, or null.
 *
 * A one-method seam so the wiring is testable without a device. `EnvFileUpdater`
 * is an expect class with a platform constructor, so a test cannot build one —
 * which is a large part of why this path went unwired and unnoticed.
 */
interface EnvReader {
    suspend fun readRawEnv(): String?
}

/**
 * See [syncBackendFromEnv].
 *
 * [apiClient] is NOT optional, and that is the point. The first cut of this
 * moved `LOCAL_NODE_URL` — which federation call sites read — and left the
 * client every ORDINARY call goes through pinned at whatever it was
 * constructed with, because `CIRISApp` builds it once inside a `remember`.
 * So the node URL moved to :4243 and login still went to :8080. Taking the
 * client as a required argument means the two cannot move apart again;
 * a caller that has one cannot forget to hand it over.
 */
suspend fun syncBackendFrom(
    reader: EnvReader,
    apiClient: ai.ciris.mobile.shared.api.CIRISApiClient,
    /**
     * Does a BRAIN answer at this URL? Injectable so the wiring is testable
     * without a network. The default asks the real health route and requires
     * the answer to come from an agent — a node that happens to be listening
     * says `role = "fabric-node"` and does not count.
     */
    agentAnswers: suspend (String) -> Boolean = { url ->
        runCatching { apiClient.getNodeHealth(url) }
            .map { it.role != "fabric-node" }
            .getOrDefault(false)
    },
): BackendEndpoint {
    ActiveBackend.resolveFrom(runCatching { reader.readRawEnv() }.getOrNull())
    val endpoint = ActiveBackend.endpoint
    // ONLY A DEFAULT IS MOVED. An operator who named an address — CIRIS_API_URL
    // to a remote brain, say — is not second-guessed by a loopback probe. The
    // two loopback defaults are the only bases this function will ever change.
    val loopbackDefaults = setOf(
        AGENT_ENDPOINT.baseUrl(LOOPBACK_HOST),
        NODE_ONLY_ENDPOINT.baseUrl(LOOPBACK_HOST),
    )
    when (endpoint) {
        NODE_ONLY_ENDPOINT -> {
            val url = endpoint.baseUrl(LOOPBACK_HOST)
            // INFERRED, not declared — an operator's custom port outranks it (#52).
            ai.ciris.mobile.shared.api.CIRISApiClient.setInferredLocalNodeUrl(url)
            // updateBaseUrl recreates every SDK instance, so this reaches the
            // ~13 generated APIs as well as the direct HTTP calls.
            if (apiClient.baseUrl != url) apiClient.updateBaseUrl(url)
        }
        AGENT_ENDPOINT -> {
            // THE OTHER HALF OF THE SWITCH (CIRISClient#54). This branch used to
            // be absent: the function re-pointed the client TOWARD the node and
            // never toward the brain. On a with-AI install with no CIRIS_NODE_URL
            // the client therefore lived on Main.kt's :4243 default for good,
            // and every brain-only route — add provider, list-models,
            // /v1/system/llm — 404ed against a node that serves none of them.
            //
            // PROBE-GATED, NOT ASSUMED. The gate's desktops run a bare node with
            // no .env, which resolves to AGENT here too; moving them to :8080
            // unconditionally would aim them at a dead port. So the brain has
            // to answer first. Nothing on :8080 means nothing changes, and the
            // gate keeps reporting clientMode=NODE at :4243 exactly as before.
            val url = endpoint.baseUrl(LOOPBACK_HOST)
            if (apiClient.baseUrl in loopbackDefaults &&
                apiClient.baseUrl != url &&
                agentAnswers(url)
            ) {
                apiClient.updateBaseUrl(url)
            }
        }
    }
    return endpoint
}
