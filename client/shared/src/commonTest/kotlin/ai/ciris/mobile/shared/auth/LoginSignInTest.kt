package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.NativeSignInResult
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.localization.Words
import ai.ciris.mobile.shared.models.AuthResponse
import ai.ciris.mobile.shared.models.HeldHandoff
import ai.ciris.mobile.shared.models.OAuthHandoff
import ai.ciris.mobile.shared.models.OwnerHint
import ai.ciris.mobile.shared.models.UserInfo
import ai.ciris.mobile.shared.viewmodels.OwnerAnswer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Signing in from the sign-in screen, step by step (CSD-081 `with_provider`, `other_account`, `submit`). */
@OptIn(ExperimentalCoroutinesApi::class)
class LoginSignInTest {
    private val first = Words("mobile.status_signing_in", mapOf("provider" to "Google"))

    // ── One sign-in at a time ───────────────────────────────────────────────

    @Test
    fun itIsOutFromThePressUntilItsOutcome() = runTest {
        val signIn = LoginSignIn(this)
        val answer = CompletableDeferred<LoginOutcome?>()
        signIn.start(withPassword = false, first) {
            signIn.say(Words("mobile.status_waiting_agent"))
            answer.await()
        }
        assertEquals(LoginProgress(false, first), signIn.progress, "the press itself: nothing has run yet")
        runCurrent()
        assertEquals(LoginProgress(false, Words("mobile.status_waiting_agent")), signIn.progress)
        answer.complete(null)
        advanceUntilIdle()
        assertNull(signIn.progress)
        assertNull(signIn.outcome)
        assertEquals(0, signIn.unanswered)
    }

    @Test
    fun aSecondPressStartsNothing() = runTest {
        val signIn = LoginSignIn(this)
        val answer = CompletableDeferred<LoginOutcome?>()
        var started = 0
        signIn.start(withPassword = false, first) { started++; answer.await() }
        signIn.start(withPassword = true, first) { started++; null }
        runCurrent()
        assertEquals(1, started)
        assertEquals(LoginProgress(false, first), signIn.progress, "the first one is still the one that is out")
        answer.complete(null)
        advanceUntilIdle()
        signIn.start(withPassword = true, first) { started++; null }
        advanceUntilIdle()
        assertEquals(2, started, "after it, the next press is a new try")
    }

    @Test
    fun aNewTryTakesTheLastOutcomeAway() = runTest {
        val signIn = LoginSignIn(this, outcome = LoginOutcome.ResetFailed(Words("mobile.login_reset_failed")))
        assertEquals(LoginOutcome.ResetFailed(Words("mobile.login_reset_failed")), signIn.outcome, "what the last session left is said")
        signIn.start(withPassword = true, first) { LoginOutcome.NotLinked }
        assertNull(signIn.outcome)
        advanceUntilIdle()
        assertEquals(LoginOutcome.NotLinked, signIn.outcome)
        assertNull(signIn.progress)
    }

    /** `login.failed` and `login.refused`: the screen is back, and says which of the two it was. */
    @Test
    fun whatThrowsIsSaidAndTheScreenIsBack() = runTest {
        val signIn = LoginSignIn(this)
        signIn.start(withPassword = true, first) { throw NodeRefusal(HELD_UNTIL_OWNER, null, 200) }
        advanceUntilIdle()
        assertEquals(LoginOutcome.Refused(Words(HELD_UNTIL_OWNER), HELD_UNTIL_OWNER), signIn.outcome)
        assertNull(signIn.progress)
        assertEquals(0, signIn.unanswered, "an answer, so who owns the device is not asked again")

        signIn.start(withPassword = true, first) { error("Connection refused") }
        advanceUntilIdle()
        assertEquals(LoginOutcome.NoAnswer(), signIn.outcome)
        assertNull(signIn.progress)
        assertEquals(1, signIn.unanswered, "and after no answer it is")
    }

