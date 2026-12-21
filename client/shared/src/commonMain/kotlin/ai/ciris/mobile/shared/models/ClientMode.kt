package ai.ciris.mobile.shared.models

/**
 * The ONE node-vs-agent gate for the universal client.
 *
 * The same app runs against either:
 *   - a bare **ciris-server node** (no AI/brain)            → [NODE]
 *   - a full **CIRIS agent** (ciris-server + cognitive brain) → [AGENT]
 *
 * NODE VENDOR DRIFT #27 (restored after the 2.9.28 re-vendor dropped it): the
 * THREE-state folded-brain verdict (CIRISServer#390). Upstream's two-state
 * account of this gate is restored to ours below; upstream's `brainUnconfigured`
 * demotion (CIRISAgent#1075) is KEPT and composed with it.
 *
 * This is the single source of truth: it is derived from the server capability
 * probe (see [clientModeFrom]) after the server is reachable — at startup, and
 * again on every node switch — held as app/startup state in `CIRISApp`, and
 * read everywhere that must branch on node-vs-agent (the 22 cognitive service
 * lights, "agent" wording in login/status/startup, the WORK-state wait). Do NOT
 * scatter ad-hoc probes — everything keys off this gate.
 *
 * Canonical signal (see `src/health.rs` server-side, CIRISServer#390): since
 * server 0.5.168 `/v1/system/health` is the node's health MERGED with the
 * folded brain's — a bare node serves
 * `{"data":{"status":"ok","role":"fabric-node","services":{},"agent":{"folded":false,…}}}`
 * with **no `cognitive_state`**; a folded brain's `cognitive_state` + service
 * map are merged on top, and `data.agent.{folded,reachable}` carries the
 * THREE-state verdict. AGENT iff the server reports a `cognitive_state`, a
 * non-empty agent service map, or an answering folded brain; NODE otherwise —
 * unless the brain is folded-but-not-answering, which is UNDETERMINED (see
 * [ModeProbe]) and must be retried, never latched. A brain that answers but
 * says it is still unconfigured is NODE either way (CIRISAgent#1075).
 */
enum class ClientMode {
    /** Bare ciris-server node — no cognitive brain, no 22-service map. */
    NODE,

    /** Full CIRIS agent — ciris-server + cognitive brain (reports cognitive_state). */
    AGENT;

    val isAgent: Boolean get() = this == AGENT
    val isNode: Boolean get() = this == NODE
}

/**
 * Should a caller SPEND TIME waiting for a cognitive brain to reach WORK?
 *
 * **A null gate is not a reason to wait** (CIRISClient#48). `CIRISApp` holds two
 * derivations of the same nullable gate and they must default in OPPOSITE
 * directions:
 *
 *   - `isAgentMode = clientMode?.isAgent ?: true` — WORDING. Copy reads
 *     naturally before the probe lands, and being briefly wrong costs a noun.
 *   - this one, `?: false` — CONTROL FLOW. Being wrong costs the user 30
 *     seconds per wait, and there are three such waits.
 *
 * They were one identifier. On a run-without-AI install the gate is still
 * unprobed when login succeeds, so the wording default leaked into the wait: the
 * client polled `getSystemStatus()` for a cognitive state on a bare node for the
 * loop's full 150 × 200 ms budget before composing Interact. Measured against a
 * credential login that had already SUCCEEDED in ~200 ms: **34.1 s on linux,
 * 36.1 on macOS, 40.1 on Windows**.
 *
 * A function rather than an expression at the call site so the rule is pinned by
 * [ClientModeShouldWaitTest] instead of by three copies of `?: false` that a
 * future edit can quietly flip back — which is exactly how this defect arrived.
 *
 * @param mode the probed gate; `null` means NOT PROBED YET, never "assume agent".
 */
fun shouldWaitForAgent(mode: ClientMode?): Boolean = mode?.isAgent ?: false

/**
 * NODE VENDOR DRIFT #27 (restored after the 2.9.28 re-vendor dropped it).
 *
 * A mode derivation that can say "not yet" ([undetermined]) without growing the
 * two-valued [ClientMode] enum — 20+ call sites branch on NODE-vs-AGENT and a
 * third enum value would force every one of them to answer a question they
 * cannot. [undetermined] is a RETRY signal, not a verdict: the caller must
 * re-probe (bounded) and must NOT latch [mode] as final while it is set.
 */
