package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.LocationResultData
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.SecureStorage
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What the last pick of a place came to (CSD-002). It stands until the next change. */
sealed interface PlacePicked {
    /** Kept. The AI assistant's last reading of the weather can still be the old place's for some minutes. */
    data object Saved : PlacePicked

    /** Not kept; with `known` false no answer says whether it was. */
    data class Not(val pick: PlaceNotSaved) : PlacePicked
}

/** "Where you are" on Around you: what is held, and whether the person is changing it. */
data class WhereYouAre(
    val hasAgent: Boolean = false,
    val held: LlmRead<KeptPlace> = LlmRead.Idle,
    /** The person pressed Change over a place that is held. */
    val changing: Boolean = false,
    /** What is typed where there is no AI assistant; with one the text is the finder's. */
    val typed: String = "",
    val saving: Boolean = false,
    val picked: PlacePicked? = null,
) {
    val place: String? get() = held.answer()?.name

    /** The question is drawn: at once where no place is held, and over one that is held when it is being changed. */
    val asking: Boolean get() = held.answer()?.let { it.name == null || changing } == true
}

/** Where the AI assistant holds that the person is. */
internal suspend fun placeHeldByAssistant(apiClient: CIRISApiClient): KeptPlace {
    val held = apiClient.getCurrentLocation()
    return KeptPlace((held.displayName ?: held.city)?.takeIf { held.configured && it.isNotBlank() })
}

/**
 * The one place where the location is managed (CSD-002, CIRISClient#757). An AI assistant keeps it where there is one; on a
 * device without one the person's own words are kept there ([PlaceHereStore]). No log carries the place.
 */
class AroundYouViewModel(
    private val apiClient: CIRISApiClient,
    storage: SecureStorage,
) : ViewModel() {
    private val here = PlaceHereStore.stored(storage)
    private val answers = LocalCommunityIntentStore.stored(storage)

    private val _state = MutableStateFlow(WhereYouAre())
    val state: StateFlow<WhereYouAre> = _state.asStateFlow()

    val finder = PlaceFinder(viewModelScope)

    /** First run's question about local communities, with the answer given there. Kept on this device only. */
    val communities: StateFlow<LocalCommunityIntent> = answers.intent

    private var asking: Job? = null

    /** The page opens: nothing typed and nothing of the last visit. A pick that is still out goes on. */
    fun open(hasAgent: Boolean) {
        finder.clear()
        _state.update { WhereYouAre(hasAgent = hasAgent, saving = it.saving) }
        read()
        viewModelScope.launch { answers.load() }
    }

    fun read() {
        asking?.cancel()
        _state.update { it.copy(held = LlmRead.Loading) }
        asking = viewModelScope.launch {
            val held = if (_state.value.hasAgent) answerOf("the place") { placeHeldByAssistant(apiClient) } else heldHere()
            _state.update { it.copy(held = held) }
        }
    }

    private suspend fun heldHere() = answerOf("the place kept here") { here.held() }

    private suspend fun <T> answerOf(what: String, read: suspend () -> T): LlmRead<T> =
        llmAnswerOf({ PlatformLogger.w(TAG, "$what was not answered: $it") }, read)

    fun type(text: String) {
        if (!_state.value.hasAgent) return _state.update { it.copy(typed = text) }
        finder.type(text) { asked -> answerOf("the place search") { apiClient.searchLocations(query = asked, limit = PlaceFinder.LIMIT).results } }
    }

    fun change() = close(changing = true)

    fun keepAsIs() = close(changing = false)

    private fun close(changing: Boolean) {
        finder.clear()
        _state.update { it.copy(changing = changing, typed = "", picked = if (changing) null else it.picked) }
    }

    /**
     * A city that was found is sent, once for one press. What the AI assistant holds is read again whatever came back: no
     * answer is not its no, and its yes is not drawn as a reading. [saved] is told of a yes.
     */
    fun pick(place: LocationResultData, saved: () -> Unit = {}) {
        if (_state.value.saving) return
        finder.clear()
        _state.update { it.copy(changing = false, saving = true, picked = null) }
        viewModelScope.launch {
            val came = try {
                if (apiClient.updateUserLocation(place).success) PlacePicked.Saved else PlacePicked.Not(PlaceNotSaved(place.displayName, known = true))
            } catch (e: CancellationException) {
                if (!currentCoroutineContext().isActive) throw e
                PlacePicked.Not(PlaceNotSaved(place.displayName, known = false))
            } catch (e: Exception) {
                PlacePicked.Not(PlaceNotSaved(place.displayName, known = AssistantSaid.of(e) is AssistantSaid.Declined))
            }
            _state.update { it.copy(saving = false, picked = came) }
            read()
            if (came == PlacePicked.Saved) saved()
        }
    }

    /** Without an AI assistant: what is typed is the place, kept on this device. */
    fun save() {
        val words = _state.value.typed.trim()
        if (_state.value.hasAgent || words.isEmpty()) return
        keepHere(words)
    }

    /** And taken away again. */
    fun remove() {
        if (!_state.value.hasAgent) keepHere("")
    }

    private fun keepHere(words: String) {
        _state.update { it.copy(changing = false, typed = "") }
        viewModelScope.launch {
            here.set(words)
            _state.update { it.copy(held = heldHere()) }
        }
    }

    fun answerCommunities(yes: Boolean) {
        viewModelScope.launch { answers.set(if (yes) LocalCommunityIntent.YES else LocalCommunityIntent.NO) }
    }

    private companion object {
        const val TAG = "AroundYouViewModel"
    }
}