    /** Nothing was drawn while it ran, for up to half a minute on a computer, and every button could still be pressed. */
    @Test
    fun anEraseIsOutLikeASignInAndRunsOnce() = runTest {
        val signIn = LoginSignIn(this, outcome = LoginOutcome.NotLinked)
        val done = CompletableDeferred<LoginOutcome?>()
        var started = 0
        signIn.erase { started++; done.await() }
        assertEquals(LoginProgress(false, Words("mobile.data_erasing_all"), erasing = true), signIn.progress, "from the press")
        assertNull(signIn.outcome)
        signIn.erase { started++; null }
        signIn.start(withPassword = false, first) { started++; null }
        runCurrent()
        assertEquals(1, started, "neither a second erase nor a sign-in starts beside it")
        done.complete(null)
        advanceUntilIdle()
        assertNull(signIn.progress)
        assertNull(signIn.outcome)
    }

    @Test
    fun anEraseThatBreaksOffIsSaidToBeIncomplete() = runTest {
        val signIn = LoginSignIn(this)
        signIn.erase { error("a file is in use") }
        advanceUntilIdle()
        assertEquals(LoginOutcome.ResetFailed(Words("mobile.login_erase_all_not_complete")), signIn.outcome)
        assertNull(signIn.progress)
        assertEquals(0, signIn.unanswered, "it was no sign-in, so who owns the device is not asked again")
    }

    @Test
    fun anAppThatEndsLeavesNoOutcome() = runTest {
        val app: CoroutineScope = this + Job()
        val signIn = LoginSignIn(app)
        signIn.start(withPassword = true, first) { awaitCancellation() }
        runCurrent()
        app.cancel()
        advanceUntilIdle()
        assertNull(signIn.outcome, "being cancelled is not an answer that did not come")
        assertEquals(0, signIn.unanswered)
    }

    // ── The phone's own provider ────────────────────────────────────────────

    private class Phone(
        private val sheet: NativeSignInResult = PICKED,
        private val owner: OwnerAnswer = OwnerAnswer.Owned,
        private val notLinked: Boolean = false,
        private val exchange: () -> AuthResponse = { AuthResponse("sess:1", user = UserInfo("wa-1", "a@example.org", role = "OWNER")) },
    ) {
        /** What happened, in its order. */
        val did = mutableListOf<String>()
        suspend fun signIn(): LoginOutcome? = nativeSignIn(
            pick = { did += "sheet"; sheet },
            owner = { did += "asked whether it has an owner"; owner },
            toSetup = { did += "wizard with ${it.email}" },
            exchange = { did += "exchange"; exchange() },
            notLinked = { did += "checked $it"; notLinked },
            signedIn = { who, session -> did += "in as ${who.email} with $session" },
        )
    }

    @Test
    fun aDeviceWithAnOwnerTakesTheSignIn() = runTest {
        val phone = Phone()
        assertNull(phone.signIn())
        assertEquals(listOf("sheet", "asked whether it has an owner", "exchange", "checked OWNER", "in as a@example.org with sess:1"), phone.did)
    }

    @Test
    fun aDeviceWithNoOwnerTakesItIntoTheWizard() = runTest {
        val phone = Phone(owner = OwnerAnswer.FirstRun)
        assertNull(phone.signIn())
        assertEquals(listOf("sheet", "asked whether it has an owner", "wizard with a@example.org"), phone.did)
    }

    /** An owner whose device was slow to answer was sent to set it up again. */
    @Test
    fun noAnswerOpensNoWizardAndSendsNothing() = runTest {
        val phone = Phone(owner = OwnerAnswer.NotKnown("GET /v1/setup/status: Connection refused"))
        assertEquals(LoginOutcome.NoAnswer(), phone.signIn())
        assertEquals(listOf("sheet", "asked whether it has an owner"), phone.did)
    }

    /** A device over the network answers that question only to a caller on it; the sign-in itself is its answer. */
    @Test
    fun aDeviceThatWillNotSayIsAskedByTheSignIn() = runTest {
        val phone = Phone(owner = OwnerAnswer.Refused("auth.loopback_only", "403"))
        assertNull(phone.signIn())
        assertTrue("exchange" in phone.did, "${phone.did}")
    }

    @Test
    fun aSheetThatWasClosedLeavesTheScreenAsItWas() = runTest {
        val phone = Phone(sheet = NativeSignInResult.Cancelled)
        assertNull(phone.signIn())
        assertEquals(listOf("sheet"), phone.did)
    }

