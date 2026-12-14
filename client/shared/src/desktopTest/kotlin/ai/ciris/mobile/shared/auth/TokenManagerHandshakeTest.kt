package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.platform.TokenHandshake
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **ONE STALE BILLING TOKEN IS ANSWERED ONCE, AND NEVER WITH A NEW SESSION** (CIRISClient#476).
 *
 * A phone's launch on 2026-12-13 (agent 3.0.9, client 0.6.11): the agent's billing check answered 401 at
 * 23:10:40 and wrote `.token_refresh_needed`. The client then signed in to Google silently TWICE
 * (`POST /v1/auth/native/google` at 23:10:47.902 and 23:10:52.798), minted two sessions over an owner session
 * renewed fourteen seconds before, and wrote `.config_reload` twice; the second carried the token the first had
 * already written. Two askers (the credits read's 401 and the signal file's watcher) each started a refresh,
 * and every refresh took the session's path. And the token had been past its hour since before the launch.
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalEncodingApi::class)
class TokenManagerHandshakeTest {

    private var nowMs = 1_800_000_000_000L

    private fun jwt(expiresInSeconds: Long, salt: String = "a"): String {
        val exp = nowMs / 1000 + expiresInSeconds
        val header = Base64.UrlSafe.encode("""{"alg":"none"}""".encodeToByteArray()).trimEnd('=')
        val payload = Base64.UrlSafe.encode("""{"exp":$exp,"jti":"$salt"}""".encodeToByteArray()).trimEnd('=')
        return "$header.$payload.sig"
    }

    /** A token manager wired as CIRISApp wires it: a silent path, the session's exchange, billing's writer. */
    private inner class Wired(scope: kotlinx.coroutines.CoroutineScope, silent: suspend () -> SilentSignInResult) {
        var silentAsks = 0
        val exchanged = mutableListOf<String>()
        val written = mutableListOf<String>()
        val tm = TokenManager(scope, nowMs = { nowMs }).also { tm ->
            tm.setSilentSignInCallback { silentAsks++; silent() }
            tm.setOnTokenRefreshed { idToken, _ -> exchanged += idToken }
            tm.setOnBillingTokenRefreshed { idToken, _ -> written += idToken }
        }
    }

    @Test
    fun two_askers_for_one_stale_billing_token_are_one_sign_in_and_one_write() = runTest {
        val fresh = jwt(3600)
        val google = CompletableDeferred<SilentSignInResult>()
        val w = Wired(backgroundScope) { google.await() }

        // The credits read's 401, then the signal file's watcher, while Google has not answered the first.
        w.tm.onBillingCredentialRejected()
        w.tm.onBillingCredentialRejected()
        runCurrent()
        assertEquals(1, w.silentAsks, "the second asker waits on the first's sign-in")

        google.complete(SilentSignInResult.Success(fresh, provider = "google"))
        runCurrent()
        assertEquals(1, w.silentAsks, "and is answered by it: no second sign-in")
        assertEquals(listOf(fresh), w.written, ".env is written once, .config_reload tripped once")

        // The agent has not re-read .env yet, and the credits read says 401 again five seconds later.
        nowMs += 5_000
        w.tm.onBillingCredentialRejected()
        runCurrent()
        assertEquals(1, w.silentAsks, "a billing ask inside the settle window is answered by the refresh just done")
        assertEquals(1, w.written.size)
        assertFalse(w.tm.billingCredentialStale.value)
    }

    @Test
    fun a_billing_ask_after_the_settle_window_is_a_new_refresh() = runTest {
        val w = Wired(backgroundScope) { SilentSignInResult.Success(jwt(3600, salt = "n$nowMs"), provider = "google") }

        w.tm.onBillingCredentialRejected()
        runCurrent()
        nowMs += TokenManager.REFRESH_SETTLES_MS
        w.tm.onBillingCredentialRejected()
        runCurrent()

        assertEquals(2, w.silentAsks, "a refusal the last refresh did not cure is asked about again")
        assertEquals(2, w.written.size)
    }

    @Test
    fun a_refresh_whose_token_has_run_out_answers_nothing() = runTest {
        // The provider handed back a token with a minute left: it cannot answer the next ask.
        val w = Wired(backgroundScope) { SilentSignInResult.Success(jwt(60, salt = "n$nowMs"), provider = "google") }

        w.tm.onBillingCredentialRejected()
        runCurrent()
        nowMs += 5_000
        w.tm.onBillingCredentialRejected()
        runCurrent()

        assertEquals(2, w.silentAsks)
    }

    @Test
    fun a_billing_refresh_writes_the_token_and_mints_no_session() = runTest {
        val fresh = jwt(3600)
        val w = Wired(backgroundScope) { SilentSignInResult.Success(fresh, provider = "google") }

        w.tm.onBillingCredentialRejected()
        runCurrent()

        assertEquals(listOf(fresh), w.written, "billing's token goes where the agent reads it")
        assertTrue(w.exchanged.isEmpty(), "and is not exchanged for a session: the owner's session is not billing's")
        assertEquals(fresh, w.tm.currentToken.value)
    }

