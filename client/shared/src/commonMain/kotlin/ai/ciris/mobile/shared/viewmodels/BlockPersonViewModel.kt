package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.RouteNotOnThisHost
import ai.ciris.mobile.shared.models.federation.BlockAnswer
import ai.ciris.mobile.shared.models.federation.BlockedPerson
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.PeerTrustAnswer
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.models.federation.calledHere
import ai.ciris.mobile.shared.models.federation.sharedWith
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What blocking asks of the device. A seam, so the panel is driven by a fake in tests. */
interface BlockPersonApi {
    /** Everybody this device refuses, `GET /v1/self/blocked`; null on a server without it, where each is asked about by [refuses]. */
    suspend fun everybody(): List<BlockedPerson>?
    /**
     * Whether this device refuses [person]: `refused` of `GET /v1/federation/peers/{key_id}`. One person at a time: the
     * list of peers holds devices and services and no person, so nobody blocked is ever in it (seen on server 0.7.9). A
     * device that holds no record of them can't tell, and that is thrown like any other no-answer.
     */
    suspend fun refuses(person: String): Boolean
    suspend fun rooms(): List<CommunityRoom>
    /** `PUT /v1/federation/peers/{key_id}/trust` with `{"trust": "blocked", "refuse": true}`. */
    suspend fun block(person: String): PeerTrustAnswer
    /** The same route with [UNBLOCK_WORD]: any word but `blocked` lifts the block. */
    suspend fun unblock(person: String): PeerTrustAnswer
}

/**
 * The word that lifts a block. The neutral one, by the server's own advice: for a person it keeps no word at all, so
 * nothing is said of them that this person didn't choose.
 */
val UNBLOCK_WORD = PeerTrustState.UNKNOWN

class ClientBlockPerson(
    private val client: ai.ciris.mobile.shared.api.CIRISApiClient,
    private val nodeUrl: () -> String,
) : BlockPersonApi {
    override suspend fun everybody(): List<BlockedPerson>? = try {
        client.listBlockedPeople(nodeUrl()).blocked
    } catch (e: RouteNotOnThisHost) {
        null
    }
    override suspend fun refuses(person: String) = client.getFederationPeer(person).peer.refused
    override suspend fun rooms() = client.listCommunities(nodeUrl()).communities
    override suspend fun block(person: String) = client.setFederationPeerTrust(person, PeerTrustState.BLOCKED, refuse = true)
    override suspend fun unblock(person: String) = client.setFederationPeerTrust(person, UNBLOCK_WORD)
}

/** The read of everybody this device refuses, for the page that lists them (CSD-152 section 2.2). */
sealed interface BlockedList {
    data object NotAsked : BlockedList
    data object Loading : BlockedList
    /** The server has no such list, so none is drawn. */
    data object NotServed : BlockedList
    data class Failed(val failure: ReadFailure) : BlockedList
    /** As the server ordered them, the newest block first. */
    data class Loaded(val people: List<BlockedPerson>) : BlockedList
}

/** Where the panel is (CSD-152 `stage`). */
sealed interface BlockStage {
    /** What a block stops and what it doesn't, with the button that makes it. */
    data object Explained : BlockStage
    data object Sending : BlockStage
    data class Blocked(
        val leftChat: Boolean,
        /** The device could not leave a chat with only the two in it; [notLeftReason] is its reason, by id. */
        val notLeft: Boolean,
        val notLeftReason: String?,
        /** Larger groups both are still in, by what they are called here. */
        val together: List<String>,
        val invitationsLeft: Boolean,
    ) : BlockStage
    data object Unblocked : BlockStage
    /** The device said no: the bundle's key for its reason, or null where it gave none this app has words for. */
    data class Refused(val reasonId: String?) : BlockStage
    /** No answer: it is not known whether it was done. The blocked people are read again. */
    data object NotKnown : BlockStage
}

data class BlockPanel(val person: String, val name: String?, val lifting: Boolean, val stage: BlockStage, val together: List<String> = emptyList())

/**
 * **Blocking a person** (CSD-152): the one panel every page opens, and who is blocked on this device.
 *
 * Offered only on a device that says it refuses a blocked person (`peer:block`, CIRISClient#512). Without the word nothing
 * here is asked, [blocked] is empty, and the network's peer page goes on as before.
 */
