package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.auth.BrowserSignInResult
import ai.ciris.mobile.shared.auth.SeenWays
import ai.ciris.mobile.shared.auth.SignInWay
import ai.ciris.mobile.shared.auth.SignInWays
import ai.ciris.mobile.shared.auth.WaysAnswer
import ai.ciris.mobile.shared.auth.WaysApi
import ai.ciris.mobile.shared.auth.WaysOffer
import ai.ciris.mobile.shared.auth.collectBrowserSignIn
import ai.ciris.mobile.shared.auth.newAppNonce
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.errorForLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The list of the ways to sign in (CSD-154 `list`). */
sealed interface WaysList {
    /** This device has none, or the person isn't its owner, or the app isn't on it: nothing is drawn. */
    data object NotOffered : WaysList
    data object Loading : WaysList
    data object Unread : WaysList
    data class Loaded(val ways: SignInWays) : WaysList
    /** The device lists none, and the owner can still end everybody's sign-ins ([WaysOffer.endEverybody]). */
    data object NoList : WaysList
}

/** The question that is open (CSD-154 `ask`). */
sealed interface WaysAsk {
    /** [unknown]: it was told as new, and the person says it wasn't them. */
    data class Remove(val way: SignInWay, val unknown: Boolean = false) : WaysAsk
    data object Everybody : WaysAsk
    data class Password(val change: Boolean) : WaysAsk
}

/** What the last change came to: sentences of the bundle, or the device's reason. */
data class WaysSaid(
    val keys: List<String> = emptyList(), val reasonId: String? = null, val wrong: Boolean = false,
    /** The other sign-ins are still there, and [WaysToSignInViewModel.endOthers] stands beside the line. */
    val othersKept: Boolean = false,
)

/** The browser sign-in that is under way: whose, its address where no browser opened. */
data class WaysAdding(val provider: String, val url: String? = null)

/**
 * **The ways to sign in on this device** (CSD-154, CIRISServer#1064): seen, added, removed, and the other sign-ins ended.
 *
 * The list is the device's. After every change it is read again, and nothing is put in or taken out here.
 */
