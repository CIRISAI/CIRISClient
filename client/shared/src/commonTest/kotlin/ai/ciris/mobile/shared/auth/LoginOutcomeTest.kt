package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.NativeSignInResult
import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.localization.Words
import ai.ciris.mobile.shared.models.HeldHandoff
import ai.ciris.mobile.shared.models.OAuthHandoff
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * WHAT A SIGN-IN THAT BROUGHT NO SESSION IS SAID AS (CSD-081, `result`).
 *
 * The screen was handed one text and looked in it for "connect", "cancel" and "missing at path". So a refusal whose
 * sentence held one of them was said as "cannot connect", and an answer the app could not read as a wrong password.
 */
class LoginOutcomeTest {
    /** The reasons this test's bundle has a sentence for. */
    private val words = setOf(
        "auth.login.invalid_credentials", "auth.login.ambiguous_name", "auth.login.account_inactive",
        "auth.login.no_password_set", "auth.login.body_invalid", "auth.login.store_unavailable",
        "auth.oauth.native_token_invalid", NO_LOCAL_IDENTITY, "auth.oauth.owner_pending",
        "auth.oauth.provider_unavailable", "auth.oauth.store_unavailable",
    )

    private fun of(e: Throwable) = loginOutcomeOf(e) { it in words }
    private fun of(result: BrowserSignInResult) = loginOutcomeOf(result) { it in words }
    private fun body(id: String, error: String = "refused") = """{"error":"$error","reason_id":"$id"}"""

    /** The two routes throw two types; the person is told the same. */
    private fun answers(status: Int, body: String): List<Throwable> = listOf(
        NodeRefusal.fromBody(status, body),
        AnsweredError.of("Google auth failed: HTTP $status", status, body, carriedSession = false),
    )

    @Test
    fun aRefusalIsSaidByTheReasonTheNodeGave() {
        val refused = mapOf(
            "auth.login.invalid_credentials" to 401, "auth.login.no_password_set" to 401,
            "auth.login.account_inactive" to 403, "auth.login.ambiguous_name" to 409, "auth.login.body_invalid" to 400,
            "auth.oauth.native_token_invalid" to 401, NO_LOCAL_IDENTITY to 403, "auth.oauth.owner_pending" to 409,
        )
        for ((id, status) in refused) for (e in answers(status, body(id))) {
            assertEquals(LoginOutcome.Refused(Words(id), id), of(e), "$status $id from ${e::class.simpleName}")
        }
    }

    /** Words a refusal happens to hold are not what it means. */
    @Test
    fun theTextOfAnAnswerIsNeverReadForWhatItMeans() {
        for (text in listOf("cannot connect to the account", "cancel", "the user was cancelled", "missing at path: $", "HTTP 401", "network")) {
            for (e in answers(401, body("auth.login.invalid_credentials", text))) {
                assertEquals(LoginOutcome.Refused(Words("auth.login.invalid_credentials"), "auth.login.invalid_credentials"), of(e), text)
            }
        }
    }

    @Test
    fun aReasonWithoutASentenceHereIsSaidInTheNodesOwnWords() {
        val id = "auth.login.some_new_reason"
        for (e in answers(403, body(id, "Accounts of this kind sign in with a key."))) {
            val said = of(e)
            assertEquals(LoginOutcome.Refused(null, id, own = "Accounts of this kind sign in with a key."), said)
            assertEquals("Accounts of this kind sign in with a key.", said.now())
        }
        for (e in answers(403, """{"reason_id":"$id"}""")) {
            assertEquals(LoginOutcome.Refused(Words("mobile.session_sheet_failed"), id), of(e), "with no words at all it still says that it did not work")
        }
    }

    @Test
    fun noUsableAnswerIsNotDrawnAsARefusal() {
        val nothing = LoginOutcome.NoAnswer(Words(LOGIN_NO_ANSWER))
        assertEquals(nothing, of(IllegalStateException("Failed to connect to /127.0.0.1:4243")))
        assertEquals(nothing, of(IllegalArgumentException("Field 'access_token' is required for type AuthResponse, but it was missing at path: $")))
        for (e in answers(400, """{"error":"bad request"}""") + answers(401, "") + answers(403, "<html>") + answers(500, "") + answers(502, "Bad Gateway")) {
            assertEquals(nothing, of(e), "${e.message}")
        }
    }

