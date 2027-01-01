package ai.ciris.mobile.shared.auth

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * **HOW THE SIGN-IN SCREEN IS WIRED IN `CIRISApp`** (CSD-081). What each piece does is proved where it runs
 * (`LoginOutcomeTest`, `LoginSignInTest`, `LoginScreenDrawnTest`, `SignInWireTest`). No test composes the whole app, so
 * this reads that the screen's arm uses them, the trade `LaunchWiringTest` makes.
 */
class LoginWiringTest {
    private val code: String by lazy {
        val roots = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin")
        val f = roots.map { File(it, "ai/ciris/mobile/shared/CIRISApp.kt") }.firstOrNull { it.exists() }
            ?: error("CIRISApp.kt not found from ${File(".").absolutePath}")
        f.readLines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
    }

    /** What the app draws, and does, on the sign-in screen. */
    private val arm: String by lazy {
        between(code, "\n            Screen.Login -> {", "\n            Screen.Setup -> {")
    }

    private fun between(text: String, from: String, to: String): String {
        val at = text.indexOf(from)
        val end = text.indexOf(to, at + 1)
        assertTrue(at >= 0 && end > at, "'${from.trim()}' to '${to.trim()}' did not parse: the test is wrong, not the app")
        return text.substring(at + from.length, end)
    }

    private fun handler(name: String): String = between(arm, "\n                    $name = {", "\n                    },")

    @Test
    fun theButtonAndTheRecoveryCardStartTheSameSignIn() {
        // The card's way out used to open the account chooser and drop what it brought; on a computer it did nothing.
        for (press in listOf("onGoogleSignIn", "onChooseDifferentAccount")) assertTrue("$press = signInWithProvider," in arm, "$press is a sign-in of its own")
        val it = between(arm, "val signInWithProvider: () -> Unit = {", "\n                }")
        assertTrue("signInWithNativeProvider(googleSignInCallback)" in it && "signInInTheBrowser(browserProvider)" in it, "one of the two ways to a provider is not reached: $it")
        assertTrue("onGoogleSignInRequested(forceAccountChooser = true)" in arm, "the phone's sheet signs in as the last account without asking")
    }

    @Test
    fun everySignInGoesThroughTheOneThatIsPendingFromThePress() {
        assertEquals(3, Regex("""loginSignIn\.start\(withPassword = (?:true|false), first = """).findAll(arm).count(), "a phone's provider, the browser, a password")
        assertTrue("progress = loginSignIn.progress," in arm && "outcome = loginSignIn.outcome," in arm, "the screen draws something else")
    }

    @Test
    fun anEraseIsOutUntilTheAppHasStartedAgainOrTheScreenSaysWhatWentWrong() {
        val erase = handler("onResetSetup")
        assertTrue("loginSignIn.erase {" in erase && "coroutineScope.launch" !in erase, "an erase runs that the screen does not know of")
        // The session is ended in a job of its own: without waiting for it the buttons are back while the app is about to start again.
        val ends = Regex("""settingsViewModel\.logout \{""").findAll(erase).count()
        assertEquals(2 to 2, ends to Regex("""\}\.join\(\)""").findAll(erase).count(), "erased, and not erased")
    }

    @Test
    fun whatALastVisitLeftIsNotDrawnOnTheNext() {
        // "Setup is complete" stood over every later sign-in, whatever it was for (CIRISClient#701).
        val away = between(arm, "\n                DisposableEffect(Unit) {", "\n                }")
        for (left in listOf("justCompletedSetup = false", "setupNoticeKey = null", "loginSignIn.outcome = null")) assertTrue(left in away, "$left is not said when the screen goes")
    }

    @Test
    fun whoOwnsTheDeviceIsAskedAgainAfterASignInWithNoAnswer() {
        val asked = between(arm, "\n                LaunchedEffect(loginSignIn.unanswered) {", "\n                }")
        assertTrue("ownerSaid = null" in asked && "apiClient.readOwnerHint(apiClient.baseUrl)" in asked, asked)
    }

    @Test
    fun anErasedIphoneClosesAndAComputerStartsAgain() {
        // An iPhone's node went on running over the erased files, said the device was still owned, and the sign-in came back.
        val erase = handler("onResetSetup")
        val phone = between(erase, "if (ai.ciris.mobile.shared.platform.isIOS()) {\n", "} else if")
        assertTrue("closeAfterErase()" in phone && "startAgain" !in phone, phone)
        assertTrue("startAgain(stillRunning)" in between(erase, "} else if (ai.ciris.mobile.shared.platform.isDesktop()) {", "} else {"), erase)
    }

    @Test
    fun thePrivacyPolicyIsOpened() {
        assertTrue("openUrlInBrowser(ai.ciris.mobile.shared.ui.screens.PRIVACY_POLICY_URL)" in handler("onPrivacyPolicy"), "the link opens nothing")
    }
}
