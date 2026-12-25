package ai.ciris.mobile.shared.auth

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **HOW THE LAUNCH IS WIRED IN `CIRISApp`** (CIRISClient#476, a phone's launch on 2026-12-13).
 *
 * Each rule below is proved where it can run (`TokenManagerHandshakeTest`, `SessionRetryTest`,
 * `TrustChipPollTest`); this pins that the app is wired to it. There is no Compose harness in this module, so it
 * reads the source, the trade `SignOutReachTest` makes.
 */
class LaunchWiringTest {

    private val app: String by lazy {
        val roots = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin")
        val f = roots.map { File(it, "ai/ciris/mobile/shared/CIRISApp.kt") }.firstOrNull { it.exists() }
            ?: error("CIRISApp.kt not found from ${File(".").absolutePath}")
        f.readText()
    }

    /** The source without its comments, so a rule cannot be satisfied (or broken) by prose. */
    private val code: String by lazy { app.lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n") }

    @Test
    fun theStoredSessionIsRenewedBeforeTheClientHoldsIt() {
        // The node revokes the session it renews. Put on the client first, it was sent by every read not keyed on
        // currentAccessToken into the renewal that revoked it ("not a live session token", two seconds on).
        val renew = code.indexOf("sessionRenewal.renewIfDue(storedToken)")
        val hold = code.indexOf("apiClient.setAccessToken(storedToken)")
        assertTrue(renew > 0 && hold > 0, "the launch's renewal or its hold did not parse: the test is wrong, not the app")
        assertTrue(renew < hold, "the launch puts the stored session on the client before renewing it")
        assertEquals(1, Regex("""apiClient\.setAccessToken\(storedToken\)""").findAll(code).count())
        assertTrue("if (renewed == null) apiClient.setAccessToken(storedToken)" in code, "a renewed session's predecessor is still put on the client")
    }

    @Test
    fun theLaunchMakesNoTrustReadOfItsOwn() {
        // The trust chip has one reader (TrustChipPoll, CSD-010 section 3), and no screen waits on attestation.
        assertFalse("getVerifyStatus" in code, "CIRISApp reads /v1/system/verify-status itself: the trust chip's reader is the one reader")
    }

    @Test
    fun anAiAssistantThatStaysSilentIsSaidAsThat() {
        // Thrown as any other failure, the app's own English ("the agent is folded into this node …") ended the error a
        // person reads when their AI assistant does not answer the node, in every language (NodeWaitBlockTest).
        val undecided = code.substringAfter("if (p.undetermined) {", "").substringBefore("commitGate(p, nh)")
        assertTrue(undecided.isNotBlank(), "the gate probe did not parse: the test is wrong, not the app")
        assertTrue("throw ai.ciris.mobile.shared.viewmodels.AssistantSilent(" in undecided, "the gate probe does not say that the AI assistant is silent")
    }

    @Test
    fun theClientIsKeptWithTheViewModelsThatHoldIt() {
        // A `remember` is rebuilt by an Activity recreated for a configuration change; the view models are not.
        assertTrue(
            "val apiClient = viewModel { ApiClientHolder(CIRISApiClient(nodeBaseUrl, accessToken)) }.client" in code,
            "the app's client is not kept in the view model store",
        )
        assertFalse(Regex("""remember\s*\{\s*CIRISApiClient\(""").containsMatchIn(code), "a client built in a remember does not survive a recreated screen")
    }

    @Test
    fun aBillingRefreshHasItsOwnWriterAndTheLaunchLooksAhead() {
        assertTrue("tokenManager.setOnBillingTokenRefreshed" in code, "a silent billing refresh has no writer: it would be dropped")
        val writer = code.substringAfter("tokenManager.setOnBillingTokenRefreshed").substringBefore("tokenManager.refreshBillingTokenIfStale")
        assertTrue("envFileUpdater.updateEnvWithToken(idToken)" in writer, "billing's writer does not write .env")
        assertFalse("nativeAuth" in writer, "billing's writer exchanges the token for a session")
        assertFalse("setAccessToken" in writer, "billing's writer replaces the session")
        assertTrue("tokenManager.refreshBillingTokenIfStale(" in code, "the launch does not renew a billing token already past its hour")
    }

    @Test
    fun aTokenThePathHasAlreadyExchangedIsNotExchangedAgain() {
        // Every hand-off to TokenManager from a sign-in that has just exchanged the token says so. The default
        // (exchange = true) asked the node for a second session and tripped .config_reload a second time.
        val handOffs = Regex("""tokenManager\.handleNewToken\(([^\n]*)\)""").findAll(code).map { it.groupValues[1] }.toList()
        assertTrue(handOffs.isNotEmpty(), "no handleNewToken call parsed: the test is wrong, not the app")
        assertTrue(handOffs.all { "exchange = false" in it }, "a sign-in path hands TokenManager a token to exchange again: $handOffs")
    }

    @Test
    fun everySessionPutOnTheClientIsAlsoGivenToTheHost() {
        // The host keeps a client of its own (purchases, the device attestation), fed only by onTokenUpdated.
        val sets = Regex("""apiClient\.setAccessToken\(([A-Za-z.]+)\)""").findAll(code).toList()
        // Four, and each says it: every way through the sign-in screen goes through the app's one `adoptSession`.
        assertTrue(sets.size >= 4, "only ${sets.size} setAccessToken calls parsed: the test is wrong, not the app")
        val missing = sets.filter { m ->
            val arg = m.groupValues[1]
            val near = code.substring((m.range.first - 600).coerceAtLeast(0), (m.range.last + 2600).coerceAtMost(code.length))
            "tellHost($arg)" !in near
        }.map { it.groupValues[1] }
        assertTrue(missing.isEmpty(), "a session is put on the client and never given to the host: $missing")
        // The host asks the device it started with, so it is told of that device's sessions and of no other's (CSD-084).
        assertEquals(
            listOf("\"\"", "session"), Regex("""onTokenUpdated\?\.invoke\(([^)]*)\)""").findAll(code).map { it.groupValues[1] }.toList(),
            "that a session is over, and otherwise nothing past tellHost",
        )
        assertTrue("if (apiClient.sessionMayGoTo(nodeRoutes.value, session)) onTokenUpdated?.invoke(session)" in code)
    }

    @Test
    fun theWizardIsPutBackToItsStartWhenItsRunIsOver() {
        // The wizard lives as long as the app. A device it left without an owner opens setup again after the hold, and
        // found the finished page of the run before: Open led back to it every time.
        val handOff = code.substringAfter("onSetupComplete = { session ->", "").substringBefore("onOwnerSignIn = {")
        val held = handOff.indexOf("val held = setupViewModel.state.value")
        val reset = handOff.indexOf("setupViewModel.resetState()")
        val leaves = handOff.indexOf("currentScreen = Screen.Startup")
        assertTrue(held > 0 && leaves > held, "the hand-off after setup did not parse: the test is wrong, not the app")
        assertTrue(reset in held..leaves, "the app leaves setup and the wizard keeps its finished run")
    }

    /** Sessions of other devices are kept in memory for the way back (CSD-084 section 2.0): never past a sign-out or a lock. */
    @Test
    fun theWayBackToADeviceIsNoWayRoundASignIn() {
        val kept = ai.ciris.mobile.shared.AppSessions().current.elsewhere
        kept.left("a", "s-a"); assertEquals(mapOf("a" to "s-a"), kept.signIns.toMap())
        kept.left("a", null); assertTrue(kept.signIns.isEmpty(), "signed out there")
        kept.left("a", "s-a"); kept.signedOut(); assertTrue(kept.signIns.isEmpty())
        // Login is up because the app was away, and the session is still in hand: leaving takes neither along.
        kept.left("b", "s-b"); assertFalse(kept.asks); kept.asksAgain(); kept.left("a", "s-a"); assertTrue(kept.signIns.isEmpty()); assertTrue(kept.asks)
        kept.signedIn(); kept.left("b", "s-b2"); assertEquals(mapOf("b" to "s-b2"), kept.signIns.toMap())

        val signOut = code.substringAfter("auth.SignOut(").substringBefore("toLogin = {")
        assertTrue(signOut.indexOf("elsewhere.signedOut()") in 0 until signOut.indexOf("staySignedIn.forget("), signOut)
        val back = code.substringAfter("Lifecycle.Event.ON_START -> {").substringBefore("else -> Unit")
        assertTrue("if (signInLock.wasAwayLong) appSession.elsewhere.signedOut()" in back && "appSession.elsewhere.asksAgain()" in back, back)
        assertEquals(2, Regex("""signInLock\.onInteractiveSignIn\(\)\s+appSession\.elsewhere\.signedIn\(\)""").findAll(code).count())
        assertTrue("if (asks && currentAccessToken != null) {" in back && "if (isSignedInSurface(currentScreen)) currentScreen = Screen.Login" in back, "Server connection open is no way round it: $back")
        assertEquals(1, Regex("""elsewhere\.signIns\[[^\]]+\] = """).findAll(code).count(), "a session is put there by left(), but for one entered with a device")
    }
}