data class ModeProbe(
    val mode: ClientMode,
    val undetermined: Boolean,
    /**
     * IS THERE A BRAIN HERE AT ALL — regardless of whether it is configured yet.
     *
     * [mode] answers a NARROWER question than it looks like it answers: "should
     * the agent surfaces and the AGENT-only pollers run". It deliberately
     * demotes a folded brain that reports itself unconfigured (CIRISAgent#1075)
     * because such a brain 503s every agent poller — including, per the comment
     * on that arm, `addLlmProvider`, "so the user could not configure an escape".
     *
     * The SETUP WIZARD asks a different question: is there a brain that needs
     * configuring? For that, being unconfigured is the REASON TO OFFER THE STEP,
     * not to hide it — and using [mode] made it circular. On a folded agent's
     * first run the brain is unconfigured by definition, so the gate said NODE,
     * so the wizard dropped the AI step, so the brain stayed unconfigured and
     * the user reached chat to silence (CIRISClient#21).
     *
     * `folded && reachable` — a brain that exists and is answering. Nothing
     * about its readiness, which is the wizard's job to fix.
     */
    val brainPresent: Boolean = false,
)

/** The runtime's own answer to "what am I" — `data.role` in `/v1/system/health`. */
const val ROLE_AGENT = "agent"

/**
 * A node with no brain folded on top of it.
 *
 * NOT the complement of [ROLE_AGENT], and nothing branches on it. A node's
 * merged health keeps the NODE's own `role` even while a folded brain answers
 * over it (`foldedReachableEnvelope` in ClientModeTest pins exactly that), so
 * `fabric-node` means "ask the other signals", never "there is no brain".
 */
const val ROLE_FABRIC_NODE = "fabric-node"

/** The `cognitive_state` an AI assistant reports while it has not been set up. */
const val COGNITIVE_STATE_SETUP = "SETUP"

/**
 * WHO ANSWERS "IS THE AI ASSISTANT SET UP?" (CIRISClient#605, item 1; decided by the client lead).
 *
 * On a node that names `node:forwards-agent-routes` (server 0.7.4+), `GET /v1/setup/status` on the
 * node's port is the NODE's own setup, about the node: it answers whether the node has an owner and
 * sends no `has_env_file`. It can no longer tell whether the assistant is configured. The assistant's
 * own answer arrives in the folded health instead: CIRISAgent 3.0.13 reports `cognitive_state`
 * [COGNITIVE_STATE_SETUP] only when its processor has not started and it is in first run, and a running
 * processor never reports it. So on such a node `SETUP` means unconfigured.
 *
 * Elsewhere the older reading stands. An older assistant can report `SETUP` mid-boot while configured,
 * and it sits behind a node that does not forward its routes, so it never names the feature; there the
 * setup-status answer (`setup_required && !has_env_file`) decides, passed in as [setupStatusUnconfigured].
 *
 * Gated on the feature, never on a version, as every edition gate here is.
 *
 * @param forwardsAgentRoutes the node names `node:forwards-agent-routes` in its conformance features.
 * @param cognitiveState `cognitive_state` of the node's folded `/v1/system/health` (null when absent).
 * @param setupStatusUnconfigured the older reading; a caller on a forwarding node need not ask for it.
 */
fun brainUnconfiguredFrom(
    forwardsAgentRoutes: Boolean,
    cognitiveState: String?,
    setupStatusUnconfigured: Boolean,
): Boolean = if (forwardsAgentRoutes) cognitiveState == COGNITIVE_STATE_SETUP else setupStatusUnconfigured