class WaysToSignInViewModel(
    private val api: WaysApi,
    private val seen: SeenWays,
    private val intervalMs: Long = 2_000,
    private val nonce: () -> String = ::newAppNonce,
) : ViewModel() {

    private val _list = MutableStateFlow<WaysList>(WaysList.NotOffered)
    val list: StateFlow<WaysList> = _list.asStateFlow()

    private val _offer = MutableStateFlow(WaysOffer())
    val offer: StateFlow<WaysOffer> = _offer.asStateFlow()

    private val _ask = MutableStateFlow<WaysAsk?>(null)
    val ask: StateFlow<WaysAsk?> = _ask.asStateFlow()

    private val _working = MutableStateFlow(false)
    /** A change is out. One at a time. */
    val working: StateFlow<Boolean> = _working.asStateFlow()

    private val _said = MutableStateFlow<WaysSaid?>(null)
    val said: StateFlow<WaysSaid?> = _said.asStateFlow()

    private val _adding = MutableStateFlow<WaysAdding?>(null)
    val adding: StateFlow<WaysAdding?> = _adding.asStateFlow()

    private val _news = MutableStateFlow<SignInWay?>(null)
    /** One this app hasn't seen before and the person didn't just add here: told until they answer. */
    val news: StateFlow<SignInWay?> = _news.asStateFlow()

    private var reading: Job? = null
    private var browser: Job? = null

    /** The owner's session is there: the list is read once, so that a new way is told wherever the person is. */
    fun sessionStarted() = read(null)

    /** The page is there: read again, what stands stays until then. */
    fun open() = read(null)

    /** [justAdded]: the provider the person added here a moment ago. */
    private fun read(justAdded: String?) {
        reading?.cancel()
        if (_list.value == WaysList.Unread) _list.value = WaysList.Loading
        reading = viewModelScope.launch {
            try {
                val offer = api.offer() ?: run { _list.value = WaysList.NotOffered; return@launch }
                _offer.value = offer
                if (!offer.list) { _list.value = WaysList.NoList; return@launch }
                if (_list.value == WaysList.NotOffered) _list.value = WaysList.Loading
                val ways = api.list()
                _list.value = WaysList.Loaded(ways)
                tell(ways, justAdded)
            } catch (e: CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                PlatformLogger.w(TAG, "the ways to sign in weren't read: reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
                // Not the owner's session, or no such route: nothing of this is theirs to see. Else it couldn't be read.
                _list.value = if (e.statusCode in listOf(401, 403, 404, 405)) WaysList.NotOffered else WaysList.Unread
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "the ways to sign in weren't read: ${errorForLog(e)}")
                _list.value = WaysList.Unread
            }
        }
    }

    private suspend fun tell(ways: SignInWays, justAdded: String?) {
        try {
            val ids = ways.links.map { it.id }.toSet()
            val known = seen.read()
            if (known == null) { seen.write(ids); _news.value = null; return }
            val unknown = ways.links.filter { it.id !in known }
            // Exactly the one they added: two of that provider at once, and both are told.
            val own = unknown.filter { it.provider == justAdded }.singleOrNull()
            if (own != null) seen.write(known + own.id)
            _news.value = (unknown - setOfNotNull(own)).firstOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "what was seen before isn't known: ${errorForLog(e)}")
        }
    }

    /** "That was me": it is known from here on, and the next one is told if there is one. */
    fun thatWasMe() {
        val way = _news.value ?: return
        viewModelScope.launch {
            try { seen.write(seen.read().orEmpty() + way.id) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                PlatformLogger.w(TAG, "it couldn't be kept that this one is known: ${errorForLog(e)}")
            }
            _news.value = null
            (_list.value as? WaysList.Loaded)?.let { tell(it.ways, null) }
        }
    }

    /** "That wasn't me": the question first. */
    fun thatWasntMe() { _news.value?.let { _ask.value = WaysAsk.Remove(it, unknown = true) } }

    fun askRemove(way: SignInWay) { if (!_working.value) _ask.value = WaysAsk.Remove(way) }
    fun askEverybody() { if (!_working.value) _ask.value = WaysAsk.Everybody }
    fun askPassword() { if (!_working.value) _ask.value = WaysAsk.Password(change = (_list.value as? WaysList.Loaded)?.ways?.password == true) }
    fun dismissAsk() { _ask.value = null }
    fun closeSaid() { _said.value = null }

    /** The question's yes. A password goes by [setPassword]. */
    fun confirm() {
        when (val a = _ask.value) {
            is WaysAsk.Remove -> change(emptyList(), kept = "mobile.signin_ways_remove_others_kept") { api.remove(a.way.id) }
            WaysAsk.Everybody -> change(listOf("mobile.signin_ways_out_all_done")) { api.endOthers(everybody = true) }
            else -> Unit
        }
    }

    fun endOthers() = change(listOf("mobile.signin_ways_out_else_done")) { api.endOthers(everybody = false) }

    /** [username] only with the first password: whoever signs in with a provider has no name they could type. A change leaves it out. */
    fun setPassword(password: String, username: String?) = change(emptyList(), kept = "mobile.signin_ways_password_others_kept") { api.password(password, username?.trim()?.takeIf { it.isNotEmpty() }) }

    /**
     * Another way, over the browser: the device verifies the person with the provider and holds it, and only then it is added.
     * [openBrowser] false: no browser took the address, and it is shown.
     */
    fun add(provider: String, openBrowser: (String) -> Boolean) {
        if (_working.value || provider !in _offer.value.add) return
        cancelAdd()
        _said.value = null
        val n = nonce()
        val url = api.holdUrl(provider, n)
        _adding.value = WaysAdding(provider, url.takeUnless { runCatching { openBrowser(url) }.getOrDefault(false) })
        browser = viewModelScope.launch {
            val r = collectBrowserSignIn(poll = { x, _ -> api.poll(x) }, nonce = n, intervalMs = intervalMs, allowUnbound = false)
            _adding.value = null
            when (r) {
                is BrowserSignInResult.Held -> added(provider) { api.add(provider, r.held.hold, null) }
                is BrowserSignInResult.Refused -> _said.value = WaysSaid(reasonId = r.reasonId, wrong = true)
                // It didn't come to an end in the browser; and a session instead of a hold isn't taken.
                else -> _said.value = WaysSaid(listOf("mobile.setup_you_signin_failed"), wrong = true)
            }
        }
    }

    /** The same from a phone's own sheet. */
    fun addWithToken(provider: String, idToken: String) = added(provider) { api.add(provider, null, idToken) }

    private fun added(provider: String, call: suspend () -> WaysAnswer) = change(emptyList(), provider, call = call)

    fun cancelAdd() { browser?.cancel(); browser = null; _adding.value = null }

    /** What the phone's own sheet said instead of a sign-in. */
    fun phoneSaidNo() { _said.value = WaysSaid(listOf("mobile.setup_you_signin_failed"), wrong = true) }

    /** [kept]: what is said where it was done and the other sign-ins stayed. */
    private fun change(done: List<String>, adds: String? = null, kept: String? = null, call: suspend () -> WaysAnswer) {
        if (_working.value) return
        _working.value = true
        _ask.value = null
        _said.value = null
        viewModelScope.launch {
            val a = try { call() } catch (e: CancellationException) { throw e } catch (e: Exception) { WaysAnswer.NoAnswer }
            try {
                when (a) {
                    is WaysAnswer.Done -> {
                        val ended = "mobile.signin_ways_out_else_done".takeIf { a.othersEnded == true && it !in done }
                        if (kept != null && a.othersEnded == false) _said.value = WaysSaid(listOf(kept), wrong = true, othersKept = true)
                        else (done + listOfNotNull(ended)).takeIf { it.isNotEmpty() }?.let { _said.value = WaysSaid(it) }
                    }
                    is WaysAnswer.Refused -> _said.value = WaysSaid(reasonId = a.reasonId, wrong = true)
                    WaysAnswer.NoAnswer -> _said.value = WaysSaid(listOf("mobile.invites_no_answer"), wrong = true)
                }
            } finally {
                _working.value = false
            }
            read(adds.takeIf { a is WaysAnswer.Done })
        }
    }

    /** Signed out: nothing of this owner's stays in memory. What was seen stays on the device, for them alone. */
    fun clearSessionState() {
        reading?.cancel(); cancelAdd()
        _list.value = WaysList.NotOffered; _offer.value = WaysOffer(); _ask.value = null; _said.value = null; _news.value = null
    }

    private companion object { const val TAG = "WaysToSignInVM" }
}
