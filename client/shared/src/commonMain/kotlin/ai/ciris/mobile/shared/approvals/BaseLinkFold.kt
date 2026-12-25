package ai.ciris.mobile.shared.approvals

import ai.ciris.mobile.shared.platform.PlatformLogger
import kotlinx.coroutines.CancellationException

/**
 * THE SHIPPED TEMPLATE'S BASE LINK, APPROVED ON THE NEXT OWNER SESSION (CIRISClient#410).
 *
 * The agent opens its base-link deferral at boot, which can come after the claim; then the
 * claim-time fold ([ClaimAnchor.run] at Apply) saw nothing, and nothing ever approved it, so
 * it surfaced as a deferral on Eric's phone and laptop. This is the other half: on every owner
 * session the app holds (launch, a renewal, a sign-in), one look, and a matching pending
 * pre-approved base link is approved silently, by [ClaimAnchor]'s strict rules and its
 * once-per-node-and-digest guard (the same instance the app hands every session). Nothing is
 * drawn; a refusal or no answer is logged and the deferral stays where it is, still never shown
 * ([ClaimAnchor.shown]); the next session looks again.
 */
class BaseLinkFold(private val anchor: ClaimAnchor) {
    /** One look on the agent at [nodeKey] (its normalised base URL), with the owner session in use. */
    suspend fun onOwnerSession(nodeKey: String): ClaimAnchorResult {
        val r = try {
            anchor.run(nodeKey)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "base link not looked at on this session: ${e::class.simpleName}")
            return ClaimAnchorResult.None
        }
        if (r != ClaimAnchorResult.None && r != ClaimAnchorResult.AlreadyRan) {
            PlatformLogger.i(TAG, "base link on an owner session: ${r::class.simpleName} ${(r as? ClaimAnchorResult.Refused)?.reasonId.orEmpty()}")
        }
        return r
    }

    private companion object {
        const val TAG = "BaseLinkFold"
    }
}