    @Test
    fun a_billing_refresh_does_not_say_the_session_is_back() = runTest {
        val w = Wired(backgroundScope) { SilentSignInResult.Success(jwt(3600), provider = "google") }
        var silentWorks = false
        w.tm.setSilentSignInCallback {
            if (silentWorks) SilentSignInResult.Success(jwt(3600), provider = "google") else SilentSignInResult.NeedsInteractiveLogin(4)
        }
        w.tm.setSessionCheck { false }
        w.tm.on401Error()
        runCurrent()
        assertTrue(w.tm.needsInteractiveLogin.value, "precondition: the session needs a person")

        silentWorks = true
        w.tm.onBillingCredentialRejected()
        runCurrent()

        assertTrue(w.tm.needsInteractiveLogin.value, "no session was minted, so the session still needs a person")
        assertFalse(w.tm.billingCredentialStale.value)
    }

    @Test
    fun a_session_refresh_is_still_exchanged_even_right_after_a_billing_one() = runTest {
        val w = Wired(backgroundScope) { SilentSignInResult.Success(jwt(3600), provider = "google") }
        w.tm.setSessionCheck { false }

        w.tm.onBillingCredentialRejected()
        runCurrent()
        w.tm.on401Error()
        runCurrent()

        assertEquals(2, w.silentAsks, "the session's refresh is not answered by billing's")
        assertEquals(1, w.exchanged.size, "the session's path is the one that exchanges")
        assertEquals(1, w.written.size)
    }

    @Test
    fun a_billing_token_past_its_hour_is_renewed_at_launch() = runTest {
        val fresh = jwt(3600)
        val w = Wired(backgroundScope) { SilentSignInResult.Success(fresh, provider = "google") }
        val env = "OPENAI_API_BASE=https://llm01.ciris-services-1.ai/v1\n${TokenHandshake.GOOGLE_TOKEN_VAR}=\"${jwt(-7200, salt = "old")}\"\n"

        assertTrue(w.tm.refreshBillingTokenIfStale(TokenHandshake.billingTokenIn(env)))

        assertEquals(1, w.silentAsks)
        assertEquals(listOf(fresh), w.written, "written before the agent is refused with the old one")
        assertTrue(w.exchanged.isEmpty())

        // The agent's own 401 for the old token, seconds later, finds the refresh already done.
        nowMs += 13_000
        w.tm.onBillingCredentialRejected()
        runCurrent()
        assertEquals(1, w.silentAsks)
    }

    @Test
    fun a_billing_token_with_time_left_is_not_renewed_at_launch() = runTest {
        val w = Wired(backgroundScope) { SilentSignInResult.Success(jwt(3600), provider = "google") }

        assertFalse(w.tm.refreshBillingTokenIfStale(jwt(1800, salt = "good")))
        assertFalse(w.tm.refreshBillingTokenIfStale(null), "no token in .env: nothing to renew")
        assertFalse(w.tm.refreshBillingTokenIfStale("sk-byok-key"), "not a provider token: not this check's to judge")
        assertFalse(w.tm.refreshBillingTokenIfStale("eyJhbGciOiJSUzI1NiJ9.not-base64!.sig"), "unreadable: not judged")

        assertEquals(0, w.silentAsks)
    }

    @Test
    fun the_launch_check_raises_nothing_where_no_silent_path_answers() = runTest {
        val w = Wired(backgroundScope) { SilentSignInResult.NeedsInteractiveLogin(4) }

        assertTrue(w.tm.refreshBillingTokenIfStale(jwt(-60)))

        assertFalse(w.tm.billingCredentialStale.value, "nobody was refused yet: the agent's own 401 decides, as before")
        assertFalse(w.tm.needsInteractiveLogin.value)
        assertNull(w.tm.sessionEndReason.value)
    }

    @Test
    fun the_billing_token_is_read_from_env_under_either_name_without_its_quotes() {
        assertEquals("tok-g", TokenHandshake.billingTokenIn("# c\nA=1\n${TokenHandshake.GOOGLE_TOKEN_VAR}=\"tok-g\"\n"))
        assertEquals("tok-a", TokenHandshake.billingTokenIn("${TokenHandshake.APPLE_TOKEN_VAR}='tok-a'\n"))
        assertEquals("tok-g", TokenHandshake.billingTokenIn("${TokenHandshake.APPLE_TOKEN_VAR}=tok-a\n${TokenHandshake.GOOGLE_TOKEN_VAR}=tok-g"))
        assertNull(TokenHandshake.billingTokenIn("OPENAI_API_KEY=sk-x\n${TokenHandshake.GOOGLE_TOKEN_VAR}=\"\"\n"))
        assertNull(TokenHandshake.billingTokenIn(null))
    }
}