/**
 * Derive the [ClientMode] from a probed `/v1/system/health` snapshot. AGENT iff
 * the server reports a `cognitive_state` (the agent enrichment) OR a non-empty
 * agent service map; otherwise a bare NODE.
 *
 * A brain that has not completed setup is NODE regardless of what it reports —
 * see [brainUnconfigured].
 *
 * This is the TWO-QUESTION-FREE form: it answers only "is this an agent?" and
 * its answer is final. Surfaces that carry `data.agent.{folded,reachable}` — the
 * node's merged health since server 0.5.168 — should call the [ModeProbe]
 * overload instead, which can additionally say "a brain exists but has not
 * answered yet" (CIRISServer#390). Kept as the plain-[ClientMode] entry point so
 * every existing call site (`CIRISApp`'s startup gate, the `getSystemStatus`
 * fallback, the pre-0.5.168 wire shape) compiles and behaves unchanged.
 *
 * @param cognitiveState the `cognitive_state` field (null when absent — the node case).
 * @param serviceCount the agent service count reported in the health envelope (0 on a node).
 * @param brainUnconfigured the brain says it still needs setup and holds no config,
 *   so its 10 first-run services are the wizard's, not an agent's. Read it with
 *   [brainUnconfiguredFrom]: which signal answers depends on what the node forwards.
 * @param role `data.role` — the runtime's own declaration (CIRISAgent#1111).
 *   [ROLE_AGENT] settles the question outright; anything else, including null
 *   from a runtime too old to send it, falls through to the inference below.
 */
fun clientModeFrom(
    cognitiveState: String?,
    serviceCount: Int,
    brainUnconfigured: Boolean = false,
    role: String? = null,
): ClientMode =
    when {
        // A HALF-STARTED BRAIN IS NOT AN AGENT (CIRISAgent#1075).
        //
        // A brain with no config starts 10 of its 22 services — enough to serve
        // the setup wizard, not enough to be an agent. It still reports a
        // `cognitive_state` of "SETUP", and that non-null value was taken as
        // proof of an agent, so the client ran the full AGENT UI against a
        // runtime missing telemetry, audit and the LLM bus. Every AGENT-only
        // poller then hammered services that do not exist:
        //
        //     listAdapters      503
        //     getAuditEntries   503   (every 3s, with a full stack trace each)
        //     getLlmBusStatus   503
        //     getLlmProviders   503
        //     addLlmProvider    503   <- so the user could not configure an escape
        //
        // This gate exists precisely to stop AGENT-only pollers firing at a
        // server that cannot answer them — its call site says so. It just had no
        // way to know that SETUP is not readiness.
        //
        // KEYED ON THE BRAIN'S OWN SETUP STATE, NOT ON SERVICE COUNT. The first
        // version of this check tested `serviceCount == 0`, which never fires:
        // the count is derived from the `services` map in /v1/system/health, and
        // during first-run that map holds the 10 that ARE running. Only the brain
        // can say whether it is configured, so the caller asks it and passes the
        // answer in.
        brainUnconfigured -> ClientMode.NODE
        // WHAT THE RUNTIME SAYS IT IS BEATS WHAT WE CAN INFER ABOUT IT.
        // A bare node answers role="fabric-node"; the agent answers role="agent"
        // (CIRISAgent#1111). Everything below this line is inference over
        // symptoms — a cognitive_state that leaked, a service map that happened
        // to be non-empty — and inference is what read a half-started brain as
        // an agent (#1075) and a brain-carrying home as a bare node. The
        // declaration is checked AFTER brainUnconfigured on purpose: a brain
        // that still needs its wizard is honestly role="agent" and still must
        // not get the agent surface.
        role == ROLE_AGENT -> ClientMode.AGENT
        cognitiveState != null || serviceCount > 0 -> ClientMode.AGENT
        else -> ClientMode.NODE
    }

