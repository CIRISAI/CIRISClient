package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.NativeSignInResult
import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.bundleHas
import ai.ciris.mobile.shared.localization.Words
import ai.ciris.mobile.shared.models.OwnerHint

/**
 * What the last sign-in, or the last erase, left on the sign-in screen (CSD-081, `result`). One outcome is one line, each
 * under its own name; none is null, and every press that starts a sign-in or an erase makes it none.
 *
 * It says what happened and never guesses from words: the screen used to be handed one text and to look in it for
 * "connect", "cancel" and "missing at path", so a refusal in French read as "cannot connect", and an answer the app
 * could not read as a wrong password.
 */
sealed class LoginOutcome {
    /** The sentence, in the person's language. Null only where the device's own words stand for it ([Refused.own]). */
    abstract val words: Words?

    /** What is said, in the language the app speaks now. For a log, and for what is no page. */
    fun now(): String = words?.now() ?: (this as? Refused)?.own.orEmpty()

    /** The node said no, and why ([reasonId]). */
    data class Refused(
        override val words: Words?,
        val reasonId: String,
        /** What the node said itself, for a reason this app has no sentence for. */
        val own: String? = null,
    ) : LoginOutcome() {
        /** The one no with a way out: the account is not the one this device belongs to. */
        val wrongAccount: Boolean get() = reasonId == NO_LOCAL_IDENTITY
    }

    /**
     * No usable answer: none came, it could not be read, it broke (a 5xx), or it named no reason. Never drawn as a
     * refusal. [words] say more where more is known.
     */
    data class NoAnswer(override val words: Words = Words(LOGIN_NO_ANSWER)) : LoginOutcome()

    /** The provider signed in somebody who is not this device's owner, and the session was not kept. */
    data object NotLinked : LoginOutcome() {
        override val words: Words = Words(SIGNIN_NOT_LINKED_KEY)
    }

    /** An erase that did not complete, or one that left CIRIS running at an address. */
    data class ResetFailed(override val words: Words) : LoginOutcome()
}

/** `auth.oauth.no_local_identity` (403): the device has an owner, and this account is not linked to it. */
const val NO_LOCAL_IDENTITY = "auth.oauth.no_local_identity"

/** "No usable answer came." The line for every sign-in with no outcome of its own. */
const val LOGIN_NO_ANSWER = "mobile.login_no_answer"

/** "That sign-in did not work.": a refusal for a reason nobody here has words for, the node included. */
private const val DID_NOT_WORK = "mobile.session_sheet_failed"

/**
 * What a sign-in that threw leaves.
 *
 * A refusal is a 4xx with a reason id. The same id under a 5xx names what is broken (`auth.login.store_unavailable`): the
 * line may say so, and it is still no answer to the person who asked. An answer with no id says nothing here: the node
 * answers a body it could not read that way, in its own English.
 */
fun loginOutcomeOf(e: Throwable, known: (String) -> Boolean = ::bundleHas): LoginOutcome {
    val refusal = (e as? AnsweredError)?.refusal ?: e as? NodeRefusal
    val id = refusal?.reasonId ?: return LoginOutcome.NoAnswer()
    val sentence = Words(id).takeIf { known(id) }
    return when {
        // Kept until this device has an owner. The node said that with a 200; it is what became of the sign-in.
        id == HELD_UNTIL_OWNER -> LoginOutcome.Refused(Words(id), id)
        refusal.statusCode in 400..499 -> refusedFor(id, sentence, refusal.detail)
        else -> LoginOutcome.NoAnswer(sentence ?: Words(LOGIN_NO_ANSWER))
    }
}

/** A no: the [sentence] of its reason, else what the node [said] itself, else that the sign-in did not work. */
private fun refusedFor(id: String, sentence: Words?, said: String?): LoginOutcome.Refused {
    val own = said?.takeIf { sentence == null && it.isNotBlank() }
    return LoginOutcome.Refused(sentence ?: Words(DID_NOT_WORK).takeIf { own == null }, id, own)
}

/**
 * The reasons the node gives a 5xx for where it answers with a status. The hand-off of a browser sign-in carries every
 * failure as a 200, so there only the id tells a no from a breakdown.
 */
private val BROKE = setOf("auth.oauth.store_unavailable", "auth.oauth.provider_unavailable", "auth.oauth.exchange_failed")

/** What a sign-in in the browser leaves; null when it brought a session. */
fun loginOutcomeOf(result: BrowserSignInResult, known: (String) -> Boolean = ::bundleHas): LoginOutcome? = when (result) {
    is BrowserSignInResult.Collected -> null
    is BrowserSignInResult.Refused -> {
        val id = result.reasonId
        val sentence = Words(id).takeIf { known(id) }
        if (id in BROKE) LoginOutcome.NoAnswer(sentence ?: Words(LOGIN_NO_ANSWER)) else refusedFor(id, sentence, result.own)
    }
    // Kept until this device has an owner, as a phone's sign-in is.
    is BrowserSignInResult.Held -> LoginOutcome.Refused(Words(HELD_UNTIL_OWNER), HELD_UNTIL_OWNER)
    is BrowserSignInResult.TimedOut -> LoginOutcome.NoAnswer(Words("auth.browser_signin.timed_out"))
    // Not an expiry: the node never heard from the browser, so what is to be looked at is the browser, not the account.
    is BrowserSignInResult.BrowserNeverArrived -> LoginOutcome.NoAnswer(Words("auth.browser_signin.never_arrived"))
}

/** The codes of Google's sign-in on Android for an app or a Play Services it will not work with. */
private val GOOGLE_NOT_USABLE = setOf(10, 12500)
private val ANDROID_CODE = Regex("""^Sign-in failed: (\d+)$""")

/**
 * What the phone's own sheet leaves when it ended with an error: the sign-in never got as far as this device, so it is
 * said that it did not work and not that CIRIS gave no answer. What the phone says about it is a code or English text,
 * for the log.
 */
fun loginOutcomeOf(failed: NativeSignInResult.Error): LoginOutcome {
    val code = ANDROID_CODE.find(failed.message.trim())?.groupValues?.get(1)?.toIntOrNull()
    return LoginOutcome.NoAnswer(Words(if (code in GOOGLE_NOT_USABLE) "mobile.login_error_google_config" else DID_NOT_WORK))
}

/** A sign-in or an erase that is out, and what is said meanwhile. */
data class LoginProgress(
    /** With the name and password of the form; else with the provider. */
    val withPassword: Boolean,
    val words: Words,
    /** Not a sign-in: Erase everything runs ([LoginSignIn.erase]). */
    val erasing: Boolean = false,
)

/** The node answered who owns it: [hint], or that it names nobody (null). */
data class OwnerSaid(val hint: OwnerHint?)