    /** A breakdown may name what broke. It is still no answer to the person who asked. */
    @Test
    fun aBreakdownNamesItsCauseAndStaysNoAnswer() {
        for ((id, status) in mapOf("auth.login.store_unavailable" to 503, "auth.oauth.provider_unavailable" to 501)) {
            for (e in answers(status, body(id))) assertEquals(LoginOutcome.NoAnswer(Words(id)), of(e), "$status $id")
        }
        for (e in answers(503, body("auth.some_new_breakdown"))) assertEquals(LoginOutcome.NoAnswer(), of(e))
    }

    @Test
    fun onlyTheWrongAccountOpensTheWayOut() {
        assertTrue(LoginOutcome.Refused(Words(NO_LOCAL_IDENTITY), NO_LOCAL_IDENTITY).wrongAccount)
        for (id in words - NO_LOCAL_IDENTITY) assertFalse(LoginOutcome.Refused(Words(id), id).wrongAccount, id)
    }

    @Test
    fun aSignInKeptUntilThisDeviceHasAnOwnerIsSaidAsThat() {
        // The node answers it with a 200 and no session; the client makes a refusal of it (heldInsteadOfSession).
        val kept = LoginOutcome.Refused(Words(HELD_UNTIL_OWNER), HELD_UNTIL_OWNER)
        assertEquals(kept, of(NodeRefusal(HELD_UNTIL_OWNER, null, 200)))
        assertEquals(kept, of(BrowserSignInResult.Held(HeldHandoff(hold = "one-use"))), "a browser's is said as a phone's: it was said to be an invalid link")
    }

    @Test
    fun aBrowsersEndIsSaidAsWhatItIs() {
        assertNull(of(BrowserSignInResult.Collected(OAuthHandoff("sess"))), "a session is no outcome to say")
        assertEquals(LoginOutcome.Refused(Words(NO_LOCAL_IDENTITY), NO_LOCAL_IDENTITY), of(BrowserSignInResult.Refused(NO_LOCAL_IDENTITY)))
        assertEquals(
            LoginOutcome.Refused(Words("mobile.session_sheet_failed"), "auth.oauth.some_new_reason"),
            of(BrowserSignInResult.Refused("auth.oauth.some_new_reason")), "an id is never drawn",
        )
        val own = "Accounts of this kind sign in with a key."
        assertEquals(
            LoginOutcome.Refused(null, "auth.oauth.some_new_reason", own),
            of(BrowserSignInResult.Refused("auth.oauth.some_new_reason", own)), "the node's own words, where there is no sentence",
        )
        assertEquals(LoginOutcome.Refused(Words(NO_LOCAL_IDENTITY), NO_LOCAL_IDENTITY), of(BrowserSignInResult.Refused(NO_LOCAL_IDENTITY, own)))
        // The hand-off is a 200 whatever it carries, so only the id tells a breakdown from a no.
        assertEquals(LoginOutcome.NoAnswer(Words("auth.oauth.store_unavailable")), of(BrowserSignInResult.Refused("auth.oauth.store_unavailable")))
        assertEquals(LoginOutcome.NoAnswer(), of(BrowserSignInResult.Refused("auth.oauth.exchange_failed")), "a breakdown without a sentence here")
        assertEquals(LoginOutcome.NoAnswer(Words("auth.browser_signin.timed_out")), of(BrowserSignInResult.TimedOut(180)))
        assertEquals(LoginOutcome.NoAnswer(Words("auth.browser_signin.never_arrived")), of(BrowserSignInResult.BrowserNeverArrived(120)))
    }

    /** Google's code and Apple's English text are for the log. */
    @Test
    fun whatThePhonesSheetSaysIsNotDrawn() {
        for (code in listOf(10, 12500)) {
            assertEquals(LoginOutcome.NoAnswer(Words("mobile.login_error_google_config")), loginOutcomeOf(NativeSignInResult.Error("Sign-in failed: $code")))
        }
        for (text in listOf("Sign-in failed: 7", "Sign-in failed: 101", "The operation couldn’t be completed. (com.apple.AuthenticationServices.AuthorizationError error 1000.)", "")) {
            assertEquals(LoginOutcome.NoAnswer(Words("mobile.session_sheet_failed")), loginOutcomeOf(NativeSignInResult.Error(text)), text)
        }
    }
}