/**
 * NODE VENDOR DRIFT #27 (restored after the 2.9.28 re-vendor dropped it):
 * the THREE-state derivation, now composed with upstream's `brainUnconfigured`.
 *
 * Server 0.5.168 (CIRISServer#390) made the NODE's `/v1/system/health` the
 * UNION of both meanings: the brain's `cognitive_state`/`services` are merged
 * over the node's own health, plus `data.agent.{folded,reachable}` — THREE
 * states, not two. "No brain attached" and "a brain is attached and did not
 * answer" are different facts with different fixes, and before the split both
 * rendered as a bare NODE, hiding the 22 cognitive lights of the very agent
 * the client was talking to.
 *
 *   - AGENT iff a `cognitive_state` arrived, the agent service map is
 *     non-empty, or a folded brain ANSWERED (folded && reachable — a brain
 *     that answers is an agent even if its health omitted the usual fields).
 *   - [ModeProbe.undetermined] iff `folded && !reachable`: a brain EXISTS but
 *     is not answering yet. The fold boots the brain on a daemon thread AFTER
 *     the node composes, so an early probe legitimately lands here — the
 *     caller must retry, never commit NODE.
 *
 * TWO QUESTIONS, TWO PARAMETER GROUPS. The folded/reachable pair answers "is a
 * brain attached, and is it talking?"; [brainUnconfigured] answers "did that
 * brain say it is still a setup wizard?" — the axis this overload inherits from
 * the three-argument form above rather than re-deciding. When set it wins
 * outright: the brain ANSWERED (that is the only way a caller can learn it), so
 * NODE is a real verdict and there is nothing to retry, even if a stale
 * `reachable=false` arrived in the same breath.
 *
 * [agentFolded]/[agentReachable] deliberately carry NO defaults: that is what
 * keeps this overload and the plain-[ClientMode] one unambiguous — a call with
 * three or fewer arguments is the [ClientMode] form, four or more is this one.
 *
 * @param cognitiveState the `cognitive_state` field (null when absent — the node case).
 * @param serviceCount the agent service count reported in the health envelope (0 on a node).
 * @param agentFolded `data.agent.folded` — a brain is configured on this node
 *        (false when absent, which is also the pre-0.5.168 wire shape).
 * @param agentReachable `data.agent.reachable` — the folded brain answered the
 *        node's own health probe.
 * @param brainUnconfigured as above (CIRISAgent#1075) — the brain's own answer
 *        that it holds no config. Defaults false: a caller that cannot ask must
 *        not downgrade a live agent.
 * @param role `data.role` — as above (CIRISAgent#1111). Passed through to the
 *        inference, and additionally settles [ModeProbe.undetermined].
 */
fun clientModeFrom(
    cognitiveState: String?,
    serviceCount: Int,
    agentFolded: Boolean,
    agentReachable: Boolean,
    brainUnconfigured: Boolean = false,
    role: String? = null,
): ModeProbe {
    // A folded brain that ANSWERED is an agent even if its health omitted the
    // usual fields — unless it answered "I am not configured yet".
    val answeringFold = agentFolded && agentReachable && !brainUnconfigured
    // A runtime that DECLARED itself an agent (CIRISAgent#1111) has already
    // answered the only question `undetermined` exists to defer, so there is
    // nothing a bounded retry could learn. This does NOT weaken the fold retry:
    // a node's merged health keeps role="fabric-node" while a brain answers
    // over it, so the folded-but-unreachable path is unaffected on the common
    // wire — this arm only fires when talking to an agent runtime directly.
    val declaredAgent = role == ROLE_AGENT && !brainUnconfigured
    return ModeProbe(
        mode = if (answeringFold) {
            ClientMode.AGENT
        } else {
            clientModeFrom(cognitiveState, serviceCount, brainUnconfigured, role)
        },
        undetermined = agentFolded && !agentReachable && !brainUnconfigured && !declaredAgent,
        // Independent of readiness on purpose — see the field doc.
        brainPresent = agentFolded && agentReachable,
    )
}

// CLIENT_VERSION lives in the GENERATED ClientVersion.kt, in this same package —
// written by :shared:generateBuildFlavor from the repo-root VERSION file, which
// is also the published wheel's version. See client/VENDORING.md §4.
//
// It was a hand-edited `const val` here, kept in step with the substrate by a
// script in one consuming repo and by nothing at all in the other. Callers are
// unaffected: same package, same name, same `const val`.

/**
 * The oldest node this client can drive.
 *
 * **This is `node_min` from `compat/matrix.json`, and it must stay equal to it.**
 * `CompatibilityFloorMatchesMatrixTest` fails if they diverge.
 *
 * I first wrote 0.5.190 here, which was the SERVER's floor for the opposite
 * question. CIRISServer#497 declares `ciris-client>=0.5.190,<0.6` — which
 * CLIENT versions the server supports. This constant answers which NODE
 * versions the client supports, and the repo already had that answer, recorded
 * with a reason in the compatibility matrix and unchanged at 0.5.168 since
 * 0.5.185. Taking the server's number for it would have nagged on every node
 * between 0.5.168 and 0.5.190 — nodes the matrix says are supported — which is
 * the permanent nag the whole change was made to remove, moved to a different
 * boundary.
 *
 * So the floor is not "unearned" as I described it: it is stated and justified
 * in the matrix, one row per release, append-only. What was missing was
 * anything keeping the two copies equal. That is the test.
 */
