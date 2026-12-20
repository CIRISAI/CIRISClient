package ai.ciris.mobile.shared.approvals

import ai.ciris.mobile.shared.api.DeferralData
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.platform.PlatformLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * THE OWNER APPROVES THE SIGNED TEMPLATE'S BASE LINK AT CLAIM (Eric, the owner, 2026-12-05;
 * CC 2.7.11).
 *
 * A 3.0 agent opens a base-link identity deferral at first boot. Its
 * `context.proposed_base_link` (JSON text of the agent's `ProposedBaseLink`,
 * CIRISAgent ciris_engine/schemas/api/wa.py) carries `pre_approved: true` when the template
 * is the root-signed manifest's entry. The owner approves that with no screen, no tap and no
 * confirmation (Eric, 2026-12-11: "automatically, no user intervention required"; the row is
 * still the owner's, CC 2.7.11), at most once per node and digest:
 *  - at the claim: [run] at the end of the wizard's setup-complete or of a remote claim, looking
 *    for up to [CLAIM_LOOK_MS] because the agent opens the deferral at boot, which can be later;
 *  - on every owner session after that (launch, renewal, sign-in: [BaseLinkFold]), one look, for
 *    a node already past the wizard whose deferral the claim never saw (CIRISClient#410).
 * Such a deferral is never shown in the person's deferrals list ([shown]).
 *
 * Only the template base-link deferral the agent opened for this digest is approved: the agent
 * copies a model's deferral context into the stored deferral, so the context alone is not trusted. A
 * deferral counts when ALL of these hold: its task id starts with `BASE_LINK_<first 16 of the
 * digest>_`; the list's profile status is UNANCHORED; its `identity_change` is a base_link whose
 * template digest equals the proposal's; and `pre_approved` is the JSON boolean true with a
 * lowercase hex-64 digest. Anything else stays the normal Wise Authority card.
 *
 *  - exactly one such deferral is approved, with ITS OWN `manifest_digest`, never computed;
 *  - two or more: none ([ClaimAnchorResult.Ambiguous]); none: nothing at all;
 *  - a refusal is named by its reason id; no answer is "not known", settled by ONE re-read of
 *    the list, and the write is never re-sent;
 *  - "anchored" is said only after a re-read shows the profile ANCHORED, polled for at most
 *    [windowMs]; otherwise it is not known.
 *
 * The once guard is process-wide and keyed by node and digest, so the wizard and a remote claim
 * on the same node can never both write. It is touched from the main thread only.
 */
class ClaimAnchor(
    private val api: ApprovalsApi,
    /** Gap between re-reads while waiting for the profile to show anchored. */
    private val pollMs: Long = 500,
    /** The most the wait for "anchored" takes. */
    private val windowMs: Long = 5_000,
    /** Gap between looks while the agent has not opened its base-link deferral yet. */
    private val lookPollMs: Long = 3_000,
) {

    /**
     * Fold the approval into the claim made on [nodeKey] (the node's normalised base URL).
     * Once [nodeKey] and the digest have been written to, a later call answers
     * [ClaimAnchorResult.AlreadyRan] and writes nothing.
     */
    suspend fun run(
        nodeKey: String,
        /**
         * How long to keep looking when the agent has not opened its base-link deferral yet
         * (CIRISClient#410: it opens it at boot, which can come AFTER the claim). Zero is one look.
         * Looking stops at once when the profile is anchored or any base-link deferral is listed.
         */
        lookForMs: Long = 0,
        onApproving: ((label: String, digest: String) -> Unit)? = null,
    ): ClaimAnchorResult {
        var looked = 0L
        var eligible: List<Pair<DeferralData, BaseLinkProposal>>
        while (true) {
            val list = try {
                api.fetchDeferralList()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Nothing was written: the deferral, if any, stays for the normal review.
                PlatformLogger.w(TAG, "base-link read failed (${e::class.simpleName}); nothing approved yet")
                null
            }
            val status = list?.meta?.profile?.status
            if (status == IdentityProfileStatus.ANCHORED || status == IdentityProfileStatus.MISMATCH ||
                status == IdentityProfileStatus.CONTESTED
            ) return ClaimAnchorResult.None
            val pending = list?.deferrals.orEmpty().filter { it.status.equals("pending", ignoreCase = true) }
            eligible = if (status == IdentityProfileStatus.UNANCHORED) pending.mapNotNull { d -> proposalOf(d)?.let { d to it } } else emptyList()
            // Found one, or the agent filed a base link that is not ours to approve (a custom template): stop.
            if (eligible.isNotEmpty() || pending.any { it.taskId.startsWith(BASE_LINK_TASK_PREFIX) }) break
            if (looked >= lookForMs) break
            delay(lookPollMs)
            looked += lookPollMs
        }
        if (eligible.isEmpty()) return ClaimAnchorResult.None
        if (eligible.size > 1) {
            PlatformLogger.w(TAG, "more than one template base link is pending; approving none: ${eligible.map { it.first.deferralId }}")
            return ClaimAnchorResult.Ambiguous
        }
        val (deferral, proposal) = eligible.single()
        val once = "$nodeKey|${proposal.digest}"
        if (!written.add(once)) return ClaimAnchorResult.AlreadyRan
        val id = deferral.deferralId
        // The write below sends THIS proposal's digest, the one drawn: the digest the agent filed as
        // proposed_base_link.manifest_digest on this deferral, never one computed here.
        onApproving?.invoke(label(proposal.name, proposal.version, proposal.digest), proposal.digest)
        return try {
            // THE WRITE OUTLIVES ITS CALLER. The wizard's scope ends when the app opens after setup, and on
            // Android that landed 22 ms after this call began: the request never left, the once guard was
            // already set, and every later look answered AlreadyRan, so the identity stayed unanchored with
            // nothing to press (CIRISAgent run 50665573472, android; client 0.6.17). The approval is the
            // owner's and automatic, so it is sent to its answer whatever happens to the screen that asked.
            val r = withContext(NonCancellable) {
                api.resolveIdentityDeferral(id, "approve", "", ResolveSubject.BaseLinkDigest(proposal.digest))
            }
            if (r.success) verified(proposal) else settle(id, proposal)
        } catch (e: CancellationException) {
            // Cancelled with no outcome reported: let the next owner session look again ([BaseLinkFold]).
            // It reads the list first, so an approval that did land is seen as anchored and nothing is
            // written twice; one that did not is still pending and is approved then.
            written.remove(once)
            throw e
        } catch (e: NodeRefusal) {
            val status = e.statusCode
            val reason = e.reasonId
            when {
                reason != null -> ClaimAnchorResult.Refused(reason)
                status in 400..499 -> ClaimAnchorResult.Refused("http.$status")
                else -> settle(id, proposal) // a 5xx with no id: no answer
            }
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "base-link approval had no answer (${e::class.simpleName}); reading the list once")
            settle(id, proposal)
        }
    }

    /** No answer: read the list ONCE. Never re-sends the write. */
    private suspend fun settle(deferralId: String, proposal: BaseLinkProposal): ClaimAnchorResult = try {
        val again = api.fetchDeferralList().deferrals
        if (again.any { it.deferralId == deferralId && it.status.equals("pending", ignoreCase = true) }) {
            ClaimAnchorResult.StillPending
        } else {
            verified(proposal)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ClaimAnchorResult.NotKnown
    }

    /** Anchored only when a re-read shows the profile ANCHORED, within [windowMs]; else not known. */
    private suspend fun verified(proposal: BaseLinkProposal): ClaimAnchorResult {
        var waited = 0L
        while (true) {
            try {
                when (api.fetchDeferralList().meta.profile?.status) {
                    IdentityProfileStatus.ANCHORED -> return ClaimAnchorResult.Anchored(proposal.name, proposal.version, proposal.digest)
                    // The list exposes the status, not the reason; the agent's token for each is fixed (CC 2.7.11).
                    IdentityProfileStatus.MISMATCH -> return ClaimAnchorResult.Refused(PROFILE_DIGEST_MISMATCH)
                    IdentityProfileStatus.CONTESTED -> return ClaimAnchorResult.Refused(PROFILE_CONTESTED)
                    else -> {}
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // a failed read is a read that did not show anchored; the window decides
            }
            if (waited >= windowMs) return ClaimAnchorResult.NotKnown
            delay(pollMs)
            waited += pollMs
        }
    }

    /** A template base-link proposal read off a deferral: its digest, and the template it names. */
    data class BaseLinkProposal(val digest: String, val name: String?, val version: String?)

    companion object {
        private const val TAG = "ClaimAnchor"
        const val PROFILE_DIGEST_MISMATCH = "profile_digest_mismatch"
        const val PROFILE_CONTESTED = "profile_contested"
        /** The agent's reason ids this line words (CC 2.7.11): two on the held link, two at the agent. */
        val WORDED_REASONS = setOf("identity_amendment_unauthorized", "amendment_digest_mismatch", PROFILE_DIGEST_MISMATCH, PROFILE_CONTESTED)
        /** The en.json key for one of [WORDED_REASONS], else null. */
        fun reasonKey(id: String?): String? = id?.takeIf { it in WORDED_REASONS }?.let { "mobile.anchor_reason_$it" }
        /** A base-link deferral's task id starts so (`BASE_LINK_<digest first 16>_…`). */
        const val BASE_LINK_TASK_PREFIX = "BASE_LINK_"
        /** How long the claim keeps looking for the deferral the agent opens at boot (CIRISClient#410). */
        const val CLAIM_LOOK_MS = 60_000L

        /**
         * A pending deferral the client approves on its own and never shows (CIRISClient#410): a shipped
         * template's pre-approved base link, by the same strict rules as the fold ([proposalOf]). A custom
         * template (`pre_approved` false) is not one, and stays a normal Wise Authority review.
         */
        fun approvedSilently(d: DeferralData): Boolean =
            d.status.equals("pending", ignoreCase = true) && proposalOf(d) != null

        /** The deferrals a person is shown: every one but [approvedSilently]. */
        fun shown(deferrals: List<DeferralData>): List<DeferralData> = deferrals.filterNot { approvedSilently(it) }

        /** The deferral-context key the agent files the proposal under (`PROPOSED_BASE_LINK_KEY`). */
        const val PROPOSED_BASE_LINK_KEY = "proposed_base_link"
        private val HEX64 = Regex("^[0-9a-f]{64}$")
        private val lenient = Json { ignoreUnknownKeys = true; isLenient = true }
        private val written = mutableSetOf<String>()

        /** What the approval line names: `name version (short digest)`, never the bytes. */
        fun label(name: String?, version: String?, digest: String): String =
            (listOfNotNull(name, version).joinToString(" ") + " (" + ai.ciris.mobile.shared.ceg.shortKey(digest) + ")").trim()

        /** Forget what has been written. Tests only. */
        internal fun forgetWrittenForTests() = written.clear()

        /**
         * The proposal of the template base-link deferral [d] is, or null when it is not one:
         * task id `BASE_LINK_<digest first 16>_...`, a pre-approved proposal with a hex-64 digest,
         * and an `identity_change` of kind base_link carrying the same digest.
         */
        fun proposalOf(d: DeferralData): BaseLinkProposal? {
            val p = preApprovedBaseLink(d.context) ?: return null
            if (!d.taskId.startsWith("BASE_LINK_${p.digest.take(16)}_")) return null
            val change = parseIdentityChange(d.context) as? IdentityChange.BaseLink ?: return null
            if (change.template.manifestDigest != p.digest) return null
            return p
        }

        /**
         * The proposal in `proposed_base_link` when `pre_approved` is the JSON boolean true and
         * the digest is lowercase hex-64; null for anything else (never guessed).
         */
        fun preApprovedBaseLink(context: Map<String, String>?): BaseLinkProposal? {
            val raw = context?.get(PROPOSED_BASE_LINK_KEY) ?: return null
            val o: JsonObject = runCatching { lenient.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
            val flag = o["pre_approved"] as? JsonPrimitive
            if (flag == null || flag.isString || flag.booleanOrNull != true) return null
            fun str(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            val digest = str("manifest_digest")?.takeIf { HEX64.matches(it) } ?: return null
            return BaseLinkProposal(digest, str("template_name"), str("template_version"))
        }
    }
}

/** How the claim-time approval ended. */
sealed interface ClaimAnchorResult {
    /** Nothing to approve (no matching deferral, profile not unanchored, or the list could not be read): no line. */
    data object None : ClaimAnchorResult
    /** Two or more matching base links are pending: none approved, left to the normal review: no line. */
    data object Ambiguous : ClaimAnchorResult
    /** This node and digest were already written to. */
    data object AlreadyRan : ClaimAnchorResult
    /** A re-read shows the profile anchored, to the template named. */
    data class Anchored(val templateName: String?, val templateVersion: String?, val digest: String) : ClaimAnchorResult
    /**
     * The agent refused, with its reason id (or `http.<status>` when it gave none). On the held link:
     * identity_amendment_unauthorized, amendment_digest_mismatch. At the agent, read off the profile
     * status after the approval: profile_digest_mismatch, profile_contested.
     */
    data class Refused(val reasonId: String) : ClaimAnchorResult
    /** No answer, and the one re-read still lists the deferral: not anchored. */
    data object StillPending : ClaimAnchorResult
    /** Approved or no answer, and the profile did not show anchored in time (or the re-read failed): not known. */
    data object NotKnown : ClaimAnchorResult
}
