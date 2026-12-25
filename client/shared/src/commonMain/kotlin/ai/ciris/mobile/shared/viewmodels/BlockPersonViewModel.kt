package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.BlockAnswer
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerTrustAnswer
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.models.federation.calledHere
import ai.ciris.mobile.shared.models.federation.sharedWith
import ai.ciris.mobile.shared.platform.PlatformLogger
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
    /** `GET /v1/federation/peers`: `refused` on a row is a block that stands. */
    suspend fun peers(): List<LocalPeerState>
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
    override suspend fun peers() = client.listFederationPeers().peers
    override suspend fun rooms() = client.listCommunities(nodeUrl()).communities
    override suspend fun block(person: String) = client.setFederationPeerTrust(person, PeerTrustState.BLOCKED, refuse = true)
    override suspend fun unblock(person: String) = client.setFederationPeerTrust(person, UNBLOCK_WORD)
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

    private companion object {
        const val TAG = "BlockPersonVM"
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

    private var reading: Job? = null
    private var asks = 0

    /** Who is blocked, asked when a page that draws it opens and after every change. */
    fun load(): Job {
        reading?.takeIf { it.isActive }?.let { return it }
        return viewModelScope.launch { read() }.also { reading = it }
    }

    private suspend fun read() {
        if (!served()) return
        val epoch = sessionEpoch
        val ask = ++asks
        try {
            val now = api.peers().filter { it.refused }.map { it.keyId }.toSet()
            if (epoch == sessionEpoch && ask == asks) _blocked.value = now
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[load] ${e.message}")
        }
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
        PlatformLogger.w(TAG, "[rooms] ${e.message}")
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
                PlatformLogger.w(TAG, "[act] lifting=${asked.lifting}: ${e.message}")
                val no = (e as? AnsweredError)?.refusal ?: e as? NodeRefusal
                if (no == null || no.isNoAnswer()) BlockStage.NotKnown else BlockStage.Refused(no.reasonId)
            }
            if (epoch != sessionEpoch) return@launch
            asks += 1
            when (stage) {
                is BlockStage.Blocked -> _blocked.value += asked.person
                BlockStage.Unblocked -> _blocked.value -= asked.person
                else -> read()
            }
            _panel.value = asked.copy(stage = stage)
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
        _panel.value = null
        _blocked.value = emptySet()
    }
}