const val MIN_NODE_VERSION: String = "0.5.168"

/**
 * Compare two `major.minor.patch` versions NUMERICALLY. Negative, zero, positive.
 *
 * NOT string comparison, and the difference is live at the versions this repo
 * actually ships. Lexically `"0.5.9" > "0.5.190"`, because '9' > '1' — so a
 * floor check written the obvious way decides a 0.5.9 node satisfies a 0.5.190
 * floor and a 0.5.191 client is below a 0.5.9 one. Three-digit patch numbers
 * make this the common case here, not an edge.
 *
 * The old equality check was immune to this because it never ORDERED anything.
 * Introducing a floor introduces ordering, and ordering is the whole trap.
 *
 * Missing components read as 0, so `0.5` and `0.5.0` compare equal. A component
 * that is not a number sinks to 0 rather than throwing: this drives a banner,
 * and a malformed version should not be able to crash the surface that reports
 * it.
 */
fun compareVersions(a: String, b: String): Int {
    fun parts(v: String): List<Int> =
        v.trim().removePrefix("v").takeWhile { it.isDigit() || it == '.' }
            .split('.').map { it.toIntOrNull() ?: 0 }
    val pa = parts(a)
    val pb = parts(b)
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val d = (pa.getOrNull(i) ?: 0) - (pb.getOrNull(i) ?: 0)
        if (d != 0) return if (d < 0) -1 else 1
    }
    return 0
}

/**
 * Whether the node and this client are INCOMPATIBLE — i.e. a non-blocking
 * "update recommended" banner should be shown.
 *
 * WAS EQUALITY, WHICH ONLY WORKED BECAUSE THE VERSIONS WERE LOCKED. While the
 * server pinned `ciris-client==<server version>` the two were always equal, the
 * comparison was always true, and the branch was never exercised. Widening to a
 * range turns that held-still assumption into a defect: a 0.5.192 node with a
 * 0.5.193 client is THE POINT of decoupling, and equality would greet its
 * operator with a permanent nag. Trading a release dance for a permanent nag is
 * the worse trade (CIRISClient#16).
 *
 * TWO DIRECTIONS, WHICH EQUALITY CONFLATED INTO ONE:
 *
 *   - is the NODE too old for this client?   [MIN_NODE_VERSION], held here,
 *     because a node that predates the whole idea of declaring a floor cannot
 *     tell us anything about itself.
 *   - is the CLIENT too old for this node?   [nodeMinClientVersion], declared
 *     BY THE NODE, because only the node knows which clients it supports. A
 *     client-held answer to this cannot ever learn that a newer node needs a
 *     newer client — it would call itself compatible and be wrong.
 *
 * Nothing declares [nodeMinClientVersion] today, so it is optional and absent
 * means "the node did not say", not "the node is happy". The floor this side
 * holds still applies, which keeps the real signal the nag exists for: a
 * genuinely incompatible pair still says so. Replacing equality with "never
 * complain" would have deleted that signal, and someone shipped a mismatched
 * pair once already.
 *
 * Never flags on an unknown or blank node version — that is "I could not ask",
 * which is not "you are broken".
 */
fun isVersionMismatch(
    nodeVersion: String?,
    clientVersion: String = CLIENT_VERSION,
    nodeMinClientVersion: String? = null,
    minNodeVersion: String = MIN_NODE_VERSION,
): Boolean {
    val node = nodeVersion?.trim()?.removePrefix("v")?.takeWhile { it.isDigit() || it == '.' }
    if (node.isNullOrBlank()) return false
    val client = clientVersion.trim().removePrefix("v").takeWhile { it.isDigit() || it == '.' }

    // The node's own claim about what it needs, when it makes one.
    val declared = nodeMinClientVersion?.trim()?.removePrefix("v")
        ?.takeWhile { it.isDigit() || it == '.' }
    if (!declared.isNullOrBlank() && compareVersions(client, declared) < 0) return true

    // And what this client needs of the node.
    return compareVersions(node, minNodeVersion) < 0
}
