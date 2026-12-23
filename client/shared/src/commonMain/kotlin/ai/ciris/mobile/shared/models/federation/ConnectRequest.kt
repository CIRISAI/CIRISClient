package ai.ciris.mobile.shared.models.federation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One request the NODE keeps (0.7.7: pending, CIRISServer; the feature `contacts:connect-request`, CIRISClient#646): a
 * row of `GET /v1/contacts/connect-requests`, and the `request` member of `POST /v1/chat` and `POST /v1/contacts`.
 * Every member but the id is optional-with-default: one row a reader cannot decode must not cost the list.
 */
@Serializable
data class ConnectRequest(
    @SerialName("request_id") val requestId: String,
    /** The person, by the key their contact row has. */
    @SerialName("key_id") val keyId: String = "",
    /** `out`: this person asked. `in`: they did, which is an invitation, and is read as one (`GET /v1/self/invites`). */
    val direction: String = "",
    val stage: String = "",
    @SerialName("reason_id") val reasonId: String? = null,
    val since: String? = null,
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("next_try_at") val nextTryAt: String? = null,
    val tries: Int = 0,
    @SerialName("community_id") val communityId: String? = null,
    @SerialName("waits_on") val waitsOn: List<WaitsOn> = emptyList(),
) {
    /** Whom it waits on and what they answered: for the log, never drawn. */
    @Serializable
    data class WaitsOn(val who: String = "", val id: String = "", val answer: String = "", val reason: String? = null)
}

/** `GET /v1/contacts/connect-requests` → `{requests, total}`. */
@Serializable
data class ConnectRequestList(val requests: List<ConnectRequest> = emptyList(), val total: Int = 0)
