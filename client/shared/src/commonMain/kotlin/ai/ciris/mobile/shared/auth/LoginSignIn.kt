package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.NativeSignInResult
import ai.ciris.mobile.shared.backend.BackendHold
import ai.ciris.mobile.shared.localization.Words
import ai.ciris.mobile.shared.models.AuthResponse
import ai.ciris.mobile.shared.models.OAuthHandoff
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.wordsForLog
import ai.ciris.mobile.shared.viewmodels.OwnerAnswer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Signing in from the sign-in screen (CSD-081 `with_provider`, `other_account`, `submit`).
 *
 * One sign-in at a time, and it is out from the press until the session is in or its outcome is said: the screen draws
 * its progress and nothing else. It is the app's and not the screen's, because it outlives the screen: Server connection
 * opens from under a computer's browser sign-in.
 */
class LoginSignIn(private val scope: CoroutineScope, outcome: LoginOutcome? = null) {
    /** The sign-in, or the erase, that is out. */
    var progress by mutableStateOf<LoginProgress?>(null)
        private set

    /** What the last sign-in or erase left. */
    var outcome by mutableStateOf(outcome)

    /** How many sign-ins brought no answer. After each the screen asks again who owns this device. */
    var unanswered by mutableStateOf(0)
        private set

    /**
     * Start one, unless one is out. [first] is said until [run] says more ([say]). [run] returns what the sign-in left, or
     * null where it brought the person on (a session, the wizard) or the person closed the provider's sheet.
     */
    fun start(withPassword: Boolean, first: Words, run: suspend () -> LoginOutcome?) = start(LoginProgress(withPassword, first), run)

    /**
     * Erase everything on this device ([run]), out like a sign-in: from the press until it is done or its outcome is said, and
     * nothing else starts meanwhile. On a computer it asks a running CIRIS to stop first, for up to half a minute, and the
     * screen stood there as if nothing had been pressed. An erase that breaks off is not known to be complete, and that is said.
     */
    fun erase(run: suspend () -> LoginOutcome?) = start(LoginProgress(withPassword = false, Words("mobile.data_erasing_all"), erasing = true)) {
        try {
            run()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.e(TAG, "the erase broke off: ${errorForLog(e)}")
            BackendHold.release() // held for the erase, on a computer: CIRIS may be started again
            LoginOutcome.ResetFailed(Words("mobile.login_erase_all_not_complete"))
        }
    }

    private fun start(first: LoginProgress, run: suspend () -> LoginOutcome?) {
        if (progress != null) return
        outcome = null
        progress = first
        scope.launch {
            val left = try {
                run()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "sign-in failed: ${errorForLog(e)}")
                loginOutcomeOf(e)
            } finally {
                progress = null
            }
            outcome = left
            if (left is LoginOutcome.NoAnswer) unanswered++
        }
    }

    /** The next line of the progress. */
    fun say(words: Words) {
        progress = progress?.copy(words = words)
    }
}

/**
 * A sign-in with the phone's own provider: its sheet ([pick]), then the device.
 *
 * A device that has been set up takes the sign-in, one with no owner takes it into the wizard ([toSetup]). Which of the
 * two it is, the device says ([owner]). NO ANSWER IS NEITHER: it used to open the wizard, so an owner whose device was
 * slow was sent to set it up again. A device that will not tell a caller over the network is asked by the sign-in itself.
 */
suspend fun nativeSignIn(
    pick: suspend () -> NativeSignInResult,
    owner: suspend () -> OwnerAnswer,
    toSetup: (NativeSignInResult.Success) -> Unit,
    exchange: suspend (NativeSignInResult.Success) -> AuthResponse,
    notLinked: suspend (role: String?) -> Boolean,
    signedIn: suspend (NativeSignInResult.Success, session: String) -> Unit,
): LoginOutcome? {
    val picked = when (val result = pick()) {
        is NativeSignInResult.Success -> result
        is NativeSignInResult.Error -> {
            PlatformLogger.w(TAG, "the provider's sheet ended with an error: ${wordsForLog(result.message)}")
            return loginOutcomeOf(result)
        }
        // Closed by the person: the screen is as it was before the press.
        NativeSignInResult.Cancelled -> return null
    }
    when (val said = owner()) {
        OwnerAnswer.FirstRun -> {
            toSetup(picked)
            return null
        }
        is OwnerAnswer.NotKnown -> {
            PlatformLogger.w(TAG, "no answer to whether this device has an owner: ${wordsForLog(said.detail)}")
            return LoginOutcome.NoAnswer()
        }
        OwnerAnswer.Owned, is OwnerAnswer.Refused -> Unit
    }
    val answer = exchange(picked)
    if (notLinked(answer.user.role)) return LoginOutcome.NotLinked
    signedIn(picked, answer.access_token)
    return null
}

/** A sign-in in the browser, for a device with no provider sheet of its own ([collect]: [collectBrowserSignIn]). */
suspend fun browserSignIn(
    collect: suspend () -> BrowserSignInResult,
    notLinked: suspend (role: String?) -> Boolean,
    signedIn: suspend (OAuthHandoff) -> Unit,
): LoginOutcome? {
    val result = collect()
    val brought = result as? BrowserSignInResult.Collected
    if (brought == null) {
        PlatformLogger.w(TAG, "the browser brought no session: ${result.forTheLog()}")
        return loginOutcomeOf(result)
    }
    if (notLinked(brought.handoff.role.ifBlank { null })) return LoginOutcome.NotLinked
    signedIn(brought.handoff)
    return null
}

/** Without what a held sign-in carries: its one-use value and the provider's token are secrets. */
private fun BrowserSignInResult.forTheLog(): String = when (this) {
    is BrowserSignInResult.Refused -> "refused, $reasonId"
    is BrowserSignInResult.Held -> "held until this device has an owner"
    is BrowserSignInResult.TimedOut ->
        "nothing came in ${waitedSeconds}s. After a sign-in that worked, the tab was probably an old one, opened without ?app_nonce="
    is BrowserSignInResult.BrowserNeverArrived -> "the node never saw the browser in ${waitedSeconds}s"
    is BrowserSignInResult.Collected -> "a session"
}

/**
 * Is the button of [provider] on? Off only when the device ANSWERED and does not offer it. A read that failed is not a no:
 * the button stays, and the sign-in itself says that no answer came.
 */
suspend fun providerOffered(provider: String, read: suspend () -> List<String>): Boolean =
    answerOrNull("which sign-ins this device offers", read)?.contains(provider) ?: true

/** Who owns this device, or null while it has not said. */
suspend fun ownerOfThisDevice(read: suspend () -> OwnerSaid): OwnerSaid? = answerOrNull("who owns this device", read)

private suspend fun <T : Any> answerOrNull(what: String, read: suspend () -> T): T? = try {
    read()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    PlatformLogger.i(TAG, "no answer to $what: ${errorForLog(e)}")
    null
}

private const val TAG = "LoginSignIn"
