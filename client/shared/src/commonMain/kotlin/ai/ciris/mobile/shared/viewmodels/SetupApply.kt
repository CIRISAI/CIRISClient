package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CapacityAnswer
import ai.ciris.mobile.shared.api.CAPACITY_STANCE_GRANTED
import ai.ciris.mobile.shared.api.CaptureWrite
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.SetupOptionsApi
import ai.ciris.mobile.shared.approvals.ClaimAnchorResult
import ai.ciris.mobile.shared.auth.AuthRouteGate
import ai.ciris.mobile.shared.auth.OwnerLinkAnswer
import ai.ciris.mobile.shared.auth.OwnerSigninRoute
import ai.ciris.mobile.shared.auth.authRouteGate
import ai.ciris.mobile.shared.auth.OwnerLinkRefusal
import ai.ciris.mobile.shared.models.NodeOwnership
import ai.ciris.mobile.shared.models.NodeOwnershipProbe
import ai.ciris.mobile.shared.models.OwnedNodeClaim
import ai.ciris.mobile.shared.models.SetupOptions
import ai.ciris.mobile.shared.models.SetupOptionsWrite
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.errorForLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private const val TAG = "SetupApply"

/**
 * **Apply: the one place first run writes to the node** (CSD-147, CIRISClient#384).
 *
 * The person's [SetupChanges] become acts here, in a fixed order, one outcome each:
 * identity (create or load) → claim → owner session → age → visibility → privacy options → scoring and
 * traces → the agent's setup → the base-link approval. On the add-a-device path [ApplyItem.JOIN] stands for
 * the identity and the claim. An item that does not apply to these answers is not in the list at all.
 */
enum class ApplyItem {
    /** `POST /v1/self/identity` (make, or read off a token), or `POST /v1/self/associate` (load from a folder). */
    IDENTITY,
    /** Add-a-device path: the request to the other device (sent now if it was not sent on step 1), its answer, the seat. */
    JOIN,
    /** `POST /v1/setup/claim-remote`, after the claim PIN file. */
    CLAIM,
    /** The owner's session: from the claim, else the password, else the held provider token. */
    OWNER_SESSION,
    /**
     * The sign-in chosen at setup, made to reach the owner (CIRISClient#436, CIRISServer#992): a provider's
     * `POST /v1/auth/oauth/link` (the held web sign-in, else the native ID token), or on the add-a-device path a
     * local account's `POST /v1/auth/owner/password`. Listed only when there is one to present ([signInToLink]);
     * leaves the list when the node does not serve it (an older node: today's behaviour, no line).
     */
    SIGN_IN_LINK,
    /** `POST /v1/self/age`. */
    AGE,
    /** `POST /v1/federation/announce`. Only when the person chose to be visible. */
    VISIBILITY,
    /** `POST /v1/setup/options`, plus what is kept on this device only (rough location, the device name). */
    PRIVACY,
    /** "Be scored": the capacity-analysis grant. */
    SCORING,
    /** "Share its traces": the node's `traces.capture` (agent builds). */
    TRACES,
    /** `POST /v1/setup/complete` on the agent. Agent builds only. */
    AGENT_SETUP,
    /** The owner's approval of the signed template's base link (CC 2.7.11). Agent builds; drawn only when there is one to approve. */
    ANCHOR,
}

/** How one item stands. Every refusal is kept by the node's reason id; a sentence is never kept. */
sealed interface ItemOutcome {
    /** Not started: waiting for the items before it, or blocked by one that did not succeed. */
    data object Waiting : ItemOutcome

    /** In flight. [note] names what it waits on (`waiting_for_other_device`, `owner_standing`), when anything. */
    data class Working(val note: String? = null) : ItemOutcome

    /** The node confirmed it. [reasonId] qualifies how (e.g. [SetupViewModel.ALIAS_HELD]: the key this home held was used). */
    data class Done(val reasonId: String? = null) : ItemOutcome

    /**
     * The node answered and said no. [reasonId] is its id (or the client's, for an outcome the client
     * determined, such as an owned node); [detailId] adds the fact that decided it (the held key's verdict,
     * the privacy field); [retryable] is false when another try cannot change the answer.
     */
    data class Refused(
        val reasonId: String?,
        val status: Int? = null,
        override val retryable: Boolean = true,
        val detailId: String? = null,
    ) : ItemOutcome

    /**
     * No answer, or not sent ([SetupViewModel.NO_OWNER_SESSION]). Whether it landed is not known unless
     * [reasonId] says it was never sent, that the node was read back and doesn't have it
     * ([SetupApplyRunner.DID_NOT_HAPPEN]), or, for the claim, how it ended ([SetupApplyRunner.CLAIM_DID_NOT_LAND], or
     * the reason a 5xx carried, CIRISClient#642). [retryable] is false where re-sending is unsafe (CIRISAgent#1193).
     */
    data class Failed(val reasonId: String? = null, override val retryable: Boolean = true) : ItemOutcome

    /** Not sent on purpose, and said: a node client has no agent traces to capture ([SetupApplyRunner.TRACES_NO_AGENT]). */
    data class Skipped(val reasonId: String) : ItemOutcome

    /** Settled: nothing more will happen to this item unless the person retries it. */
    val terminal: Boolean get() = this !is Waiting && this !is Working

    /** The person may press Try again on this item alone. */
    val retryable: Boolean get() = false
}

/** Where Apply stands as a whole. */
enum class ApplyPhase {
    NOT_STARTED,
    RUNNING,
    /** An item on the spine (identity, join or claim) did not succeed; the rest wait. Try it again, or finish without the claim. */
    STOPPED,
    /** The node already has an owner: leave for that owner's sign-in ([ApplyState.ownerSignIn] names which). */
    OWNER_SIGN_IN,
    /** Every item settled. The app reads [ApplyState.session] and decides where to go; nothing leaves on a timer. */
    FINISHED,
}

/** How the owner's session was obtained. */
enum class SessionSource { CLAIM, PASSWORD, PROVIDER, ADD_DEVICE }

/**
 * The one sentence Login shows after a setup that JOINED this device to an existing CIRIS ID and handed the app
 * no owner session (CIRISClient#408): the owner-session item's own line, else "sign in here with your key".
 * Null on every other path, and when a session was handed over.
 */
fun joinedWithoutSessionNotice(apply: ApplyState, session: OwnerSession?): String? {
    if (session != null || ApplyItem.JOIN !in apply.items) return null
    if (apply.outcome(ApplyItem.JOIN) !is ItemOutcome.Done) return null
    val why = when (val o = apply.outcome(ApplyItem.OWNER_SESSION)) {
        is ItemOutcome.Failed -> o.reasonId
        is ItemOutcome.Refused -> o.reasonId
        else -> null
    }
    return why?.takeIf { it.startsWith("mobile.add_device_") } ?: SetupApplyRunner.ADD_DEVICE_SIGN_IN_WITH_KEY
}

/** This device joined its person's others in this run, and they are signed in on it: calls ring here a minute later. */
fun joinedJustNow(apply: ApplyState, session: OwnerSession?): Boolean =
    session != null && ApplyItem.JOIN in apply.items && apply.outcome(ApplyItem.JOIN) is ItemOutcome.Done

/** The owner's session, handed to the app at the end. The token is never printed. */
class OwnerSession(val accessToken: String, val role: String?, val source: SessionSource) {
    override fun toString(): String = "OwnerSession(role=$role, source=$source)"
    override fun equals(other: Any?): Boolean =
        other is OwnerSession && other.accessToken == accessToken && other.role == role && other.source == source
    override fun hashCode(): Int = accessToken.hashCode() * 31 + source.hashCode()
}

/** What the identity item made or loaded. Public facts only. */
data class AppliedIdentity(
    val keyId: String? = null,
    val fedcode: String? = null,
    val hardwareLabel: String? = null,
    /** The key this home already held under the name asked for, when it was used (alias_held). */
    val heldAlias: String? = null,
)

