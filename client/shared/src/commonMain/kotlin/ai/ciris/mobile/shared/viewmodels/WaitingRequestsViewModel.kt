package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.ContactRequestsApi
import ai.ciris.mobile.shared.approvals.ApprovalNotifier
import ai.ciris.mobile.shared.approvals.NotifiedApprovalStore
import ai.ciris.mobile.shared.approvals.WaitingThing
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.federation.ContactRequest
import ai.ciris.mobile.shared.models.federation.InboxInvite
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.PollPace
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.ui.screens.isInviteRouteMissing
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Someone who waits to be answered: a contact request, or an invitation to talk whose sender the device could not prove.
 * [claimed] is the name they gave themselves, where the device sends one (CIRISServer#1139): a claim, never drawn as a fact.
 */
data class WaitingRequest(val id: String, val claimed: String? = null)

/** What the person put away without answering it, by id: remembered on this device, so it stays away after a restart too. */
class PutAway(private val store: NotifiedApprovalStore, private val most: Int = 300) {
    private val gate = Mutex()
    private val _ids = MutableStateFlow<Set<String>?>(null)
    /** Null until it is read: nothing is drawn before that, or what was put away would come back for a moment at each start. */
    val ids: StateFlow<Set<String>?> = _ids.asStateFlow()

    suspend fun load() = gate.withLock { if (_ids.value == null) _ids.value = read() }

    suspend fun add(more: Collection<String>) = gate.withLock {
        val had = _ids.value ?: read()
        if (had.containsAll(more)) { _ids.value = had; return@withLock }
        val now = (had - more.toSet() + more).toList().takeLast(most).toSet()
        _ids.value = now
        try { store.persist(now) } catch (e: CancellationException) { throw e } catch (e: Exception) { PlatformLogger.w("PutAway", "not kept: ${errorForLog(e)}") }
    }

    private suspend fun read(): Set<String> = try { store.load() } catch (e: CancellationException) { throw e } catch (e: Exception) { emptySet() }
}

/**
 * **Who wants to connect, known on every page** (CSD-109 section 2.2): one quiet read for as long as somebody is signed in, every
 * [everyMs]. It waits with every other request while the app is away (`AppVisibility`). What the open People page reads and what is
 * answered there come in here too ([observed]), so the count and the line go with the answer.
 *
 * Whoever the person ignored is not in the device's `requests`, and whoever they blocked is left out by the device: neither is
 * counted or told. One that comes back after an unblock keeps its id, so it is not told again.
 */
class WaitingRequestsViewModel(
    private val api: ContactRequestsApi,
    private val nodeUrl: () -> String,
    val putAway: PutAway,
    /** The system's notification, at most once for each; null where none is sent (a test run). */
    private val notifier: ApprovalNotifier? = null,
    private val inFront: () -> Boolean = { true },
    /** Nobody waits any more: a notification that still stands is taken back. */
    private val takeBack: () -> Unit = {},
    /**
     * Whether this device shows a request outside the app at all (CSD-155: the person's setting for requests, which the
     * device keeps). Asked only when there is one to tell. One that came while the answer was no is not told later.
     */
    private val shows: suspend () -> Boolean = { true },
    private val everyMs: Long = EVERY_MS,
    private val wait: suspend (ms: Long) -> Unit = { delay(it) },
) : ViewModel() {
    companion object {
        const val EVERY_MS = 30_000L
        const val STORE_ANNOUNCED = "contact_requests_announced"
        const val STORE_PUT_AWAY = "contact_requests_put_away"
        /** The one notification for all of them: a later one takes its place. */
        const val NOTIFICATION_ID = "ciris_contact_requests"
        private const val TAG = "WaitingRequestsVM"
    }

    private var requests: List<ContactRequest> = emptyList()
    /** How many requests wait on the device, which may be more than [requests] holds. */
    private var total = 0
    private var invites: List<InboxInvite> = emptyList()
    private var asks = 0L
    private var job: Job? = null
    /** A notification of this run stands, as far as is known: until the person has had the app in front again. */
    private var told = false
    /** That notification says "several". */
    private var toldSeveral = false

    private val _waiting = MutableStateFlow<List<WaitingRequest>>(emptyList())
    /** Who waits, the newest first, [ContactRequestsViewModel.KEEP] at most: whom the line can be about. */
    val waiting: StateFlow<List<WaitingRequest>> = _waiting.asStateFlow()

    private val _count = MutableStateFlow(0)
    /** How many wait: the device's number, which a flood makes larger than [waiting]. What the count on People says. */
    val count: StateFlow<Int> = _count.asStateFlow()

    fun start() {
        if (job?.isActive == true) return
        job = viewModelScope.launch {
            putAway.load()
            val pace = PollPace()
            while (true) {
                read()
                pace.pause(everyMs, wait)
            }
        }
    }

    /** The device said somebody asks (CSD-155, the stream of what comes in): read now, not at the next turn. */
    fun readNow() {
        if (job?.isActive != true) return
        viewModelScope.launch { try { read() } catch (e: CancellationException) { throw e } catch (e: Exception) { PlatformLogger.w(TAG, "[read] ${errorForLog(e)}") } }
    }

    /** Signed out: nothing of this person's stays. What was told and put away stays on the device, by id alone. */
    fun stop() {
        job?.cancel(); job = null
        forget()
    }

    /** The app is on another device now: its requests are not the last one's. */
    fun nodeChanged() {
        val on = job?.isActive == true
        stop()
        if (on) start()
    }

    private fun forget() {
        asks += 1
        requests = emptyList(); invites = emptyList(); total = 0
        fold()
    }

    private suspend fun read() {
        val ask = ++asks
        val url = nodeUrl()
        val answer = try { api.list(url) } catch (e: CancellationException) { throw e } catch (e: Exception) {
            // A device without the route has none; no answer says nothing, and what was known stays.
            if (isInviteRouteMissing(e)) ai.ciris.mobile.shared.models.federation.ContactRequestList() else null
        }
        val listed = answer?.requests?.let(ContactRequestsViewModel::newest)
        val many = answer?.let { maxOf(it.total, it.requests.size) }
        // Counted as soon as it is known: an answer about the invitations that is long in coming doesn't hold it up.
        if (ask == asks && listed != null && many != null) { requests = listed; total = many; fold() }
        val unproven = try { api.unproven(url) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        if (ask == asks) take(listed, unproven, many)
    }

    /** What the open People page was told, which is newer than anything still out here. [many]: how many the device says wait. */
    fun observed(requests: List<ContactRequest>, unproven: List<InboxInvite>, many: Int = requests.size) {
        asks += 1
        take(requests, unproven, many)
    }

    private fun take(listed: List<ContactRequest>?, unproven: List<InboxInvite>?, many: Int?) {
        listed?.let { requests = it.take(ContactRequestsViewModel.KEEP); total = maxOf(many ?: 0, it.size) }
        unproven?.let { invites = it.take(ContactRequestsViewModel.KEEP) }
        fold()
        tell()
    }

    private fun fold() {
        _waiting.value = (
            requests.map { it.requestedAt.orEmpty() to WaitingRequest(it.grantAttestationId, it.requesterLabel?.takeIf { l -> l.isNotBlank() }) } +
                // The device gives a new invitation into the same room the id of the last one: with its time it is another.
                invites.map { it.proposedAt.orEmpty() to WaitingRequest("${it.proposalId} ${it.proposedAt.orEmpty()}") }
            ).sortedByDescending { it.first }.map { it.second }.distinctBy { it.id }
        // Those the device counts and did not send are counted with the ones it sent.
        _count.value = _waiting.value.size + maxOf(total - requests.size, 0)
    }

    private fun tell() {
        val n = notifier ?: return
        val now = _waiting.value
        viewModelScope.launch {
            try {
                val several = _count.value > 1
                when {
                    now.isEmpty() -> { if (told) takeBack(); told = false; toldSeveral = false }
                    // The line and the count say it to whoever is looking at the app.
                    inFront() -> { told = false; toldSeveral = false; n.alreadyKnown(now.map { it.id }) }
                    // One notification stands and says what there is to say: however many more come, it is not sent again
                    // (CSD-109 section 2.3). They are not told later either.
                    told && (toldSeveral || !several) -> n.alreadyKnown(now.map { it.id })
                    !shows() -> n.alreadyKnown(now.map { it.id })
                    // Never who: what a stranger calls themselves is not for a locked screen.
                    else -> if (n.observe(now.map { WaitingThing(it.id, { "" }, { "" }) }) { words(several) }.isNotEmpty()) { told = true; toldSeveral = several }
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { PlatformLogger.w(TAG, "[tell] ${errorForLog(e)}") }
        }
    }

    private fun words(several: Boolean): Pair<String, String> =
        LocalizationHelper.getString(if (several) "mobile.contact_requests_several" else "mobile.contact_requests_title_someone") to
            LocalizationHelper.getString("mobile.contact_requests_open_to_answer")

    /** Put away, opened, or seen on People: the line doesn't come back for these. They still wait, and still count. */
    fun seen(of: Collection<WaitingRequest>) {
        if (of.isNotEmpty()) viewModelScope.launch { putAway.add(of.map { it.id }) }
    }
}
