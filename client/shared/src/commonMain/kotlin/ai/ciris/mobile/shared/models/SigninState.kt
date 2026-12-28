package ai.ciris.mobile.shared.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `GET /v1/auth/signin-state` — what signing in would do on this node, RIGHT
 * NOW, asked before anyone tries (CIRISServer `src/auth/oauth.rs`, #439;
 * unauthenticated). CSD-081 reads [newIdentity] so the Login screen can say "a
 * new account would be refused here" before someone is refused, rather than
 * inferring it from the provider list and the owner hint (CIRISClient#110).
 *
 * Only the fields the card uses are modelled; the rest (`web_signin`,
 * `callback_base`, `exchange_query_key`, `caller_is_loopback`) are the browser
 * page's and are ignored.
 */
@Serializable
data class SigninState(
    val claimed: Boolean = false,
    val managed: Boolean = false,
    val providers: List<String> = emptyList(),
    /** `loopback_handoff` | `exchange_code`, per caller. */
    @SerialName("session_delivery")
    val sessionDelivery: String? = null,
    @SerialName("new_identity")
    val newIdentity: NewIdentityOutcome? = null,
    /**
     * Where a HELD sign-in is offered to this caller (CIRISServer#980, 0.6.8): the providers whose browser
     * sign-in stops after the provider's answer is verified (`GET /v1/auth/oauth/{provider}/login?app_nonce=…
     * &intent=hold`), with no user, session or claim. Empty for a caller not on the node's machine and for a
     * provider the node has no client for; absent on an older node. First run on a platform with no native
     * provider control offers sign-in from this list and nothing else (never from [providers]).
     */
    @SerialName("web_hold")
    val webHold: List<String> = emptyList(),
    /**
     * The browser sign-ins this caller can complete (CIRISServer#981, 0.7.10), for the sign-in screen: a provider the
     * node has everything for, and no other. Null on an older node.
     */
    @SerialName("web_login")
    val webLogin: List<String>? = null,
    /**
     * Which owner sign-in routes this node serves THIS caller (CIRISServer#992, CIRISClient#436): each true for a
     * loopback caller on a node that has it. Null on an older node, which has no `owner_signin` key: the client
     * then calls none of them. The capability gate; a 404 is only the defence behind it.
     */
    @SerialName("owner_signin")
    val ownerSignin: OwnerSigninOffer? = null,
) {
    /**
     * The one place that says which browser sign-ins the sign-in screen may draw: the node's `web_login`, and from an older
     * node its `web_hold`, which lists what it can complete too. Null: this node says neither.
     */
    val browserLogins: List<String>? get() = webLogin ?: webHold.takeIf { it.isNotEmpty() }
}

/** `owner_signin` of `GET /v1/auth/signin-state` (CIRISServer#992). */
@Serializable
data class OwnerSigninOffer(
    /** `POST /v1/auth/remember`, `/remember/session`, `/remember/forget`. */
    val remember: Boolean = false,
    /** `POST /v1/auth/oauth/link`. */
    val link: Boolean = false,
    /** `POST /v1/auth/owner/password`. */
    @SerialName("owner_password")
    val ownerPassword: Boolean = false,
)

/**
 * What an account this node has never seen would get: `claims_this_node`,
 * `admitted_as_observer` or `refused` (then [reasonId] is
 * `auth.oauth.no_local_identity` and [remedy] is the node's English).
 */
@Serializable
data class NewIdentityOutcome(
    val outcome: String,
    @SerialName("reason_id")
    val reasonId: String? = null,
    val remedy: String? = null,
) {
    val isRefused: Boolean get() = outcome == "refused"
}