    @Test
    fun aSheetThatFailedIsSaid() = runTest {
        val phone = Phone(sheet = NativeSignInResult.Error("Sign-in failed: 7"))
        assertEquals(LoginOutcome.NoAnswer(Words("mobile.session_sheet_failed")), phone.signIn())
        assertEquals(listOf("sheet"), phone.did)
    }

    @Test
    fun aSessionThatIsNotTheOwnersIsNotKept() = runTest {
        val phone = Phone(notLinked = true)
        assertEquals(LoginOutcome.NotLinked, phone.signIn())
        assertFalse(phone.did.any { it.startsWith("in as") }, "${phone.did}")
    }

    @Test
    fun theDevicesRefusalReachesTheScreen() = runTest {
        val signIn = LoginSignIn(this)
        val phone = Phone(exchange = { throw NodeRefusal(HELD_UNTIL_OWNER, null, 200) })
        signIn.start(withPassword = false, first) { phone.signIn() }
        advanceUntilIdle()
        assertEquals(LoginOutcome.Refused(Words(HELD_UNTIL_OWNER), HELD_UNTIL_OWNER), signIn.outcome)
        assertFalse(phone.did.any { it.startsWith("in as") }, "${phone.did}")
    }

    // ── A computer's browser ────────────────────────────────────────────────

    @Test
    fun whatTheBrowserBringsIsCheckedAsAPhonesIs() = runTest {
        val roles = mutableListOf<String?>()
        val sessions = mutableListOf<String>()
        suspend fun signIn(result: BrowserSignInResult, notLinked: Boolean = false) =
            browserSignIn(collect = { result }, notLinked = { roles += it; notLinked }, signedIn = { sessions += it.accessToken })

        assertNull(signIn(BrowserSignInResult.Collected(OAuthHandoff("sess:1", role = "OWNER"))))
        assertNull(signIn(BrowserSignInResult.Collected(OAuthHandoff("sess:2"))), "a node that names no role")
        assertEquals(listOf("OWNER", null), roles)
        assertEquals(listOf("sess:1", "sess:2"), sessions)

        assertEquals(LoginOutcome.NotLinked, signIn(BrowserSignInResult.Collected(OAuthHandoff("sess:3")), notLinked = true))
        assertEquals(LoginOutcome.Refused(Words(HELD_UNTIL_OWNER), HELD_UNTIL_OWNER), signIn(BrowserSignInResult.Held(HeldHandoff("one-use"))))
        assertEquals(LoginOutcome.NoAnswer(Words("auth.browser_signin.timed_out")), signIn(BrowserSignInResult.TimedOut(180)))
        assertEquals(listOf("sess:1", "sess:2"), sessions, "and none of these is a session that is kept")
    }

    // ── What the screen asks for itself ─────────────────────────────────────

    /** `providers.failed` greyed the button with "not set up on this device", which the device had not said. */
    @Test
    fun aProviderIsOffOnlyWhereTheDeviceSaidSo() = runTest {
        assertTrue(providerOffered("google") { listOf("apple", "google") })
        assertFalse(providerOffered("google") { listOf("apple") })
        assertFalse(providerOffered("google") { emptyList() })
        assertTrue(providerOffered("google") { error("no answer") }, "a read that failed is not a no")
        assertFailsWith<CancellationException> { providerOffered("google") { throw CancellationException("the screen left") } }
    }

    /** A device that names nobody has answered; one that did not answer has not named nobody. */
    @Test
    fun whoOwnsItIsSaidOnlyWhereTheDeviceSaidIt() = runTest {
        val hint = OwnerHint(first_name = "Ada")
        assertEquals(OwnerSaid(hint), ownerOfThisDevice { OwnerSaid(hint) })
        assertEquals(OwnerSaid(null), ownerOfThisDevice { OwnerSaid(null) })
        assertNull(ownerOfThisDevice { error("no answer") })
        assertFailsWith<CancellationException> { ownerOfThisDevice { throw CancellationException("the screen left") } }
    }

    private companion object {
        val PICKED = NativeSignInResult.Success("id-token", "g-1", "a@example.org", "Ada", "google")
    }
}
