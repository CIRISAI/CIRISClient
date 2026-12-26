package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.chat.FlaggedItem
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

interface FlaggedItemsApi {
    /** `GET /v1/chat/{id}/flags`. */
    suspend fun flags(communityId: String): List<FlaggedItem>
    /** `POST /v1/chat/{id}/items/{item}/clear`: this person's own flags on the item. */
    suspend fun clear(communityId: String, itemId: String)
}

class ClientFlaggedItems(
    private val client: ai.ciris.mobile.shared.api.CIRISApiClient,
    private val nodeUrl: () -> String,
) : FlaggedItemsApi {
    override suspend fun flags(communityId: String) = client.listRoomFlags(communityId, nodeUrl()).items
    override suspend fun clear(communityId: String, itemId: String) = client.moderateRoomItem(communityId, itemId, null, nodeUrl())
}

sealed interface FlagsRead {
    data object Loading : FlagsRead
    data class Loaded(val items: List<FlaggedItem>) : FlagsRead
    data class Failed(val failure: ReadFailure) : FlagsRead
}

/** What a Clear came to, where it did not simply go through. */
sealed interface ClearNote {
    data class Refused(val reasonId: String?) : ClearNote
    data object NotKnown : ClearNote
}

/** **What is flagged in one chat** (CSD-153): a moderator's list, open for one room at a time. */
class FlaggedItemsViewModel(private val api: FlaggedItemsApi) : ViewModel() {

    private companion object {
        const val TAG = "FlaggedItemsVM"
    }

    private val _room = MutableStateFlow<String?>(null)
    /** The room whose list is open, or null when it is closed. */
    val room: StateFlow<String?> = _room.asStateFlow()

    private val _read = MutableStateFlow<FlagsRead>(FlagsRead.Loading)
    val read: StateFlow<FlagsRead> = _read.asStateFlow()

    private val _clearing = MutableStateFlow(false)
    val clearing: StateFlow<Boolean> = _clearing.asStateFlow()

    private val _note = MutableStateFlow<ClearNote?>(null)
    val note: StateFlow<ClearNote?> = _note.asStateFlow()

    private var asking: Job? = null

    fun open(communityId: String) {
        _room.value = communityId
        _note.value = null
        refresh()
    }

    fun refresh() {
        val id = _room.value ?: return
        asking?.cancel()
        _read.value = FlagsRead.Loading
        asking = viewModelScope.launch {
            val next = try {
                FlagsRead.Loaded(api.flags(id).filter { it.flags.isNotEmpty() }.sortedByDescending { i -> i.flags.maxOf { it.assertedAtMs } })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[flags] ${e::class.simpleName}")
                FlagsRead.Failed(ReadFailure.of(e))
            }
            if (_room.value == id) _read.value = next
        }
    }

    /** Take back this person's own flag: the item is shown to everyone again, unless another flag holds it. One step. */
    fun clear(item: FlaggedItem) {
        val id = _room.value ?: return
        if (_clearing.value) return
        _clearing.value = true
        _note.value = null
        viewModelScope.launch {
            try {
                // An item says which room it is in: a chat of two can hold the messages of several.
                api.clear(item.communityId.ifBlank { id }, item.itemAttestationId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[clear] ${e::class.simpleName}")
                val no = (e as? AnsweredError)?.refusal ?: e as? NodeRefusal
                if (_room.value == id) _note.value = if (no == null || no.isNoAnswer()) ClearNote.NotKnown else ClearNote.Refused(no.reasonId)
            } finally {
                _clearing.value = false
            }
            if (_room.value == id) refresh()
        }
    }

    fun close() {
        _room.value = null
        asking?.cancel()
        _note.value = null
        _read.value = FlagsRead.Loading
    }
}