class BlockPersonViewModel(
    private val api: BlockPersonApi,
    val served: () -> Boolean,
    /** A block was made or lifted, or may have been: the contacts, requests and chats are read again. */
    private val onChanged: () -> Unit = {},
) : ViewModel() {

    companion object {
        /** In [unread]: the list of everybody could not be read, so of nobody but the blocked can it be told. */
        const val EVERYBODY = "*"
        private const val TAG = "BlockPersonVM"
        private val ANSWER_STANDS = kotlin.time.Duration.parse("1m")
    }

    private var sessionEpoch = 0L

    private val _panel = MutableStateFlow<BlockPanel?>(null)
    val panel: StateFlow<BlockPanel?> = _panel.asStateFlow()

    private val _blocked = MutableStateFlow<Set<String>>(emptySet())
    /**
     * Whom this device refuses, by person. An ask that fails keeps the last answer: a message that was hidden does not
     * come up because the device was slow.
     */
    val blocked: StateFlow<Set<String>> = _blocked.asStateFlow()

    private val _everybody = MutableStateFlow<BlockedList>(BlockedList.NotAsked)
    val everybody: StateFlow<BlockedList> = _everybody.asStateFlow()

    /** The page that lists them opened, or asks again: one ask, whatever is known from before. */
    fun openList() {
        if (!served() || _everybody.value == BlockedList.Loading) return
        _everybody.value = BlockedList.Loading
        hasList = true
        viewModelScope.launch {
            read(emptySet())
            // The answer was dropped, because somebody was blocked or unblocked meanwhile: that act's own read is the later one.
            if (_everybody.value == BlockedList.Loading) read(emptySet())
        }
    }

    private val _unread = MutableStateFlow<Set<String>>(emptySet())
    /**
     * The people the device was asked about and gave no answer for the last time: whether they are blocked can't be told now,
     * and that is never drawn as "not blocked". Whoever was blocked by the last answer stays so, and is not in here.
     */
    val unread: StateFlow<Set<String>> = _unread.asStateFlow()

    /** When the device last answered for somebody ([EVERYBODY]: with its whole list): the rows of a page that scrolls ask about the same people again and again. */
    private val answeredAt = mutableMapOf<String, kotlin.time.TimeSource.Monotonic.ValueTimeMark>()
    private fun stands(who: String) = answeredAt[who]?.let { it.elapsedNow() < ANSWER_STANDS } == true

    /** The people somebody asked about, and the read that goes through them. */
    private val toAsk = LinkedHashSet<String>()
    private var reading: Job? = null

    /** The server has the list of everybody refused, until it says that it doesn't. */
    private var hasList = true

    /** Counts the blocks made and lifted here: an answer asked for before one says nothing about it. */
    private var changes = 0

    /**
     * Which of [people] this device refuses: a page asks about the ones it draws, as they come up. The device's list answers
     * for all of them at once; on a server without it they are asked about one after another, and each answer counts by
     * itself. An answer stands for a while ([ANSWER_STANDS]) before the device is asked again.
     */
    fun look(people: Collection<String>): Job? {
        if (!served()) return null
        toAsk += people.filter { it.isNotBlank() }
        reading?.takeIf { it.isActive }?.let { return it }
        if (toAsk.none(::isDue) && (!hasList || stands(EVERYBODY))) return null.also { toAsk.clear() }
        return viewModelScope.launch {
            do {
                val due = toAsk.filter(::isDue).toSet()
                toAsk.clear()
                read(due)
            } while (toAsk.any(::isDue))
        }.also { reading = it }
    }

    private fun isDue(person: String) = !stands(person) && !stands(EVERYBODY)

    private suspend fun read(people: Set<String>) {
        if (hasList) {
            hasList = !silent(EVERYBODY, people, { api.everybody() }) { all ->
                _blocked.value = all.map { it.keyId }.toSet()
                _everybody.value = BlockedList.Loaded(all)
            }
            if (!hasList) _everybody.value = BlockedList.NotServed
        }
        if (!hasList) people.forEach { p ->
            silent(p, setOf(p), { api.refuses(p) }) { _blocked.value = if (it) _blocked.value + p else _blocked.value - p }
        }
    }

    /** One ask about [people], kept under [whose]. True only where this server has no such answer to give. */
    private suspend fun <T : Any> silent(whose: String, people: Set<String>, ask: suspend () -> T?, take: (T) -> Unit): Boolean {
        val epoch = sessionEpoch
        val change = changes
        try {
            val said = ask()
            if (epoch != sessionEpoch) return false
            if (said == null) return true
            if (change != changes) { toAsk += people; return false }
            take(said)
            answeredAt[whose] = kotlin.time.TimeSource.Monotonic.markNow()
            _unread.value = if (whose == EVERYBODY) emptySet() else _unread.value - whose
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[look] ${e::class.simpleName}")
            if (epoch != sessionEpoch) return false
            answeredAt -= whose
            _unread.value = _unread.value + (people - _blocked.value) + whose
            if (whose == EVERYBODY) _everybody.value = BlockedList.Failed(ReadFailure.of(e))
        }
        return false
    }

    /**
     * Open the panel for [person]. Nothing is sent. [name] is what this person calls them, null where there is none.
     * [lifting]: to unblock them, as for anybody who is blocked.
     */
    fun ask(person: String, name: String?, lifting: Boolean = person in _blocked.value) {
        if (!served() || person.isBlank() || _panel.value?.stage == BlockStage.Sending) return
        val opened = BlockPanel(person, name?.takeIf { it.isNotBlank() }, lifting, BlockStage.Explained)
        _panel.value = opened
        if (lifting) return
        // Which groups both are in, by name, where the device can tell. The sentence that there may be some stands without it.
        viewModelScope.launch {
            val names = roomsOrNone().sharedWith(person).mapNotNull { it.calledHere() }
            if (names.isNotEmpty() && _panel.value === opened) _panel.value = opened.copy(together = names)
        }
    }

    private suspend fun roomsOrNone(): List<CommunityRoom> = try {
        api.rooms()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        PlatformLogger.w(TAG, "[rooms] ${e::class.simpleName}")
        emptyList()
    }

    /** The panel's own button: block, or lift the block. One at a time, and never by itself again. */
    fun act() {
        val asked = _panel.value?.takeIf { it.stage == BlockStage.Explained } ?: return
        val epoch = sessionEpoch
        _panel.value = asked.copy(stage = BlockStage.Sending)
        viewModelScope.launch {
            val stage = try {
                if (asked.lifting) {
                    // An older list of refused devices can still name them: then the block stands, and is never said to be gone.
                    if (api.unblock(asked.person).block?.refused == true) BlockStage.Refused(null) else BlockStage.Unblocked
                } else {
                    // Before the block, so that a room it leaves still has a name to be called by.
                    val rooms = roomsOrNone()
                    done(asked.person, api.block(asked.person).block, rooms)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[act] lifting=${asked.lifting}: ${e::class.simpleName}")
                val no = (e as? AnsweredError)?.refusal ?: e as? NodeRefusal
                if (no == null || no.isNoAnswer()) BlockStage.NotKnown else BlockStage.Refused(no.reasonId)
            }
            if (epoch != sessionEpoch) return@launch
            changes += 1
            when (stage) {
                is BlockStage.Blocked -> _blocked.value += asked.person
                BlockStage.Unblocked -> _blocked.value -= asked.person
                else -> Unit
            }
            _panel.value = asked.copy(stage = stage)
            // Once more from the device itself, whatever came of it.
            read(setOf(asked.person))
            if (stage !is BlockStage.Refused) onChanged()
        }
    }

    private fun done(person: String, answer: BlockAnswer?, rooms: List<CommunityRoom>): BlockStage {
        // An answer that does not say the person is refused is no block, whatever its status.
        if (answer?.refused != true) return BlockStage.NotKnown
        val together = answer.stillTogether?.let { ids -> rooms.filter { it.communityId in ids } } ?: rooms.sharedWith(person)
        return BlockStage.Blocked(
            leftChat = answer.leftRooms.isNotEmpty(),
            notLeft = answer.roomsNotLeft.isNotEmpty(),
            notLeftReason = answer.roomsNotLeft.firstNotNullOfOrNull { it.reasonId },
            together = together.mapNotNull { it.calledHere() },
            invitationsLeft = answer.heldInvitations.isNotEmpty(),
        )
    }

    /** Close the panel. A block on its way goes on, and what came of it is said when it is back. */
    fun close() {
        if (_panel.value?.stage != BlockStage.Sending) _panel.value = null
    }

    /** Owner-gated: nothing of it survives into the next session, or onto another device. */
    fun clearSessionState() {
        sessionEpoch += 1
        reading?.cancel()
        toAsk.clear()
        answeredAt.clear()
        hasList = true
        _everybody.value = BlockedList.NotAsked
        _unread.value = emptySet()
        _panel.value = null
        _blocked.value = emptySet()
    }
}