data class ApplyState(
    val phase: ApplyPhase = ApplyPhase.NOT_STARTED,
    /** The items these answers have, in order. */
    val items: List<ApplyItem> = emptyList(),
    val outcomes: Map<ApplyItem, ItemOutcome> = emptyMap(),
    /** The owned-node outcome ([OwnedNodeClaim]) when the node turned out to have an owner already. */
    val ownerSignIn: String? = null,
    val identity: AppliedIdentity? = null,
    /** The claim's role and wa_id, on success. */
    val role: String? = null,
    val waId: String? = null,
    /** The band our own `POST /v1/self/age` sent, set only on its 200: what "you told us" draws from. */
    val ageRecordedBand: String? = null,
    /** The node's explained refusal of the privacy options (field, English fallback, relay counts). */
    val privacyRefusal: PrivacyRefusal? = null,
    /** The agent's completion in detail: the wait, its asks, the named refusal. */
    val completion: SetupCompleteOutcome = SetupCompleteOutcome(),
    /** The template the base-link line names and the full digest the approval sent. */
    val anchorTemplate: String? = null,
    val anchorDigest: String? = null,
    /** The owner session, once one was obtained. Handed to the app when [phase] is FINISHED. */
    val session: OwnerSession? = null,
    /** "Require sign-in every time", as it stands after the platform's rule, for the app to keep. */
    val requireSignInEveryTime: Boolean = false,
    /** The held web sign-in was presented once already (redeemed, or refused): it is one use, so the link presents the ID token. */
    val holdSpent: Boolean = false,
) {
    fun outcome(item: ApplyItem): ItemOutcome = outcomes[item] ?: ItemOutcome.Waiting

    /**
     * The name chosen is the name of a key this device holds and a claim would not sign with (`aliasHeld`): trying again
     * gives the same answer, another name does not. The node has made and claimed nothing, so the way back is open.
     */
    val nameTaken: Boolean
        get() = identityRefused && (outcome(ApplyItem.IDENTITY) as? ItemOutcome.Refused)?.reasonId == SetupViewModel.ALIAS_HELD

    /** The CIRIS ID was refused, whatever the reason: nothing was made or claimed here, so Back leads to its name (CSD-147 `review_back`). */
    val identityRefused: Boolean
        get() = phase == ApplyPhase.STOPPED && outcome(ApplyItem.IDENTITY) is ItemOutcome.Refused

    /** The request to the other device ended and this device didn't join: nothing was written here before it, so Back leads to its code. */
    val joinEnded: Boolean
        get() = phase == ApplyPhase.STOPPED && outcome(ApplyItem.JOIN).let { it.terminal && it !is ItemOutcome.Done }

    /** The claim (or the join) landed: the node is the person's. */
    val claimed: Boolean
        get() = outcome(ApplyItem.CLAIM) is ItemOutcome.Done || outcome(ApplyItem.JOIN) is ItemOutcome.Done
}

/** The place this device keeps itself: the typed one, where no AI assistant is there to be given a picked one. */
fun placeKeptHere(build: SetupBuild, changes: SetupChanges): String? =
    changes.place.text.trim().takeIf { !build.hasAgent && it.isNotEmpty() }

/** The items [changes] produce on this build. [privacyOptions] is the node's options as read (null = nothing to send). */
fun applyItems(build: SetupBuild, changes: SetupChanges, privacyOptions: SetupOptions?): List<ApplyItem> = buildList {
    val joining = changes.path == IdentityPath.EXISTING
    // Under 18 on the new-ID path is refused on step 1 (CIRISClient#357): Apply has nothing to run for it.
    if (changes.refusedAsMinor) return@buildList
    // The owner sets up the assistant alone: no CIRIS ID, no claim, no sign-in, nothing about the person.
    if (changes.path == IdentityPath.OWNER) {
        if (changes.traces.scored) add(ApplyItem.SCORING)
        if (changes.traces.share == true) add(ApplyItem.TRACES)
        add(ApplyItem.AGENT_SETUP)
        return@buildList
    }
    if (joining) add(ApplyItem.JOIN) else { add(ApplyItem.IDENTITY); add(ApplyItem.CLAIM) }
    add(ApplyItem.OWNER_SESSION)
    if (signInToLink(changes) != null) add(ApplyItem.SIGN_IN_LINK)
    if (!joining && changes.age == AgeAnswer.ADULT) add(ApplyItem.AGE)
    if (changes.visibility == Visibility.VISIBLE) add(ApplyItem.VISIBILITY)
    if (changes.privacyBody(privacyOptions, adult = !joining && changes.age == AgeAnswer.ADULT) != null ||
        changes.privacy.localCommunity != LocalCommunityIntent.UNANSWERED || changes.deviceName.isNotBlank() ||
        placeKeptHere(build, changes) != null
    ) add(ApplyItem.PRIVACY)
    // Without an assistant there is one key here, and a key never scores itself: the device refuses every grant (`consent.single_key_node`).
    if (changes.traces.scored && build.hasAgent) add(ApplyItem.SCORING)
    if (changes.traces.share == true) add(ApplyItem.TRACES)
    if (build.hasAgent) { add(ApplyItem.AGENT_SETUP); add(ApplyItem.ANCHOR) }
}

/**
 * The sign-in [ApplyItem.SIGN_IN_LINK] makes reach the owner, or null when there is none to present: a provider
 * sign-in that holds a hold or an ID token (both paths: the claim stamps the pair only when it knows the
 * subject, and a join stamps nothing), or a local account on the add-a-device path (a new ID's claim already
 * carries the password).
 */
fun signInToLink(changes: SetupChanges): SignInChoice? = when (val c = changes.signIn) {
    is SignInChoice.Provider -> c.takeIf { it.hold != null || !it.idToken.isNullOrBlank() }
    is SignInChoice.Local -> c.takeIf { changes.path == IdentityPath.EXISTING && it.password.isNotBlank() }
    else -> null
}

/** What the runner needs from its host: the change set, the reads already made, and the add-a-device flow. */
interface ApplyHost {
    val build: SetupBuild
    val changes: SetupChanges
    val privacyOptions: SetupOptions?
    val optionsApi: SetupOptionsApi?
    val addDevice: AddDeviceFlow
    fun apply(): ApplyState
    fun updateApply(f: (ApplyState) -> ApplyState)
    /** What is kept on this device only (device name, rough-location answer, the name this ID is shown by). */
    suspend fun keepOnDevice(keyId: String?)
    /** The agent's setup request, built from the change set ([completeSetupRequest]). */
    fun setupRequest(): ai.ciris.mobile.shared.models.CompleteSetupRequest
    /**
     * The agent's setup landed. THE RUN-WITHOUT-AI HAND-OFF HAPPENS HERE (CIRISClient#434): the agent writes
     * `CIRIS_RUN_WITHOUT_AI`, stops :8080 and the node serves :4243 the moment setup completes, not when Apply
     * finishes. The host re-reads which backend serves now, so the waits follow the node while the items after
     * this one (the base-link anchor's look) are still running. Best effort: a failure here is logged, never an
     * outcome line.
     */
    suspend fun agentSetupLanded() {}
}

/**
 * Runs the items in order. Each item is run when it is [ItemOutcome.Waiting] and what it depends on succeeded;
 * an item already settled is never run again unless [retry] reset it, so a retry redoes one item and what was
 * waiting behind it, nothing that already landed.
 */
