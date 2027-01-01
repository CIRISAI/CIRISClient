package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.LocationResultData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The search for a city in the AI assistant's own list (`GET /v1/setup/location-search`), asked after a pause in typing.
 * One for Settings (CSD-022) and first run (CSD-083). What is typed says where a person is: no log carries it.
 */
class PlaceFinder(
    private val scope: CoroutineScope,
    private val pauseMs: Long = 300,
) {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** What the search found for the text as it stands; an edit lets the old answer go. */
    private val _found = MutableStateFlow<LlmRead<List<LocationResultData>>>(LlmRead.Idle)
    val found: StateFlow<LlmRead<List<LocationResultData>>> = _found.asStateFlow()

    /** Whether the search's answer is drawn under the field: an edit opens it, a pick and Clear close it. */
    private val _open = MutableStateFlow(false)
    val open: StateFlow<Boolean> = _open.asStateFlow()

    private var asking: Job? = null

    /** The text changed; [ask] asks the assistant for it, and a failure is an answer of its own, never a throw. */
    fun type(text: String, ask: suspend (String) -> LlmRead<List<LocationResultData>>) {
        _query.value = text
        asking?.cancel()
        _found.value = LlmRead.Idle
        // Fewer than two characters are never asked.
        _open.value = text.length >= MIN_QUERY
        if (text.length < MIN_QUERY) return
        asking = scope.launch {
            delay(pauseMs)
            _found.value = LlmRead.Loading
            // The AI assistant takes no longer search, and no city has a longer name.
            _found.value = ask(text.take(MAX_QUERY))
        }
    }

    /** A place was picked: its name stands in the field, and the list closes. */
    fun picked(name: String) {
        asking?.cancel()
        _open.value = false
        _query.value = name
    }

    fun clear() {
        asking?.cancel()
        _query.value = ""
        _found.value = LlmRead.Idle
        _open.value = false
    }

    companion object {
        /** The AI assistant's place search takes 2 to 100 characters (`routes/setup/location.py`). */
        const val MIN_QUERY = 2
        const val MAX_QUERY = 100
        /** How many places one search offers. */
        const val LIMIT = 10
    }
}

/**
 * Where the person says they are, on a device with no AI assistant to look a city up: their own words, kept on this device
 * only and sent nowhere (CSD-083, gap `no-city-search-without-assistant`). Over [SecureStorage], key [STORAGE_KEY].
 */
class PlaceHereStore(
    private val read: suspend () -> String?,
    private val write: suspend (String) -> Unit,
    private val readOrThrow: suspend () -> String? = read,
) {
    suspend fun load(): String = read().orEmpty()

    /** The same, where a device that could not read its own store is not one that holds no place: it throws. */
    suspend fun held(): KeptPlace = KeptPlace(readOrThrow().orEmpty().ifBlank { null })
    suspend fun set(place: String) = write(place.trim())

    companion object {
        const val STORAGE_KEY = "place_here"
        fun stored(storage: ai.ciris.mobile.shared.platform.SecureStorage) = PlaceHereStore(
            read = { storage.get(STORAGE_KEY).getOrNull() },
            write = { storage.save(STORAGE_KEY, it) },
            readOrThrow = { storage.get(STORAGE_KEY).getOrThrow() },
        )
    }
}
