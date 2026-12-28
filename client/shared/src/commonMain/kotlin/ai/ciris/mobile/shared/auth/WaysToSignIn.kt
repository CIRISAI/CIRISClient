package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.OAuthHandoffPoll
import ai.ciris.mobile.shared.models.capability.Capability
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.isLoopbackUrl
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** One sign-in of the owner's (`GET /v1/auth/oauth/links`, CIRISServer#1064). [account] is masked by the device; null where the provider hides it. */
@Serializable
data class SignInWay(
    val id: String,
    val provider: String,
    val account: String? = null,
    @SerialName("linked_at") val linkedAt: String? = null,
)

/** All of them, and whether a password is set. */
@Serializable
data class SignInWays(val links: List<SignInWay> = emptyList(), val password: Boolean = false)

/** What this device offers of it to this caller. */
data class WaysOffer(
    /** The browser sign-ins that can be added here, in the order they are drawn. */
    val add: List<String> = emptyList(),
    val password: Boolean = false,
    /** The person's other sign-ins can be ended: the device says `auth:own-sign-ins`. */
    val endOthers: Boolean = false,
    /** Everybody's can be: `auth:end-all-sessions`. */
    val endEverybody: Boolean = false,
    /** There is a list of ways (`auth:own-sign-ins`). Without it, ending everybody's sign-ins is all there is here. */
    val list: Boolean = true,
)

/** What came of a change: done, with the session that goes on from here where the device made a new one ([StaySignedIn.through] takes it over); no, by its id; or no answer. */
sealed interface WaysAnswer {
    /** [othersEnded]: whether the person's other sign-ins to this device ended with it; null where the device doesn't say. */
    class Done(val session: String? = null, val othersEnded: Boolean? = null) : WaysAnswer {
        override fun toString() = "Done(othersEnded=$othersEnded)"
    }
    data class Refused(val reasonId: String?) : WaysAnswer
    data object NoAnswer : WaysAnswer
}

/** The device's side of the page. The real one is [ClientWays]; a test hands a fake. */
interface WaysApi {
    /** Null: this device has nothing of it for this person, or the app isn't on the device itself. */
    suspend fun offer(): WaysOffer?
    suspend fun list(): SignInWays
    suspend fun remove(id: String): WaysAnswer
    /** Exactly one of [hold] (a browser sign-in the device verified) and [idToken] (a phone's own sign-in). */
    suspend fun add(provider: String, hold: String?, idToken: String?): WaysAnswer
    suspend fun password(password: String, username: String?): WaysAnswer
    suspend fun endOthers(everybody: Boolean): WaysAnswer
    fun holdUrl(provider: String, nonce: String): String
    suspend fun poll(nonce: String): OAuthHandoffPoll
}

/** Which ways this app has seen, by their ids alone: no account and no name. Null: it never read the list for this owner. */
interface SeenWays {
    suspend fun read(): Set<String>?
    suspend fun write(ids: Set<String>)
}

private val waysWire = Json { ignoreUnknownKeys = true; isLenient = true }

/** Classify the answer of a route that changes the ways. The session is never printed. */
fun waysAnswerFrom(status: Int, body: String?): WaysAnswer = when (status) {
    in 200..299 -> {
        val o = runCatching { body?.let { waysWire.parseToJsonElement(it) as? JsonObject } }.getOrNull()
        val s = o?.get("session")
        val token = (s as? JsonPrimitive)?.contentOrNull ?: ((s as? JsonObject)?.get("access_token") as? JsonPrimitive)?.contentOrNull
        WaysAnswer.Done(token?.takeIf { it.isNotBlank() }, (o?.get("others_ended") as? JsonPrimitive)?.booleanOrNull)
    }
    in 400..499 -> WaysAnswer.Refused(authReasonId(body))
    else -> WaysAnswer.NoAnswer
}

/**
 * [offered]: the sign-ins this platform may offer. [says]: whether the device names a feature; each control goes by its own. [staysSignedIn]: what each
 * change but [WaysApi.add] goes through, so that this device stays signed in and takes over the session an answer brings ([StaySignedIn.through]).
 */
class ClientWays(
    private val client: CIRISApiClient,
    private val offered: suspend () -> Set<String>,
    private val says: (feature: String) -> Boolean,
    private val staysSignedIn: suspend (change: suspend () -> WaysAnswer) -> WaysAnswer,
) : WaysApi {
    override suspend fun offer(): WaysOffer? {
        if (!isLoopbackUrl(client.baseUrl)) return null
        val everybody = says(Capability.AUTH_END_ALL_SESSIONS)
        if (!says(Capability.AUTH_OWN_SIGN_INS)) {
            // No list, whose answer would say that this isn't the owner: so that is asked.
            if (!everybody || !client.getSessionRole().equals(OWNERS_ROLE, ignoreCase = true)) return null
            return WaysOffer(endEverybody = true, list = false)
        }
        val s = client.getSigninState(client.baseUrl) ?: throw NodeRefusal(null, null, 503)
        val may = offered()
        return WaysOffer(ai.ciris.mobile.shared.viewmodels.signInsToOffer(s.webHold, may), s.ownerSignin?.ownerPassword == true, endOthers = true, endEverybody = everybody)
    }

    override suspend fun list() = client.signInWays()
    override suspend fun remove(id: String) = staysSignedIn { client.unlinkSignIn(id) }
    override suspend fun add(provider: String, hold: String?, idToken: String?) = client.addSignInWay(provider, hold, idToken)
    override suspend fun password(password: String, username: String?) = staysSignedIn { client.changeOwnerPassword(password, username) }
    override suspend fun endOthers(everybody: Boolean) = staysSignedIn { if (everybody) client.endEverybodysSessions() else client.endMyOtherSessions() }
    override fun holdUrl(provider: String, nonce: String) = client.oauthHoldLoginUrl(provider, nonce, client.baseUrl)
    override suspend fun poll(nonce: String) = client.pollOAuthHandoff(nonce, client.baseUrl, allowUnbound = false)
}

/** The role a session of the device's owner has. */
private const val OWNERS_ROLE = "SYSTEM_ADMIN"

const val SEEN_WAYS_KEY = "signin_ways_seen"

/** Kept for one device and one owner: of another, nothing was seen yet. Where [whose] can't say who that is, it fails: nothing is told or written. */
class StoredSeenWays(private val storage: SecureStorage, private val whose: suspend () -> String?) : SeenWays {
    override suspend fun read(): Set<String>? {
        val me = checkNotNull(whose()) { "whose device it is isn't known" }
        val lines = storage.get(SEEN_WAYS_KEY).getOrNull()?.lines() ?: return null
        return lines.drop(1).filter { it.isNotBlank() }.toSet().takeIf { lines.first() == me }
    }
    override suspend fun write(ids: Set<String>) {
        val me = checkNotNull(whose()) { "whose device it is isn't known" }
        storage.save(SEEN_WAYS_KEY, (listOf(me) + ids.sorted()).joinToString("\n"))
    }
}
