package ai.ciris.mobile.shared.api

/**
 * Routes the 0.6.0 node does not carry. On the next wheel each answers a NAMED 501 where a bare 404
 * answers today (CIRISServer, 2026-12-05). Each is a "not on this node" outcome: drawn as that, never
 * as a failure, and a door that leads only there is not drawn.
 */
object NotIn06 {
    /** `GET /v1/self/decisions`, `POST /v1/self/decisions/{id}/answer`. */
    const val DECISIONS = "self.decisions_not_in_0_6"
    /** `DELETE /v1/communities/{id}/invites/{proposal_id}`. */
    const val INVITE_WITHDRAW = "community.invite_withdraw_not_in_0_6"
    /** `…/changes/cosign`, `…/changes/assemble`, a role change, a dissolve. */
    const val COMMUNITY_CHANGES = "community.changes_not_in_0_6"
    /** Every `/v1/families/…` route. */
    const val FAMILIES = "families.not_in_0_6"

    val IDS: Set<String> = setOf(DECISIONS, INVITE_WITHDRAW, COMMUNITY_CHANGES, FAMILIES)

    /** The id of the named 501 [e] carries, or null for any other failure. */
    fun idOf(e: Throwable): String? = (e as? NodeRefusal)?.reasonId?.takeIf { it in IDS }
}
