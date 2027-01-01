package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.ContactRequestsApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.ContactRequest
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.ui.screens.isInviteRouteMissing
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What People knows about contact requests (CSD-109 §2's states). */
sealed interface ContactRequestsRead {
    data object NotAsked : ContactRequestsRead
    data object Loading : ContactRequestsRead
    /** A bare 404: a node older than 0.5.237. Nothing is drawn; never "no requests". */
    data object NotOnThisNode : ContactRequestsRead
    /**
     * [requests] and [ignored] are the newest this page keeps, at most [ContactRequestsViewModel.KEEP] of each. [total]
     * and [ignoredTotal] are how many there are, which is what the page says where it draws fewer (CSD-109 section 2.3).
     */
    data class Loaded(
        val requests: List<ContactRequest>,
        val ignored: List<ContactRequest>,
        val total: Int = requests.size,
        val ignoredTotal: Int = ignored.size,
        /** The device answers for all of them at once (`contacts:requests_paged`): "Ignore all", and bringing them back. */
        val answersForAll: Boolean = false,
    ) : ContactRequestsRead
    data class Failed(val refusal: NodeRefusal?, val detail: String?) : ContactRequestsRead
}

/** What just happened, said once. */
enum class ContactRequestNotice {
    /** The node answered the add without a `reason_id`: you are each other's contacts. */
    ACCEPTED,
    /** A 2xx with a `reason_id` (CSD-005's pending row): not contacts yet. */
    ACCEPT_PENDING,
    IGNORED,
    UNIGNORED,
    /** An unproven invitation: accepted behind its own confirm, declined in one step. */
    UNPROVEN_ACCEPTED,
    UNPROVEN_DECLINED,
    /** "Ignore all", and its way back: how many is [ContactRequestsViewModel.forAll]. */
    IGNORED_ALL,
    BROUGHT_BACK,
}

/**
 * **Contact requests** (CSD-109): who added this owner by code and has not
 * been added back, with Accept (behind a confirm) and Ignore (private,
 * reversible), and the ignored ones with Un-ignore.
 *
 * The node has no push for requests; they arrive by replication 10–30 s after
 * the other person acts. So People reads on open, after each answer, and every
 * [pollMs] while it is on screen ([startPolling] / [stopPolling]).
 *
 * The model is the app's and what it holds is a visit's: each time People opens it has asked nothing yet, so no row, no
 * open sheet and no outcome line of an earlier visit is drawn (CIRISClient#701).
 */
class ContactRequestsViewModel(
    private val api: ContactRequestsApi,
    private val nodeUrl: () -> String,
    /** A request became a contact: People's own list re-reads. */
    private val onAccepted: () -> Unit = {},
    private val pollMs: Long = POLL_MS,
    private val wait: suspend (ms: Long) -> Unit = { delay(it) },
    /** The app's one open per contact: accepting sends or joins the request to chat, as an add does (CIRISClient#646). */
    private val opens: ContactOpens? = null,
    /** What a read of this page brought: who wants to connect is known on every page ([WaitingRequestsViewModel]). */
    private val onListed: (List<ContactRequest>, List<ai.ciris.mobile.shared.models.federation.InboxInvite>, Int) -> Unit = { _, _, _ -> },
    /**
     * The device names `contacts:requests_paged`, read at each ask: then the page asks for as many as it draws, and
     * offers the answers for all of them (CSD-109 section 2.3). Elsewhere it reads the whole list, as before.
     */
    private val paged: () -> Boolean = { false },
) : ViewModel() {

    companion object {
        private const val TAG = "ContactRequestsVM"
        const val POLL_MS = 15_000L
        /**
         * Somebody who is no contact can only ask, so a request is what a stranger can send in any number (Eric,
         * 2026-12-30: "no freezing just a number and some options to address"). The page draws [SHOWN] rows, [MORE] more
         * at a press, and keeps [KEEP] at most, however many wait: the rest is a number.
         */
        const val SHOWN = 3
        const val MORE = 10
        const val KEEP = 200

        /** The newest [KEEP] of [all]. */
        internal fun newest(all: List<ContactRequest>): List<ContactRequest> = all.sortedByDescending { it.requestedAt.orEmpty() }.take(KEEP)
        private const val SLOW_MS = 5_000L

        /** "That change was not made.": what is said where the node gave no reason of its own. */
        const val NOT_MADE = "mobile.community_act_failed"
    }

    /** Advanced by [clearSessionState] and [nodeChanged]; a publish after an await re-checks it. */
    private var epoch: Long = 0L

    /** Advanced each time People opens ([startPolling]): what an earlier visit asked, or was told, is not drawn in this one. */
    private var visit: Long = 0L

    /** Advanced per read, so an answer to an older ask, from before an answer the person gave, is dropped for the newer one. */
    private var reads: Long = 0L

    private val _read = MutableStateFlow<ContactRequestsRead>(ContactRequestsRead.NotAsked)
    val read: StateFlow<ContactRequestsRead> = _read.asStateFlow()

    private val _shown = MutableStateFlow(SHOWN)
    /** How many of the waiting requests are drawn as rows: [SHOWN] when People opens, [MORE] more at each [showMore]. */
    val shown: StateFlow<Int> = _shown.asStateFlow()

    private val _ignoredShown = MutableStateFlow(MORE)
    /** The same for the ignored ones, once their section is opened. */
    val ignoredShown: StateFlow<Int> = _ignoredShown.asStateFlow()

    /** Ten more rows. A device that sends a page at a time is asked for them; elsewhere they are held already. */
    fun showMore() {
        _shown.value = minOf(_shown.value + MORE, KEEP)
        if (paged()) load()
    }

    fun showMoreIgnored() {
        _ignoredShown.value = minOf(_ignoredShown.value + MORE, KEEP)
        if (paged()) load()
    }

    private val _ignoredOpen = MutableStateFlow(false)
    /** The ignored ones are drawn. A device that sends a page at a time is asked for them only while they are. */
    val ignoredOpen: StateFlow<Boolean> = _ignoredOpen.asStateFlow()

    fun openIgnored(open: Boolean) {
        _ignoredOpen.value = open
        if (open && paged()) load()
    }

    private val _who = MutableStateFlow<ai.ciris.mobile.shared.models.federation.WhoMayAsk?>(null)
    /** Who can ask to be a contact, on this device. Null where the device has no such setting, or has not said. */
    val who: StateFlow<ai.ciris.mobile.shared.models.federation.WhoMayAsk?> = _who.asStateFlow()

    private val _forAll = MutableStateFlow(0)
    /** How many the last "Ignore all", or its way back, moved: the number its line says. */
    val forAll: StateFlow<Int> = _forAll.asStateFlow()

    private suspend fun readWho(mine: () -> Boolean) {
        val who = try { api.whoMayAsk(nodeUrl()) } catch (x: Exception) {
            if (x is kotlinx.coroutines.CancellationException) throw x
            PlatformLogger.w(TAG, "[who] not read: ${(x as? NodeRefusal)?.reasonId ?: x::class.simpleName}")
            return
        }
        if (mine()) _who.value = who
    }

    private val _unproven = MutableStateFlow<List<ai.ciris.mobile.shared.models.federation.InboxInvite>>(emptyList())

    /**
     * Two-person invitations whose sender the node did not prove (CIRISClient#646), read with the requests. They stand
     * here, with the people who are not contacts, and never on the row of the contact they claim to be.
     */
    val unproven: StateFlow<List<ai.ciris.mobile.shared.models.federation.InboxInvite>> = _unproven.asStateFlow()

    private val _askingUnproven = MutableStateFlow<ai.ciris.mobile.shared.models.federation.InboxInvite?>(null)
    /** The unproven invitation whose yes waits on its own confirm. */
    val askingUnproven: StateFlow<ai.ciris.mobile.shared.models.federation.InboxInvite?> = _askingUnproven.asStateFlow()

    /** What was last answered, by its part: the log says a count when it is new, or when the answer was long in coming. Never who. */
    private val lastAnswered = mutableMapOf<String, String>()

    private fun answered(counts: String, asked: kotlin.time.TimeMark) {
        val took = asked.elapsedNow().inWholeMilliseconds
        val part = counts.substringBefore('=')
        if (lastAnswered.put(part, counts) != counts || took > SLOW_MS) PlatformLogger.i(TAG, "[load] answered $counts in $took ms")
    }

    private suspend fun readUnproven(mine: () -> Boolean) {
        val asked = kotlin.time.TimeSource.Monotonic.markNow()
        val listed = try { api.unproven(nodeUrl()) } catch (x: Exception) {
            if (x is kotlinx.coroutines.CancellationException) throw x
            PlatformLogger.w(TAG, "[unproven] invitations not read: ${(x as? NodeRefusal)?.reasonId ?: x::class.simpleName}")
            return
        }
        if (!mine()) return
        answered("unproven=${listed.size}", asked)
        // The same bound as the requests: an invitation nobody proved is also what a stranger can send in any number.
        _unproven.value = listed.take(KEEP)
        // The sheet is about an invitation that waits. One that is gone, or has been proven since, closes it.
        if (_askingUnproven.value?.let { a -> listed.none { it.proposalId == a.proposalId } } == true) _askingUnproven.value = null
    }

    /** Ask to accept an unproven invitation; the confirm says that this device can't tell who sent it. */
    fun requestUnproven(invite: ai.ciris.mobile.shared.models.federation.InboxInvite) {
        clearMessages()
        _askingUnproven.value = invite
    }

    fun cancelUnproven() {
        _askingUnproven.value = null
    }

    fun confirmUnproven() {
        val invite = _askingUnproven.value ?: return
        _askingUnproven.value = null
        answerUnproven(invite, accept = true)
    }

    /** Say no to an unproven invitation: a way out, one step (CC 4.5.13). Its row says beforehand that whoever invited is told. */
    fun declineUnproven(invite: ai.ciris.mobile.shared.models.federation.InboxInvite) = answerUnproven(invite, accept = false)

    private fun answerUnproven(invite: ai.ciris.mobile.shared.models.federation.InboxInvite, accept: Boolean) =
        answer(if (accept) "acceptUnproven" else "declineUnproven") {
            api.answerUnproven(nodeUrl(), invite.proposalId, accept)
            _unproven.value = _unproven.value.filterNot { it.proposalId == invite.proposalId }
            if (accept) ContactRequestNotice.UNPROVEN_ACCEPTED else ContactRequestNotice.UNPROVEN_DECLINED
        }

    private val _confirming = MutableStateFlow<ContactRequest?>(null)
    val confirming: StateFlow<ContactRequest?> = _confirming.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** The node's refusal of the last answer, rendered by its `contacts.*` id. */
    private val _refusal = MutableStateFlow<NodeRefusal?>(null)
    val refusal: StateFlow<NodeRefusal?> = _refusal.asStateFlow()

    private val _notKnown = MutableStateFlow(false)

    /**
     * The last answer got no usable reply (none, a dropped connection, a 5xx with no reason): it is not known whether it
     * was done, so the list is read again and the row stays unless that says otherwise. Never drawn as a refusal.
     */
    val notKnown: StateFlow<Boolean> = _notKnown.asStateFlow()

    private val _notice = MutableStateFlow<ContactRequestNotice?>(null)
    val notice: StateFlow<ContactRequestNotice?> = _notice.asStateFlow()

    private var polling: Job? = null

    fun load() {
        viewModelScope.launch { reload() }
    }

    /**
     * People opened: a visit of its own, which has asked nothing yet. Read now, then every [pollMs] until [stopPolling].
     * One loop at a time.
     */
    fun startPolling() {
        if (polling?.isActive == true) return
        beginVisit()
        val v = visit
        polling = viewModelScope.launch {
            val pace = ai.ciris.mobile.shared.platform.PollPace()
            while (v == visit) {
                reload()
                pace.pause(pollMs, wait)
            }
        }
    }

    /** The last visit's rows, sheets and outcome line go. An answer that is still out goes on, and is not said here. */
    private fun beginVisit() {
        visit += 1
        _read.value = ContactRequestsRead.NotAsked
        _shown.value = SHOWN
        _ignoredShown.value = MORE
        _ignoredOpen.value = false
        _who.value = null
        _unproven.value = emptyList()
        _confirming.value = null
        _askingUnproven.value = null
        clearMessages()
    }

    fun stopPolling() {
        polling?.cancel()
        polling = null
    }

    private suspend fun reload() {
        val v = visit
        val read = ++reads
        fun mine() = v == visit && read == reads
        val before = _read.value
        if (before !is ContactRequestsRead.Loaded) _read.value = ContactRequestsRead.Loading
        // Both are asked at once: whoever asks to connect does not wait for the invitations' answer.
        coroutineScope {
            val invitations = launch { readUnproven(::mine) }
            val setting = if (paged()) launch { readWho(::mine) } else null
            val listed = readRequests(before, ::mine)
            invitations.join()
            setting?.join()
            if (listed != null && mine()) onListed(listed.requests, _unproven.value, listed.total)
        }
    }

    /** Reads who asks and draws it. What this answer brought, or null where it brought nothing. */
    private suspend fun readRequests(before: ContactRequestsRead, mine: () -> Boolean): ContactRequestsRead.Loaded? {
        val asked = kotlin.time.TimeSource.Monotonic.markNow()
        val next = try {
            val url = nodeUrl()
            val pages = paged()
            // A device that sends a page at a time is asked for the rows the page draws and the ten after them, and for
            // the ignored ones only while they are open: however many wait, that is all that is read and held.
            val list = if (!pages) api.list(url) else coroutineScope {
                val away = if (_ignoredOpen.value) async { api.page(url, minOf(_ignoredShown.value + MORE, KEEP), ignored = true).ignored } else null
                api.page(url, minOf(_shown.value + MORE, KEEP)).let { it.copy(ignored = away?.await().orEmpty()) }
            }
            // The device's number where it says more than it sent, and never fewer than it sent.
            val total = maxOf(list.total, list.requests.size)
            val ignoredTotal = maxOf(list.ignoredTotal ?: 0, list.ignored.size)
            answered("requests=$total ignored=$ignoredTotal", asked)
            // Such a device lists them as they came to it, the last first, whatever date a sender states: that order is kept.
            if (pages) ContactRequestsRead.Loaded(list.requests.take(KEEP), list.ignored.take(KEEP), total, ignoredTotal, answersForAll = true)
            else ContactRequestsRead.Loaded(newest(list.requests), newest(list.ignored), total, ignoredTotal)
        } catch (x: Exception) {
            if (x is kotlinx.coroutines.CancellationException) throw x
            PlatformLogger.w(TAG, "[load] ${errorForLog(x)}")
            when {
                isInviteRouteMissing(x) -> ContactRequestsRead.NotOnThisNode
                // 0.6 does not serve requests yet: a 503 whose words name
                // `awaits_persist` (CIRISServer 0.6, persist 62 has no consent
                // read). That is a route not offered, not a node fault.
                x is NodeRefusal && x.statusCode == 503 &&
                    ((x.reasonId ?: "") + " " + (x.detail ?: "")).contains("awaits_persist") ->
                    ContactRequestsRead.NotOnThisNode
                // A failed poll keeps the rows it has; the error state is for a first read.
                before is ContactRequestsRead.Loaded -> before
                x is NodeRefusal -> ContactRequestsRead.Failed(x, x.detail)
                else -> ContactRequestsRead.Failed(null, null)
            }
        }
        if (!mine()) return null
        _read.value = next
        // The accept sheet stands over a list that holds its request: one that no longer lists it closes the sheet.
        _confirming.value?.grantAttestationId?.let { asking ->
            if ((next as? ContactRequestsRead.Loaded)?.requests.orEmpty().none { it.grantAttestationId == asking }) _confirming.value = null
        }
        return (next as? ContactRequestsRead.Loaded)?.takeIf { it !== before }
    }

    /** Ask to accept; the confirm names who, what, and what it means. */
    fun requestAccept(request: ContactRequest) {
        clearMessages()
        _confirming.value = request
    }

    fun cancelConfirm() {
        _confirming.value = null
    }

    /** Send the accept waiting on the confirm. Nothing is sent without one. */
    fun confirmAccept() {
        val request = _confirming.value ?: return
        _confirming.value = null
        answer("accept") {
            // An entry whose accept names another route is not sent at all: that is known, and is said as that.
            if (ai.ciris.mobile.shared.api.acceptKeyOf(request) == null) throw NodeRefusal(NOT_MADE, null, 400)
            val url = nodeUrl()
            val requestId = newRequestId()
            logRequest(requestId, "accept pressed")
            val connect = opens?.nodeKeeps?.invoke() == true
            val added = api.accept(url, request, requestId, connect)
            if (added.reasonId != null) ContactRequestNotice.ACCEPT_PENDING
            else {
                logRequest(requestId, "contact saved")
                // Asked in the accept itself where the node keeps requests; else sent now, or joined if one is out.
                if (connect) added.request?.let { opens?.follow(url, it) }
                else if (added.keyId.isNotBlank() && !added.namesADevice) {
                    opens?.start(url, added.keyId, OpenWhy.ADD, added.chatCommunityId, requestId)
                }
                ContactRequestNotice.ACCEPTED.also { onAccepted() }
            }
        }
    }

    /** One tap, no confirm: private, and undone from the Ignored section. */
    fun ignore(request: ContactRequest) {
        answer("ignore") {
            api.ignore(nodeUrl(), request.grantAttestationId)
            ContactRequestNotice.IGNORED
        }
    }

    fun unignore(request: ContactRequest) {
        answer("unignore") {
            api.unignore(nodeUrl(), request.grantAttestationId)
            ContactRequestNotice.UNIGNORED
        }
    }

    /**
     * **Ignore all**: every request up to the newest one this page holds, so that one arriving meanwhile is not ignored
     * unseen. Private like [ignore], and undone by [bringBack]. One step, no confirm. Invitations are not among them.
     */
    fun ignoreAll() {
        val upTo = (_read.value as? ContactRequestsRead.Loaded)?.takeIf { it.answersForAll }?.requests?.firstOrNull()?.cursor ?: return
        answer("ignoreAll") {
            _forAll.value = api.ignoreAll(nodeUrl(), upTo).ignored
            ContactRequestNotice.IGNORED_ALL
        }
    }

    /** Everybody "Ignore all" put away waits again. Who was ignored one at a time stays ignored. */
    fun bringBack() {
        if ((_read.value as? ContactRequestsRead.Loaded)?.answersForAll != true) return
        answer("bringBack") {
            _forAll.value = api.unignoreAll(nodeUrl()).unignored
            ContactRequestNotice.BROUGHT_BACK
        }
    }

    /**
     * Who can ask, on this device. With nobody, no request is shown or told and whoever asks learns nothing; the page
     * says so with the way back. What is drawn is what the device answers it holds.
     */
    fun setWhoMayAsk(who: ai.ciris.mobile.shared.models.federation.WhoMayAsk) {
        if (_who.value == null || _who.value == who) return
        answer("whoMayAsk") {
            _who.value = api.setWhoMayAsk(nodeUrl(), who)
            null
        }
    }

    private fun answer(what: String, act: suspend () -> ContactRequestNotice?) {
        if (_busy.value) return
        _busy.value = true
        clearMessages()
        val e = epoch
        val v = visit
        viewModelScope.launch {
            try {
                val outcome = act()
                if (e != epoch) return@launch
                // People was left meanwhile, and opened again: the line would be about a press of the visit before.
                if (v == visit) _notice.value = outcome
                reload()
            } catch (x: NodeRefusal) {
                if (e != epoch) return@launch
                PlatformLogger.w(TAG, "[$what] refused reason_id=${x.reasonId ?: "<none>"} status=${x.statusCode}")
                if (v == visit) { if (x.isNoAnswer()) _notKnown.value = true else _refusal.value = x }
                // Answered elsewhere, withdrawn, or not ignored after all: the
                // re-read stops the row offering what the node just refused.
                reload()
            } catch (x: Exception) {
                if (x is kotlinx.coroutines.CancellationException) throw x
                if (e != epoch) return@launch
                PlatformLogger.w(TAG, "[$what] failed: ${errorForLog(x)}")
                if (v == visit) _notKnown.value = true
                reload()
            } finally {
                if (e == epoch) _busy.value = false
            }
        }
    }

    /** The outcome line's one Close (CSD-109 `request_result_close`): it puts the line away and changes nothing else. */
    fun clearMessages() {
        _refusal.value = null
        _notKnown.value = false
        _notice.value = null
    }

    /** The active node moved: its requests are not the old node's. A shown screen keeps polling, the new node. */
    fun nodeChanged() {
        val wasPolling = polling?.isActive == true
        reset()
        if (wasPolling) startPolling()
    }

    /** Owner-gated content: nothing of it survives into the next session. */
    fun clearSessionState() {
        reset()
    }

    private fun reset() {
        epoch += 1
        stopPolling()
        beginVisit()
        _busy.value = false
    }
}