class SetupApplyRunner(
    private val node: SetupNode,
    private val host: ApplyHost,
    /** The most one item may take before it ends as no answer (the claim's "did not settle in time"). */
    private val itemTimeoutMs: Long = 90_000,
    private val ownerStandingAskMs: Long = 2_000,
    private val ownerStandingMaxAskMs: Long = 30_000,
    private val ownerStandingWindowMs: Long = 5 * 60_000,
) {
    private var claimPin: suspend () -> String? = { null }
    private var nodeCodeSource: suspend () -> String? = { null }

    private fun set(item: ApplyItem, outcome: ItemOutcome) {
        host.updateApply { it.copy(outcomes = it.outcomes + (item to outcome)) }
    }

    private fun outcome(item: ApplyItem) = host.apply().outcome(item)

    private fun present(item: ApplyItem) = item in host.apply().items

    /** Start Apply from the change set: fixes the item list, then runs. */
    suspend fun start(claimPin: suspend () -> String?, nodeCode: suspend () -> String?) {
        // Refused on step 1 (CIRISClient#357). The view model never gets here for it; this is the runner's own
        // check, so no caller can start a run for a person first run does not go on for. Apply stays not started.
        if (host.changes.refusedAsMinor) {
            PlatformLogger.w(TAG, "[ORDER] apply not started: first run is refused for this answer")
            return
        }
        this.claimPin = claimPin
        this.nodeCodeSource = nodeCode
        val items = applyItems(host.build, host.changes, host.privacyOptions)
        host.updateApply {
            ApplyState(
                phase = ApplyPhase.RUNNING,
                items = items,
                outcomes = items.associateWith { ItemOutcome.Waiting },
                requireSignInEveryTime = requireSignInEffective(host.build, host.changes),
            )
        }
        run()
    }

    /**
     * Try [item] again: it and every item that waited behind it (or was not sent for want of an owner
     * session) go back to waiting; everything that landed stays. Returns false when [item] may not be retried.
     */
    suspend fun retry(item: ApplyItem): Boolean {
        val o = outcome(item)
        if (!o.retryable) return false
        host.updateApply { s ->
            val reset = s.outcomes.mapValues { (k, v) ->
                when {
                    k == item -> ItemOutcome.Waiting
                    item == ApplyItem.OWNER_SESSION && v == NOT_SENT -> ItemOutcome.Waiting
                    else -> v
                }
            }
            s.copy(outcomes = reset, phase = ApplyPhase.RUNNING, ownerSignIn = null)
        }
        run()
        return true
    }

    /**
     * Finish without the claim, by choice, after the claim did not land (CSD-147 finish_unclaimed): on an agent
     * build the agent's setup alone is sent; nothing else is.
     */
    suspend fun finishWithoutClaim() {
        host.updateApply { s ->
            s.copy(
                phase = ApplyPhase.RUNNING,
                // The items that needed the claim are dropped: they were never sent and now never will be.
                items = s.items.filter { it == ApplyItem.IDENTITY || it == ApplyItem.CLAIM || it == ApplyItem.JOIN || it == ApplyItem.AGENT_SETUP },
            )
        }
        if (present(ApplyItem.AGENT_SETUP) && outcome(ApplyItem.AGENT_SETUP) == ItemOutcome.Waiting) runAgentSetup()
        settlePhase(force = true)
    }

    /** Run every item that can run, in order. */
    suspend fun run() {
        host.updateApply { it.copy(phase = ApplyPhase.RUNNING) }
        try {
            for (item in host.apply().items) {
                if (host.apply().ownerSignIn != null) break
                if (outcome(item) != ItemOutcome.Waiting) continue
                when (gate(item)) {
                    Gate.RUN -> runItem(item)
                    Gate.NO_SESSION -> set(item, NOT_SENT)
                    Gate.DROP -> host.updateApply { s -> s.copy(items = s.items - item, outcomes = s.outcomes - item) }
                    Gate.BLOCKED -> Unit
                }
            }
        } finally {
            settlePhase()
        }
    }

    /** DROP: the item can no longer run and leaves the list (its line goes), as the base link does when there is none to approve. */
    private enum class Gate { RUN, BLOCKED, NO_SESSION, DROP }

    private fun gate(item: ApplyItem): Gate {
        val s = host.apply()
        // The owner's own session is open: nothing here waits for a claim or a sign-in.
        if (host.changes.path == IdentityPath.OWNER) {
            return if (s.items.takeWhile { it != item }.all { s.outcome(it).terminal }) Gate.RUN else Gate.BLOCKED
        }
        val spineDone = s.outcome(ApplyItem.CLAIM) is ItemOutcome.Done || s.outcome(ApplyItem.JOIN) is ItemOutcome.Done
        val sessionDone = s.outcome(ApplyItem.OWNER_SESSION) is ItemOutcome.Done
        return when (item) {
            ApplyItem.IDENTITY, ApplyItem.JOIN -> Gate.RUN
            ApplyItem.CLAIM ->
                if (!present(ApplyItem.IDENTITY) || s.outcome(ApplyItem.IDENTITY) is ItemOutcome.Done) Gate.RUN else Gate.BLOCKED
            ApplyItem.OWNER_SESSION -> if (spineDone) Gate.RUN else Gate.BLOCKED
            ApplyItem.SIGN_IN_LINK, ApplyItem.AGE, ApplyItem.VISIBILITY, ApplyItem.PRIVACY, ApplyItem.SCORING, ApplyItem.TRACES -> when {
                !spineDone -> Gate.BLOCKED
                !s.outcome(ApplyItem.OWNER_SESSION).terminal -> Gate.BLOCKED
                !sessionDone -> Gate.NO_SESSION
                else -> Gate.RUN
            }
            ApplyItem.AGENT_SETUP -> {
                val claimSettled = s.outcome(ApplyItem.CLAIM).let { it is ItemOutcome.Done } ||
                    s.outcome(ApplyItem.JOIN) is ItemOutcome.Done
                // Everything before it has settled (the capture before the completion, CIRISClient#366).
                val before = s.items.takeWhile { it != ApplyItem.AGENT_SETUP }
                when {
                    !claimSettled || !before.all { s.outcome(it).terminal } -> Gate.BLOCKED
                    // Joined to a CIRIS ID recorded as under 18: nothing more is set up here for it (CC 3.2, CIRISClient#684).
                    (s.outcome(ApplyItem.OWNER_SESSION) as? ItemOutcome.Refused)?.reasonId == ADD_DEVICE_ADULT_REQUIRED -> Gate.NO_SESSION
                    else -> Gate.RUN
                }
            }
            ApplyItem.ANCHOR -> {
                val agent = s.outcome(ApplyItem.AGENT_SETUP)
                val session = s.outcome(ApplyItem.OWNER_SESSION)
                when {
                    agent is ItemOutcome.Done && sessionDone -> Gate.RUN
                    // The assistant's setup or the owner session ended without landing: the approval cannot be sent, and an
                    // item left waiting would keep Apply from finishing with nothing to press (CSD-147 drop_anchor). The
                    // deferral stays the Wise Authority card's.
                    agent.terminal || (present(ApplyItem.OWNER_SESSION) && session.terminal && !sessionDone) -> Gate.DROP
                    else -> Gate.BLOCKED
                }
            }
        }
    }

    private fun settlePhase(force: Boolean = false) {
        host.updateApply { s ->
            val phase = when {
                s.ownerSignIn != null -> ApplyPhase.OWNER_SIGN_IN
                s.items.all { s.outcome(it).terminal } -> ApplyPhase.FINISHED
                // Finished without the claim, by choice: the spine is settled and what needed it was dropped.
                force && s.items.none { s.outcome(it) is ItemOutcome.Working } &&
                    s.items.filter { it != ApplyItem.IDENTITY && it != ApplyItem.CLAIM && it != ApplyItem.JOIN }.all { s.outcome(it).terminal } ->
                    ApplyPhase.FINISHED
                else -> ApplyPhase.STOPPED
            }
            s.copy(phase = phase)
        }
    }

    private suspend fun runItem(item: ApplyItem) {
        set(item, ItemOutcome.Working())
        when (item) {
            ApplyItem.JOIN -> return runJoin()
            // Tried again: a join's session comes from its pickup, and waits on its own bounds.
            ApplyItem.OWNER_SESSION -> if (present(ApplyItem.JOIN)) return collectJoinSession()
            ApplyItem.AGENT_SETUP -> return runAgentSetup()
            ApplyItem.ANCHOR -> return runAnchor()
            else -> Unit
        }
        val settled = withTimeoutOrNull(itemTimeoutMs) {
            when (item) {
                ApplyItem.IDENTITY -> runIdentity()
                ApplyItem.CLAIM -> runClaim()
                ApplyItem.OWNER_SESSION -> runOwnerSession()
                ApplyItem.SIGN_IN_LINK -> runLink()
                ApplyItem.AGE -> runAge()
                ApplyItem.VISIBILITY -> runVisibility()
                ApplyItem.PRIVACY -> runPrivacy()
                ApplyItem.SCORING -> runScoring()
                ApplyItem.TRACES -> runTraces()
                else -> Unit
            }
            true
        }
        if (settled == null) {
            PlatformLogger.w(TAG, "[ORDER] $item did not settle in ${itemTimeoutMs}ms")
            when {
                // The device has the claim and is still looking into it: that, and not "no answer", is what is known.
                outcome(item) == ItemOutcome.Working(CLAIM_WAITS) -> set(item, ItemOutcome.Refused(CLAIM_WAITS))
                // No answer in time is no answer: who owns the device is asked before anything is said.
                item == ApplyItem.CLAIM -> claimNotKnown(null)
                item == ApplyItem.IDENTITY -> identityFailed(ItemOutcome.Failed(SetupViewModel.STEP_TIMED_OUT))
                else -> set(item, ItemOutcome.Failed(SetupViewModel.STEP_TIMED_OUT, retryable = item != ApplyItem.SCORING && item != ApplyItem.TRACES))
            }
        }
    }

    // ── Identity ───────────────────────────────────────────────────────────────────────────────

    private suspend fun runIdentity() {
        val c = host.changes
        val hw = c.effectiveHardware
        try {
            val importDir = hw.importDir?.trim()?.takeIf { it.isNotEmpty() }
            val linkKey = hw.linkExistingKey.trim().takeIf { it.isNotEmpty() }
            when {
                importDir != null -> {
                    PlatformLogger.i(TAG, "[ORDER] identity import begin (from a keyset folder)")
                    val res = node.importIdentity(importDir)
                    host.updateApply { it.copy(identity = AppliedIdentity(keyId = res.associatedKeyId)) }
                    set(ApplyItem.IDENTITY, ItemOutcome.Done(IDENTITY_LOADED))
                }
                linkKey != null -> {
                    // Read the existing key off the token and re-derive its id: no keygen.
                    PlatformLogger.i(TAG, "[ORDER] identity link begin (an existing key on a token)")
                    val res = node.mintIdentity(label = linkKey, backend = "pkcs11", provision = false)
                    host.updateApply { it.copy(identity = AppliedIdentity(res.keyId, res.fedcode, res.hardwareLabel)) }
                    set(ApplyItem.IDENTITY, ItemOutcome.Done(IDENTITY_LINKED))
                }
                else -> {
                    PlatformLogger.i(TAG, "[ORDER] fedid_mint begin (session=setup url=${ai.ciris.mobile.shared.api.CIRISApiClient.LOCAL_NODE_URL})")
                    val label = c.name.trim().ifBlank { null }
                    val minted = node.mintIdentity(label = label, backend = c.mintBackend, provision = null)
                    host.updateApply { it.copy(identity = AppliedIdentity(minted.keyId, minted.fedcode, minted.hardwareLabel)) }
                    PlatformLogger.i(TAG, "[ORDER] fedid_minted key_id=${minted.keyId}")
                    set(ApplyItem.IDENTITY, ItemOutcome.Done())
                }
            }
            host.keepOnDevice(host.apply().identity?.keyId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: NodeRefusal) {
            if (e.reasonId == SetupViewModel.ALIAS_HELD) return aliasHeld(e)
            identityFailed(outcomeOf(e))
        } catch (e: Exception) {
            identityFailed(ItemOutcome.Failed())
        }
    }

    /**
     * 409 `self_identity.alias_held`: this home already holds a key under that name. The claim signs with the
     * home's ACTIVE key, so it goes on only when the refusal's `held` member names the active key of the kind
     * the person chose; anything else ends the attempt with the fact that did not match.
     */
    private suspend fun aliasHeld(e: NodeRefusal) {
        val held = heldKeyOf(e.body)
        val verdict = heldKeyVerdict(held, host.changes.mintBackend)
        if (verdict != null || held == null) {
            PlatformLogger.w(TAG, "[ORDER] fedid_mint: alias_held and the held key is not the one chosen ($verdict); no claim")
            set(ApplyItem.IDENTITY, ItemOutcome.Refused(SetupViewModel.ALIAS_HELD, e.statusCode, retryable = true, detailId = verdict ?: HELD_UNVERIFIED))
            return
        }
        PlatformLogger.i(TAG, "[ORDER] fedid_mint: this home already holds the chosen key (alias_held); claiming with it")
        host.updateApply { it.copy(identity = AppliedIdentity(keyId = held.keyId, heldAlias = held.alias)) }
        set(ApplyItem.IDENTITY, ItemOutcome.Done(SetupViewModel.ALIAS_HELD))
        // As for a key made now: without it a second Start over had no name to take along.
        host.keepOnDevice(held.keyId)
    }

    /** An identity that could not be made: an OWNED node turns the mint away, which is named, not an ID failure. */
    private suspend fun identityFailed(outcome: ItemOutcome) {
        if (settleOnOwnedNode(ApplyItem.IDENTITY)) return
        set(ApplyItem.IDENTITY, outcome)
    }

    /**
     * Ask whether the node already has an owner. When it has (or cannot say: too old), the item ends on that
     * named outcome and Apply leaves for the owner's sign-in. False, touching nothing, for a fresh node or no answer.
     */
    private suspend fun settleOnOwnedNode(item: ApplyItem): Boolean {
        val probe = probe()
        val outcome = OwnedNodeClaim.outcomeFor(probe) ?: return false
        PlatformLogger.w(TAG, "[ORDER] $item settled on an owned node ($outcome; probe=$probe)")
        // Without an owner to sign in as (too old to say), another try is the way on, and its sentence says so.
        set(item, ItemOutcome.Refused(outcome, retryable = !OwnedNodeClaim.needsOwnerSignIn(outcome)))
        if (OwnedNodeClaim.needsOwnerSignIn(outcome)) host.updateApply { it.copy(ownerSignIn = outcome) }
        return true
    }

    private suspend fun probe(): NodeOwnershipProbe = try {
        withTimeoutOrNull(itemTimeoutMs) { node.ownerProbe() } ?: NodeOwnershipProbe.Unknown("no answer in ${itemTimeoutMs}ms")
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        NodeOwnershipProbe.Unknown(errorForLog(e))
    }

    // ── Claim ──────────────────────────────────────────────────────────────────────────────────

    private suspend fun runClaim() {
        val c = host.changes
        val pin = try { claimPin() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        if (pin.isNullOrBlank()) {
            // The node consumes the PIN on its first claim and an upgraded node never armed one: ask why.
            if (settleOnOwnedNode(ApplyItem.CLAIM)) return
            PlatformLogger.w(TAG, "[ORDER] claim_settled claimed=false (${ai.ciris.mobile.shared.platform.ClaimPinFile.PIN_FILE_ABSENT})")
            set(ApplyItem.CLAIM, ItemOutcome.Failed(ai.ciris.mobile.shared.platform.ClaimPinFile.PIN_FILE_ABSENT, retryable = true))
            return
        }
        val local = c.signIn as? SignInChoice.Local
        val provider = c.signIn as? SignInChoice.Provider
        // The claim that finishes a held one is on its way: the node reads an owner already, and has none to sign in as yet.
        var finishing = false
        try {
            val code = nodeCodeSource()?.takeIf { it.isNotBlank() } ?: node.nodeCode()
            suspend fun send() = node.claim(
                nodeCode = code,
                claimPin = pin.trim(),
                cohortScope = "self",
                ownerUsername = local?.username?.trim()?.ifBlank { null },
                ownerPassword = local?.password?.ifBlank { null },
                // A provider owner has no password: the node stamps this pair on the owner's record, so signing in
                // with Apple or Google is the owner's way in (CIRISServer#384).
                ownerOauthProvider = provider?.provider,
                ownerOauthSubject = provider?.subject,
            )
            val resp = try {
                send()
            } catch (e: NodeRefusal) {
                val wait = claimWaitOf(e) ?: throw e
                PlatformLogger.i(TAG, "[ORDER] claim held by the node ($wait): asking who owns it")
                set(ApplyItem.CLAIM, ItemOutcome.Working(CLAIM_WAITS))
                // Not sent again while it is held: each claim signs one more owner binding that never goes away. Once the
                // node reads this person as its owner, the same claim finishes the first run and writes nothing (CIRISServer#1043).
                if (!ownerReadWhileHeld()) return set(ApplyItem.CLAIM, ItemOutcome.Refused(CLAIM_WAITS, e.statusCode))
                finishing = true
                send()
            }
            if (resp.role == null) {
                PlatformLogger.w(TAG, "[ORDER] claim_rejected (no role in the answer)")
                set(ApplyItem.CLAIM, ItemOutcome.Refused(CLAIM_NOT_CONFIRMED, retryable = true))
                return
            }
            PlatformLogger.i(TAG, "[ORDER] claim_accepted role=${resp.role}")
            host.updateApply { s ->
                s.copy(
                    role = resp.role,
                    waId = resp.waId,
                    identity = if (s.identity?.keyId == null && resp.identityKeyId != null) (s.identity ?: AppliedIdentity()).copy(keyId = resp.identityKeyId) else s.identity,
                    session = resp.accessToken?.takeIf { it.isNotBlank() }?.let { OwnerSession(it, resp.role, SessionSource.CLAIM) },
                )
            }
            set(ApplyItem.CLAIM, ItemOutcome.Done())
        } catch (e: CancellationException) {
            throw e
        } catch (e: NodeRefusal) {
            when {
                claimWaitOf(e) != null -> set(ApplyItem.CLAIM, ItemOutcome.Refused(CLAIM_WAITS, e.statusCode))
                // A 5xx with no reason is not a refusal: the claim may have landed (CIRISClient#642).
                e.statusCode >= 500 && e.reasonId == null -> if (finishing) finishNotKnown() else claimNotKnown(e.statusCode)
                else -> claimRefused(e)
            }
        } catch (e: Exception) {
            if (finishing) finishNotKnown() else claimNotKnown(null)
        }
    }

    /**
     * The claim that finishes a held one got no answer. Who owns the node is no news here: it read this owner before that
     * claim was sent. Whether its last step was done is, and the node says it: with its first run over there is an owner to
     * sign in as. The same claim again writes nothing more, so the person may try it.
     */
    private suspend fun finishNotKnown() {
        val open = try { node.nodeFirstRunOpen() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        PlatformLogger.i(TAG, "[ORDER] the claim that finishes a held one got no answer: first run open = $open")
        when (open) {
            false -> claimNotKnown(null)
            true -> set(ApplyItem.CLAIM, ItemOutcome.Refused(CLAIM_WAITS, retryable = true))
            null -> set(ApplyItem.CLAIM, ItemOutcome.Failed(SetupViewModel.CLAIM_NOT_KNOWN, retryable = true))
        }
    }

    /**
     * Does the node read an owner now? Asked while it holds this claim: 2 s apart, doubling to 30 s, for at most a minute
     * (the cadence of [ownerSurfaceAfterJoin]). Another person's claim is told apart by the answer to ours.
     */
    private suspend fun ownerReadWhileHeld(): Boolean {
        var waited = 0L
        var gap = ownerStandingAskMs
        val window = ownerStandingWindowMs.coerceAtMost(JOIN_OWNER_WINDOW_MS)
        while (true) {
            if ((probe() as? NodeOwnershipProbe.Known)?.state == NodeOwnership.CLAIMED) return true
            if (waited >= window) return false
            delay(gap)
            waited += gap
            gap = (gap * 2).coerceAtMost(ownerStandingMaxAskMs)
        }
    }

    /**
     * The node answered the claim with a refusal: a 4xx, or a 5xx that gave its reason (CIRISClient#642). Who owns the
     * node is asked before anything is said, as after no answer: a node that has an owner (this claim landed all the same, or somebody claimed it
     * before) ends on the owner's sign-in. With no owner found, and when that question gets no answer, the refusal
     * is what is known, so the line says it: never "no answer", never "not known".
     */
    private suspend fun claimRefused(refusal: NodeRefusal) {
        val id = refusal.reasonId
        val probe = probe()
        PlatformLogger.w(TAG, "[ORDER] claim_settled claimed=false (refused reason=${id ?: "<none>"} status=${refusal.statusCode}; owner re-read = $probe)")
        val owned = OwnedNodeClaim.outcomeFor(probe)
        when {
            OwnedNodeClaim.needsOwnerSignIn(owned) -> claimOwned(owned)
            // A 5xx: the node tried and failed, and another try may pass.
            refusal.statusCode >= 500 && id != null -> set(ApplyItem.CLAIM, ItemOutcome.Failed(id, retryable = true))
            // Kept by the node's id. A spent or wrong PIN, an owned node, or another node's code is refused again
            // every time, so it offers no Try again (CSD-147 claim-retry-by-message, now by id).
            else -> set(
                ApplyItem.CLAIM,
                ItemOutcome.Refused(id ?: "http.${refusal.statusCode}", refusal.statusCode, retryable = id !in CLAIM_FINAL_REFUSALS),
            )
        }
    }

    /**
     * The claim got no answer, or a 5xx with no reason ([status]): it may have landed. Ask who
     * owns the node: an owner is the owned-node outcome (no Retry); no owner means it did not land (Retry); no answer stays "not known" (no Retry).
     */
    private suspend fun claimNotKnown(status: Int?) {
        set(ApplyItem.CLAIM, ItemOutcome.Working(SetupViewModel.CLAIM_NOT_KNOWN))
        val probe = probe()
        PlatformLogger.i(TAG, "[ORDER] claim ${status?.let { "answered $it with no reason" } ?: "no answer"}: owner re-read = $probe")
        val owned = OwnedNodeClaim.outcomeFor(probe)
        when {
            owned != null -> claimOwned(owned)
            probe is NodeOwnershipProbe.Known -> set(ApplyItem.CLAIM, ItemOutcome.Failed(CLAIM_DID_NOT_LAND, retryable = true))
            else -> set(ApplyItem.CLAIM, ItemOutcome.Failed(SetupViewModel.CLAIM_NOT_KNOWN, retryable = false))
        }
    }

    /** The owner read settled the claim: the owned-node outcome, and the owner's sign-in where there is an owner. */
    private fun claimOwned(owned: String?) {
        set(ApplyItem.CLAIM, ItemOutcome.Refused(owned, retryable = !OwnedNodeClaim.needsOwnerSignIn(owned)))
        if (OwnedNodeClaim.needsOwnerSignIn(owned)) host.updateApply { it.copy(ownerSignIn = owned) }
    }

    // ── Owner session ──────────────────────────────────────────────────────────────────────────

    private suspend fun runOwnerSession() {
        val s = host.apply()
        // A held browser sign-in (CIRISServer#980) is redeemed here, at Apply, whether or not the claim brought a
        // session: this is where the node first makes anything of it, and it is one-use, so it is not left lying.
        (host.changes.signIn as? SignInChoice.Provider)?.let { p -> p.hold?.let { return redeemHold(p, it, s.session) } }
        s.session?.let { session ->
            node.useSession(session.accessToken)
            PlatformLogger.i(TAG, "[ORDER] owner_login ok (session from ${session.source}, no re-auth)")
            set(ApplyItem.OWNER_SESSION, ItemOutcome.Done(session.source.name.lowercase()))
            return
        }
        val c = host.changes
        try {
            when (val signIn = c.signIn) {
                is SignInChoice.Local -> {
                    val user = s.waId?.takeIf { it.isNotBlank() } ?: signIn.username.trim()
                    if (signIn.password.isBlank() || user.isBlank()) return set(ApplyItem.OWNER_SESSION, ItemOutcome.Failed(SetupViewModel.NO_OWNER_SESSION, retryable = false))
                    val token = readBackSession { node.loginOwner(user, signIn.password) }
                    sessionTaken(OwnerSession(token, s.role, SessionSource.PASSWORD))
                }
                is SignInChoice.Provider -> {
                    // The claim returned no session (an older node): exchange the held token now. A token held past
                    // its lifetime (Apple's is short) is refused by the node; the person then signs in again.
                    val idToken = signIn.idToken?.takeIf { it.isNotBlank() }
                        ?: return set(ApplyItem.OWNER_SESSION, ItemOutcome.Failed(SetupViewModel.NO_OWNER_SESSION, retryable = false))
                    val token = readBackSession { node.exchangeProviderToken(idToken, signIn.subject, signIn.provider) }
                    sessionTaken(OwnerSession(token, s.role, SessionSource.PROVIDER))
                }
                else -> set(ApplyItem.OWNER_SESSION, ItemOutcome.Failed(SetupViewModel.NO_OWNER_SESSION, retryable = false))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[ORDER] owner_login FAILED: ${e::class.simpleName}")
            set(ApplyItem.OWNER_SESSION, outcomeOf(e))
        }
    }

    /**
     * A sign-in that got no answer is asked once more before the answers behind it are marked not sent: they all wait on
     * it, and a second one costs nothing. An answer, a refusal too, is final at once.
     */
    private suspend fun readBackSession(signIn: suspend () -> String): String = try {
        signIn()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (outcomeOf(e) !is ItemOutcome.Failed) throw e
        PlatformLogger.i(TAG, "[ORDER] owner_login got no answer (${e::class.simpleName}); asking once more")
        delay(ownerStandingAskMs)
        signIn()
    }

    /**
     * `POST /v1/auth/native/{provider}` `{"hold": …}`. Its session is the owner's (the claim stamped this provider
     * pair on the owner's record). Refused by its reason id (`auth.oauth.hold_*`): the person signs in again. When
     * the claim already brought a session, that one stands and the refusal is only logged: the node is claimed.
     */
    private suspend fun redeemHold(p: SignInChoice.Provider, hold: HeldSignIn, claimSession: OwnerSession?) {
        val role = host.apply().role
        // One use, whatever comes back: the link after this presents the ID token instead.
        host.updateApply { it.copy(holdSpent = true) }
        try {
            // With the claim's own session in hand nothing waits on this one, so it is asked once.
            val token = if (claimSession != null) node.redeemHold(p.provider, hold.value) else readBackSession { node.redeemHold(p.provider, hold.value) }
            PlatformLogger.i(TAG, "[ORDER] held sign-in redeemed (provider=${p.provider})")
            sessionTaken(OwnerSession(token, role, SessionSource.PROVIDER))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val o = outcomeOf(e)
            PlatformLogger.w(TAG, "[ORDER] held sign-in not redeemed: $o")
            if (claimSession != null) {
                node.useSession(claimSession.accessToken)
                set(ApplyItem.OWNER_SESSION, ItemOutcome.Done(claimSession.source.name.lowercase()))
                return
            }
            // A refused hold cannot be redeemed again (spent, lapsed, or another provider's): no Try again.
            set(ApplyItem.OWNER_SESSION, if (o is ItemOutcome.Refused) o.copy(retryable = false) else o)
        }
    }

    private fun sessionTaken(session: OwnerSession) {
        node.useSession(session.accessToken)
        host.updateApply { it.copy(session = session) }
        PlatformLogger.i(TAG, "[ORDER] owner_login ok (session now=owner via ${session.source})")
        set(ApplyItem.OWNER_SESSION, ItemOutcome.Done(session.source.name.lowercase()))
    }

    // ── The sign-in, linked to the owner (CIRISClient#436) ───────────────────────────────────────────

    private fun dropItem(item: ApplyItem, why: String) {
        PlatformLogger.i(TAG, "[ORDER] $item leaves the list: $why")
        host.updateApply { s -> s.copy(items = s.items - item, outcomes = s.outcomes - item) }
    }

    /**
     * Right after the owner session: the provider sign-in is linked (the hold while it lives, at the join; else the
     * ID token, also when the node says the hold lapsed or was used), or the local account's password is set.
     * Every refusal is kept by its id and is final for what was presented; no answer may be tried again; an older
     * node (404) takes the line away, so the person sees what they saw before this route existed.
     */
    private suspend fun runLink() {
        val s = host.apply()
        val session = s.session?.accessToken ?: return set(ApplyItem.SIGN_IN_LINK, NOT_SENT)
        // The capability gate: `signin-state` `owner_signin` (CIRISServer#992). An older node has no such key, and
        // a node that says false does not serve this caller: the line goes and setup ends as it did before.
        val route = if (host.changes.signIn is SignInChoice.Local) OwnerSigninRoute.OWNER_PASSWORD else OwnerSigninRoute.LINK
        val state = try { node.signinState() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        if (authRouteGate(state, route) == AuthRouteGate.NOT_OFFERED) {
            return dropItem(ApplyItem.SIGN_IN_LINK, "not offered (signin-state owner_signin: ${state?.ownerSignin})")
        }
        val answer: OwnerLinkAnswer = try {
            when (val c = signInToLink(host.changes)) {
                is SignInChoice.Provider -> {
                    val hold = c.hold?.value?.takeIf { !s.holdSpent }
                    val idToken = c.idToken?.takeIf { it.isNotBlank() }
                    if (hold == null && idToken == null) return dropItem(ApplyItem.SIGN_IN_LINK, "nothing left to present (the hold was used)")
                    if (hold != null) host.updateApply { it.copy(holdSpent = true) }
                    val first = node.linkSignIn(session, c.provider, hold, if (hold == null) idToken else null)
                    val gone = first is OwnerLinkAnswer.Refused && first.reasonId in HOLD_GONE
                    if (hold != null && gone && idToken != null) {
                        PlatformLogger.i(TAG, "[ORDER] sign-in link: the hold is gone; presenting the ID token")
                        node.linkSignIn(session, c.provider, null, idToken)
                    } else first
                }
                is SignInChoice.Local -> node.setOwnerPassword(session, c.password, c.username.trim().ifBlank { null })
                else -> return dropItem(ApplyItem.SIGN_IN_LINK, "no sign-in to link")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[ORDER] sign-in link: no answer (${e::class.simpleName})")
            OwnerLinkAnswer.Unanswered
        }
        PlatformLogger.i(TAG, "[ORDER] sign-in link $answer")
        when (answer) {
            is OwnerLinkAnswer.Linked ->
                set(ApplyItem.SIGN_IN_LINK, ItemOutcome.Done(if (host.changes.signIn is SignInChoice.Local) LINK_PASSWORD_SET else LINK_LINKED))
            is OwnerLinkAnswer.Refused ->
                set(ApplyItem.SIGN_IN_LINK, ItemOutcome.Refused(answer.reasonId, answer.status, retryable = false))
            OwnerLinkAnswer.NotServed -> dropItem(ApplyItem.SIGN_IN_LINK, "this node does not serve it (404)")
            OwnerLinkAnswer.Unanswered -> set(ApplyItem.SIGN_IN_LINK, ItemOutcome.Failed(retryable = true))
        }
    }

    // ── The answers, with the owner session ──────────────────────────────────────────────────────

    private suspend fun runAge() {
        val band = host.changes.age?.wireToken ?: return set(ApplyItem.AGE, ItemOutcome.Skipped(AGE_NOT_STATED))
        // The band is the person's answer: never logged.
        try {
            node.setAge(band)
            host.updateApply { it.copy(ageRecordedBand = band) }
            set(ApplyItem.AGE, ItemOutcome.Done())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val o = endedAs(e) { readBackAge(band) }
            PlatformLogger.w(TAG, "[ORDER] age_record $o")
            if (o is ItemOutcome.Done) host.updateApply { it.copy(ageRecordedBand = band) }
            set(ApplyItem.AGE, o)
        }
    }

    /** Whether the age landed isn't known: what does the node have on record? `unknown` is nothing; another band is not ours to explain. */
    private suspend fun readBackAge(band: String): ItemOutcome = readBack(again = true) {
        when (node.ageOnRecord()) {
            band -> true
            AGE_NOT_ON_RECORD -> false
            else -> null
        }
    }

    /**
     * What a write that got NO answer is said to be, from one read of what the node holds now. [kept] answers null when
     * that can't be told, and then the line says no more than before. The write itself is never sent again here; [again]
     * is whether the person may.
     */
    private suspend fun readBack(again: Boolean, kept: suspend () -> Boolean?): ItemOutcome =
        when (try { kept() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }) {
            true -> ItemOutcome.Done()
            false -> ItemOutcome.Failed(DID_NOT_HAPPEN, retryable = again)
            null -> ItemOutcome.Failed(retryable = again)
        }

    /**
     * How a write that didn't go through ended. A refusal is final. No answer, and an error with no reason, don't say
     * whether it landed (as for the claim, CIRISClient#642), so [look] asks the node.
     */
    private suspend fun endedAs(e: Exception, look: suspend () -> ItemOutcome): ItemOutcome =
        outcomeOf(e).let { if (it is ItemOutcome.Failed) look() else it }

    /**
     * A device that joined its person seconds ago cannot keep a setting of its own yet: its ownership is still being
     * proven, and until then the announce answers a 5xx (server 0.7.8: up to 14 s after the join). That is "not yet",
     * so it is asked again, [ANNOUNCE_TRIES] times in all, before the item counts as failed. A refusal is final at
     * once. No answer at all, and an error that lasts, may have landed: the device is asked what it keeps.
     */
    private suspend fun runVisibility() {
        var tries = 0
        while (true) {
            val outcome = try {
                node.announce()
                PlatformLogger.i(TAG, "[ORDER] announced to federation")
                ItemOutcome.Done()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is NodeRefusal && e.statusCode >= 500 && e.statusCode != 501 && ++tries < ANNOUNCE_TRIES) {
                    PlatformLogger.i(TAG, "[ORDER] announce answered ${e.statusCode}, asking again ($tries)")
                    delay(ownerStandingAskMs)
                    continue
                }
                // The owner's statement waits for a key the device doesn't have yet: a wait, and no no. Not asked again by itself.
                val held = (e as? NodeRefusal)?.takeIf { claimWaitOf(it) != null }?.let { ItemOutcome.Refused(CLAIM_WAITS, it.statusCode) }
                (held ?: endedAs(e) { readBackAnnounce() }).also { PlatformLogger.w(TAG, "[ORDER] announce $it (non-fatal)") }
            }
            set(ApplyItem.VISIBILITY, outcome)
            return
        }
    }

    /** Whether the announce landed isn't known: does the device keep it? */
    private suspend fun readBackAnnounce(): ItemOutcome = readBack(again = true) { node.announceKept() }

    private suspend fun runPrivacy() {
        host.keepOnDevice(host.apply().identity?.keyId)
        val c = host.changes
        val body = c.privacyBody(host.privacyOptions, adult = c.path == IdentityPath.NEW && c.age == AgeAnswer.ADULT)
        val api = host.optionsApi
        if (body == null || api == null) {
            // Only what is kept on this device was asked: nothing goes to the node, and the node's defaults stand.
            set(ApplyItem.PRIVACY, ItemOutcome.Done(PRIVACY_DEVICE_ONLY))
            return
        }
        val outcome = try {
            api.write(body)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SetupOptionsWrite.NoAnswer
        }
        PlatformLogger.i(TAG, "[ORDER] privacy_options ${outcome::class.simpleName}")
        when (outcome) {
            is SetupOptionsWrite.Kept -> set(ApplyItem.PRIVACY, ItemOutcome.Done())
            is SetupOptionsWrite.Refused -> {
                host.updateApply { it.copy(privacyRefusal = PrivacyRefusal(outcome.reasonId, outcome.field, outcome.text, outcome.relaysPerLayer)) }
                set(ApplyItem.PRIVACY, ItemOutcome.Refused(outcome.reasonId, outcome.status, retryable = true, detailId = outcome.field))
            }
            SetupOptionsWrite.NoAnswer -> set(ApplyItem.PRIVACY, ItemOutcome.Failed(retryable = true))
        }
    }

    private suspend fun edition(): NodeEdition = try {
        node.edition()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        NodeEdition.UNKNOWN
    }

    /** Scoring: analysis of the agent's traces is granted once. */
    private suspend fun runScoring() {
        if (edition() != NodeEdition.EDITION_2) {
            PlatformLogger.w(TAG, "[ORDER] capacity_analysis NOT SENT: edition not known")
            set(ApplyItem.SCORING, ItemOutcome.Failed(ANALYSIS_EDITION_UNKNOWN, retryable = true))
            return
        }
        val o = when (val a = node.grantScoring()) {
            is CapacityAnswer.Done -> ItemOutcome.Done()
            is CapacityAnswer.Refused -> ItemOutcome.Refused(a.reasonId ?: "http.${a.status}", a.status)
            // A route this device should have and doesn't: the grant wasn't taken, so it is a no like any other.
            CapacityAnswer.NotServed -> ItemOutcome.Refused("http.404", 404)
            CapacityAnswer.NoAnswer -> {
                // Not known: ONE re-read decides, and the grant is never re-sent.
                when (val r = try { node.readScoring() } catch (e: CancellationException) { throw e } catch (e: Exception) { CapacityAnswer.NoAnswer }) {
                    is CapacityAnswer.Done ->
                        if (r.stance == CAPACITY_STANCE_GRANTED) ItemOutcome.Done() else ItemOutcome.Failed(ANALYSIS_NOT_GRANTED, retryable = false)
                    else -> ItemOutcome.Failed(retryable = false)
                }
            }
        }
        PlatformLogger.i(TAG, "[ORDER] capacity_analysis $o")
        set(ApplyItem.SCORING, o)
    }

    /** Traces: the node's capture switch on an agent build, before the agent's setup (CIRISClient#366). */
    private suspend fun runTraces() {
        if (!host.build.hasAgent) {
            // A build with no agent has no traces of its own to capture: nothing is sent, and the line says so.
            set(ApplyItem.TRACES, ItemOutcome.Skipped(TRACES_NO_AGENT))
            return
        }
        val o = try {
            when (val w = node.putCapture()) {
                is CaptureWrite.Done -> ItemOutcome.Done()
                CaptureWrite.NotServed -> ItemOutcome.Refused("http.404", 404)
                is CaptureWrite.Refused -> ItemOutcome.Refused(w.reasonId ?: "http.${w.status}", w.status)
                // Not known: one read of the switch decides, and the write is never sent again.
                CaptureWrite.NoAnswer -> readBack(again = false) { node.captureOn() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ItemOutcome.Failed(retryable = false)
        }
        PlatformLogger.i(TAG, "[ORDER] capture write $o")
        set(ApplyItem.TRACES, o)
    }

    // ── Add a device ───────────────────────────────────────────────────────────────────────────

    private suspend fun runJoin() {
        val flow = host.addDevice
        // The request goes out here if step 1 did not send it; a live one is waited on.
        if (flow.state.phase.needsNewRequest || flow.state.phase == AddDevicePhase.IDLE || flow.state.phase == AddDevicePhase.REFUSED) {
            if (flow.state.contact.isBlank()) return set(ApplyItem.JOIN, ItemOutcome.Failed(JOIN_NO_CONTACT, retryable = true))
            PlatformLogger.i(TAG, "[ORDER] add_device_send at Apply")
            flow.send()
        }
        set(ApplyItem.JOIN, ItemOutcome.Working(JOIN_WAITING))
        // Not a word about it for as long as any item may take: nothing is sent again, and Try again asks on.
        val phase = flow.awaitSettled(itemTimeoutMs) ?: return set(ApplyItem.JOIN, ItemOutcome.Failed())
        if (phase != AddDevicePhase.APPLIED) {
            val st = flow.state
            // Resting is what a request is after the person's own cancel: nobody refused it.
            val end = if (phase == AddDevicePhase.IDLE) JOIN_CANCELLED else "add_device.${phase.name.lowercase()}"
            set(ApplyItem.JOIN, ItemOutcome.Refused(st.refusalReasonId ?: end, st.refusalStatus, retryable = true))
            return
        }
        set(ApplyItem.JOIN, ItemOutcome.Done())
        collectJoinSession()
        host.keepOnDevice(flow.state.ownerKeyId)
    }

    /** The owner session the seat earned, collected with the pickup the request answered with; Try again collects once more. */
    private suspend fun collectJoinSession() {
        if (present(ApplyItem.OWNER_SESSION)) set(ApplyItem.OWNER_SESSION, ItemOutcome.Working())
        val flow = host.addDevice
        val ad = flow.state
        var answer = flow.collectSession()
        if (answer is AddDeviceFlow.Collect.Failed) {
            // As [readBackSession]: everything behind it waits on it.
            delay(ownerStandingAskMs)
            answer = flow.collectSession()
        }
        val o = when (val r = answer) {
            is AddDeviceFlow.Collect.Collected -> {
                node.useSession(r.grant.accessToken)
                // CIRISClient#408: a session is handed to the app only once it opens the owner's own surface here.
                // The node may need a moment after the seat for the person's ownership of this node to stand; a
                // session it still refuses after that is NOT kept, so the app goes to sign-in with one sentence
                // instead of landing on screens that answer 401.
                if (ownerSurfaceAfterJoin() == OwnerSurface.REFUSED) {
                    PlatformLogger.w(TAG, "[ORDER] add_device_session collected but the owner's surface refuses it: not kept, sign in")
                    node.dropSession()
                    host.updateApply { it.copy(session = null) }
                    ItemOutcome.Failed(ADD_DEVICE_SIGN_IN_WITH_KEY, retryable = false)
                } else if (withTimeoutOrNull(itemTimeoutMs) { joinedAgeBand() } in MINOR_BANDS) {
                    // The other device checks this before it approves; one that doesn't yet still seats this device.
                    PlatformLogger.w(TAG, "[ORDER] add_device_session not kept")
                    node.dropSession()
                    host.updateApply { it.copy(session = null) }
                    ItemOutcome.Refused(ADD_DEVICE_ADULT_REQUIRED, retryable = false)
                } else {
                    host.updateApply { it.copy(role = r.grant.role, session = OwnerSession(r.grant.accessToken, r.grant.role, SessionSource.ADD_DEVICE)) }
                    ItemOutcome.Done(SessionSource.ADD_DEVICE.name.lowercase())
                }
            }
            is AddDeviceFlow.Collect.Refused -> ItemOutcome.Refused(r.reasonId, r.status, retryable = false)
            is AddDeviceFlow.Collect.Failed -> ItemOutcome.Failed()
            AddDeviceFlow.Collect.NotAvailable -> {
                // Seated and not signed in, said in words that never tell the person to set the device up again.
                val notTheirs = ad.nodeOwner == "owned_by_another" || ad.nodeOwner == "refused" || ad.session == "unavailable"
                ItemOutcome.Failed(if (notTheirs) ADD_DEVICE_SESSION_UNAVAILABLE else ADD_DEVICE_SIGN_IN_WITH_KEY, retryable = false)
            }
        }
        if (present(ApplyItem.OWNER_SESSION)) set(ApplyItem.OWNER_SESSION, o)
    }

    /**
     * The age on record for the CIRIS ID this device joined (CC 3.2, CIRISClient#684): the row is about the person, so it
     * holds here too, and only their session can read it. The seat brings the person's keys and not this row, which comes
     * over the mesh a moment later: until it is here the device says "none on record", so it is asked again each second,
     * for at most [JOIN_AGE_WINDOW_MS]. Null when it isn't known, which says nothing against them.
     * Never logged: it is their own answer.
     */
    private suspend fun joinedAgeBand(): String? {
        var waited = 0L
        val gap = ownerStandingAskMs.coerceAtMost(JOIN_AGE_ASK_MS)
        val window = ownerStandingWindowMs.coerceAtMost(JOIN_AGE_WINDOW_MS)
        while (true) {
            val band = try { node.ageOnRecord() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            if ((band != null && band != AGE_NOT_ON_RECORD) || waited >= window) return band
            delay(gap)
            waited += gap
        }
    }

    /**
     * Ask the owner's own surface whether the joined session opens it, again while it refuses: 2 s doubling to
     * 30 s, for at most a minute (the same cadence as the owner's standing). The answer the node gave last is
     * the verdict; no answer is [OwnerSurface.UNKNOWN], which keeps the session (the launch check reads it).
     */
    private suspend fun ownerSurfaceAfterJoin(): OwnerSurface {
        var waited = 0L
        var gap = ownerStandingAskMs
        val window = ownerStandingWindowMs.coerceAtMost(JOIN_OWNER_WINDOW_MS)
        while (true) {
            val answer = try { node.ownerSurfaceOpens() } catch (e: CancellationException) { throw e } catch (e: Exception) { OwnerSurface.UNKNOWN }
            PlatformLogger.i(TAG, "[ORDER] add_device owner surface after join: $answer (waited ${waited}ms)")
            if (answer != OwnerSurface.REFUSED || waited >= window) return answer
            delay(gap)
            waited += gap
            gap = (gap * 2).coerceAtMost(ownerStandingMaxAskMs)
        }
    }

    // ── The agent ──────────────────────────────────────────────────────────────────────────────

    private fun completion(phase: SetupCompletePhase, reasonId: String?, asks: Int) {
        host.updateApply { it.copy(completion = SetupCompleteOutcome(phase, reasonId, asks)) }
    }

    /**
     * `POST /v1/setup/complete`, with the agent's answer kept apart from the claim's (CSD-082/147). A 409 whose
     * reason can pass is asked again (2 s doubling to 30 s, for at most five minutes), then "Check again";
     * no answer is "not known" with ONE read of `GET /v1/setup/status`, and it is NEVER re-sent (CIRISAgent#1193).
     */
    private suspend fun runAgentSetup() {
        val claim = host.apply().outcome(ApplyItem.CLAIM)
        val owner = host.changes.path == IdentityPath.OWNER
        val claimMade = host.apply().claimed || owner
        var asks = host.apply().completion.asks
        var waited = 0L
        var gap = ownerStandingAskMs
        while (true) {
            asks++
            completion(SetupCompletePhase.ASKING, null, asks)
            set(ApplyItem.AGENT_SETUP, ItemOutcome.Working())
            val result = try {
                node.completeSetup(host.setupRequest())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SetupCompletionResult(success = false, message = "", error = e.message)
            }
            if (result.success) {
                completion(SetupCompletePhase.DONE, null, asks)
                set(ApplyItem.AGENT_SETUP, ItemOutcome.Done())
                agentSetupLanded()
                return
            }
            val reason = result.refusalReason
            val id = reason ?: result.refusal
            val phase = when {
                result.refusal == null -> SetupCompletePhase.FAILED
                result.status == 423 -> if (result.refusal == "stopped_by_owner") SetupCompletePhase.STOPPED_BY_OWNER else SetupCompletePhase.HELD
                result.refusal == "node_unclaimed" -> when {
                    claimMade -> SetupCompletePhase.WAITING_FOR_OWNER_STANDING
                    else -> SetupCompletePhase.NODE_UNCLAIMED
                }
                result.refusal == "owner_not_verifiable" ->
                    if (result.refusalChecked == false && (reason == SetupViewModel.OWNER_STANDING_UNAVAILABLE || reason == SetupViewModel.NO_NODE))
                        SetupCompletePhase.UNAVAILABLE else SetupCompletePhase.WAITING_FOR_OWNER_STANDING
                else -> SetupCompletePhase.FAILED
            }
            if (phase == SetupCompletePhase.FAILED && result.refusal == null && (result.status == null || result.status >= 500)) {
                PlatformLogger.i(TAG, "[ORDER] complete_setup no answer status=${result.status}: reading setup status")
                completion(SetupCompletePhase.NOT_KNOWN, null, asks)
                set(ApplyItem.AGENT_SETUP, ItemOutcome.Working(COMPLETE_NOT_KNOWN))
                // On a device with an owner `/v1/setup/status` is about the device, which is set up: the assistant is asked.
                val required = try { if (owner) node.assistantInSetup() else node.setupRequired() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
                when (required) {
                    false -> {
                        completion(SetupCompletePhase.DONE, null, asks)
                        set(ApplyItem.AGENT_SETUP, ItemOutcome.Done(COMPLETE_READ_BACK))
                        agentSetupLanded()
                    }
                    true -> { completion(SetupCompletePhase.FAILED, null, asks); set(ApplyItem.AGENT_SETUP, ItemOutcome.Failed(COMPLETE_STILL_REQUIRED, retryable = false)) }
                    null -> set(ApplyItem.AGENT_SETUP, ItemOutcome.Failed(COMPLETE_NOT_KNOWN, retryable = false))
                }
                return
            }
            if (phase == SetupCompletePhase.WAITING_FOR_OWNER_STANDING) {
                if (waited >= ownerStandingWindowMs) {
                    PlatformLogger.i(TAG, "[ORDER] complete_setup wait window over reason=$id asks=$asks")
                    completion(SetupCompletePhase.WAITING_STOPPED, id, asks)
                    set(ApplyItem.AGENT_SETUP, ItemOutcome.Refused(id, result.status, retryable = true, detailId = SetupCompletePhase.WAITING_STOPPED.name))
                    return
                }
                completion(SetupCompletePhase.WAITING_FOR_OWNER_STANDING, id, asks)
                set(ApplyItem.AGENT_SETUP, ItemOutcome.Working(COMPLETE_WAITING))
                delay(gap)
                waited += gap
                gap = minOf(gap * 2, ownerStandingMaxAskMs)
                continue
            }
            PlatformLogger.i(TAG, "[ORDER] complete_setup ended phase=$phase reason=$id status=${result.status}")
            completion(phase, id, asks)
            set(
                ApplyItem.AGENT_SETUP,
                if (phase == SetupCompletePhase.FAILED) ItemOutcome.Failed(id, retryable = false)
                else ItemOutcome.Refused(id, result.status, retryable = false, detailId = phase.name),
            )
            return
        }
    }

    private suspend fun agentSetupLanded() {
        try {
            host.agentSetupLanded()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[ORDER] complete_setup landed; re-reading the backend failed: ${e::class.simpleName}")
        }
    }

    /**
     * Approve the one pending base-link deferral the agent marked pre-approved, once, with the owner session.
     *
     * ONE LOOK WHEN RUN WITHOUT AI (CIRISClient#434). The 60 s look waits for an agent that opens its
     * deferral at boot; a run-without-AI setup has just retired that agent, so nothing will ever open one and
     * the look only held Apply (and with it the app) for a minute on a port nothing answers. A later owner
     * session still looks once ([ai.ciris.mobile.shared.approvals.BaseLinkFold]).
     */
    private suspend fun runAnchor() {
        var drawn: String? = null
        var digest: String? = null
        val lookForMs = if (host.changes.agent.runWithoutAi) 0L else ai.ciris.mobile.shared.approvals.ClaimAnchor.CLAIM_LOOK_MS
        val result = try {
            node.anchorBaseLink(lookForMs) { label, d ->
                drawn = label
                digest = d
                host.updateApply { it.copy(anchorTemplate = label, anchorDigest = d) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ClaimAnchorResult.NotKnown
        }
        val o = when (result) {
            is ClaimAnchorResult.Anchored -> ItemOutcome.Done()
            is ClaimAnchorResult.Refused -> ItemOutcome.Refused(result.reasonId, retryable = false)
            ClaimAnchorResult.StillPending -> ItemOutcome.Failed(ANCHOR_STILL_PENDING, retryable = false)
            ClaimAnchorResult.NotKnown -> ItemOutcome.Failed(retryable = false)
            else -> {
                // Nothing to approve (none, several, or already done): no line is drawn.
                host.updateApply { s -> s.copy(items = s.items - ApplyItem.ANCHOR, outcomes = s.outcomes - ApplyItem.ANCHOR) }
                return
            }
        }
        PlatformLogger.i(TAG, "[ORDER] base-link anchor $o")
        host.updateApply { it.copy(anchorTemplate = drawn, anchorDigest = digest) }
        set(ApplyItem.ANCHOR, o)
    }

    companion object {
        /** An item not sent because no owner session was obtained; re-run when the owner session is retried. */
        val NOT_SENT: ItemOutcome = ItemOutcome.Failed(SetupViewModel.NO_OWNER_SESSION, retryable = false)

        /**
         * How a failed write ended, from the exception alone: a refusal, by the node's id or its status (a bare 404
         * too: every route here is one the device should have), or no answer. Never reads the message.
         */
        fun outcomeOf(e: Exception): ItemOutcome = when (e) {
            is NodeRefusal -> when {
                e.statusCode >= 500 && e.reasonId == null -> ItemOutcome.Failed()
                else -> ItemOutcome.Refused(e.reasonId ?: "http.${e.statusCode}", e.statusCode)
            }
            // The same answer, thrown by a call that keeps it whole (the native Apple exchange).
            is AnsweredError -> outcomeOf(e.refusal)
            else -> ItemOutcome.Failed()
        }

        /**
         * The wait behind a refused claim, or null when it is a refusal: the node has the claim and can't confirm it yet
         * (`auth.claim.waits_on_*`, `auth.claim.held`). `claim-remote` hands it back as `claim.target_refused`, with the
         * token in `target_reason_id`.
         */
        internal fun claimWaitOf(e: NodeRefusal): String? {
            val body = e.body?.let { raw -> runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull() }
            val target = (body?.get("target_reason_id") as? JsonPrimitive)?.contentOrNull
            return listOf(target, e.reasonId).firstOrNull { it != null && (it.startsWith("auth.claim.waits_on") || it == "auth.claim.held") }
        }

        /** Claim refusals another try cannot change (CSD-147 §3.2). */
        val CLAIM_FINAL_REFUSALS = setOf("auth.claim.pin_invalid", "auth.claim.already_claimed", "auth.claim.wrong_node")

        /** How often the announce is asked while the node answers 5xx: with 2 s between, half a minute. */
        const val ANNOUNCE_TRIES = 15

        // The client's own ids, for outcomes it determined. Ids, never sentences.
        const val IDENTITY_LOADED = "identity.loaded_from_storage"
        const val IDENTITY_LINKED = "identity.linked_existing_key"
        const val CLAIM_NOT_CONFIRMED = "claim.not_confirmed"
        /** The claim did not happen: it got no answer, or an error with no reason, and the owner read found nobody. */
        const val CLAIM_DID_NOT_LAND = "claim.did_not_land"
        /** The node holds the claim and hasn't been able to confirm it: a wait, not a refusal. */
        const val CLAIM_WAITS = "claim.waits"
        /** A write that got no answer, and the node, read back, doesn't have it. */
        const val DID_NOT_HAPPEN = "setup.did_not_happen"
        /** `GET /v1/self/age` for a person who has stated none. */
        const val AGE_NOT_ON_RECORD = "unknown"
        const val AGE_NOT_STATED = "age.not_stated"
        const val PRIVACY_DEVICE_ONLY = "privacy.device_only"
        const val TRACES_NO_AGENT = "traces.no_agent_on_this_build"
        const val JOIN_NO_CONTACT = "add_device.no_contact"
        /** The request was cancelled here, by the person. */
        const val JOIN_CANCELLED = "add_device.cancelled"
        const val JOIN_WAITING = "waiting_for_other_device"
        /** The provider sign-in now reaches the owner (CIRISClient#436). */
        const val LINK_LINKED = "link.linked"
        /** The local account's password is set on the owner (CIRISClient#436). */
        const val LINK_PASSWORD_SET = "link.password_set"
        /** A hold the node no longer has: the link presents the ID token instead. */
        val HOLD_GONE = setOf(OwnerLinkRefusal.HOLD_EXPIRED, OwnerLinkRefusal.HOLD_UNKNOWN)
        /** The longest the joined session is asked about before it is judged (CIRISClient#408). */
        const val JOIN_OWNER_WINDOW_MS = 60_000L
        /** How often, and how long, the joined person's age is asked for while the device has none (CIRISClient#684): it came 0.7 to 2.5 s after the seat. */
        const val JOIN_AGE_ASK_MS = 1_000L
        const val JOIN_AGE_WINDOW_MS = 20_000L
        const val COMPLETE_WAITING = "owner_standing"
        const val COMPLETE_NOT_KNOWN = "setup.complete_not_known"
        const val COMPLETE_READ_BACK = "setup.complete_read_back"
        const val COMPLETE_STILL_REQUIRED = "setup.complete_still_required"
        /** Seated, and the node is not the person's (or the session cannot be collected): the en key, as before. */
        const val ADD_DEVICE_SESSION_UNAVAILABLE = "mobile.add_device_session_unavailable"
        /** Seated, and no session to collect: the person signs in with their key. */
        const val ADD_DEVICE_SIGN_IN_WITH_KEY = "mobile.add_device_sign_in_with_key"
        /** Seated, and the CIRIS ID joined is recorded as under 18: its session isn't kept here (CIRISClient#684). */
        const val ADD_DEVICE_ADULT_REQUIRED = "mobile.add_device_adult_required"
    }
}
