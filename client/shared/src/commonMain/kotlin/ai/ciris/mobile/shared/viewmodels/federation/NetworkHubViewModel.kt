package ai.ciris.mobile.shared.viewmodels.federation

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.federation.FederationIdentityResponse
import ai.ciris.mobile.shared.viewmodels.Reading
import ai.ciris.mobile.shared.viewmodels.readingOf
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/**
 * The two reads of the Network hub (CSD-051), for one visit: the screen makes this as it opens and asks from it, so
 * nothing that an earlier visit or another page was answered is drawn as this visit's (CSD/5 L3), and a read ends with
 * the visit that asked it.
 */
class NetworkHubViewModel(
    private val apiClient: CIRISApiClient,
) : ViewModel() {

    private val _key = MutableStateFlow<Reading<String?>>(Reading.Idle)

    /** This device's own key id. An answer of null is the device saying that it has none it can read. */
    val key: StateFlow<Reading<String?>> = _key.asStateFlow()

    private val _federationId = MutableStateFlow<Reading<FederationIdentityResponse?>>(Reading.Idle)

    /** The AI assistant's identity. An answer of null is the assistant saying that it isn't there yet. */
    val federationId: StateFlow<Reading<FederationIdentityResponse?>> = _federationId.asStateFlow()

    /** Asks this device for its key. */
    suspend fun readKey() {
        _key.value = Reading.Pending
        _key.value = readingOf { apiClient.getFederationSignerKeyId() }.servedEverywhere()
    }

    /**
     * Asks the AI assistant for its identity, once in a visit, and not before the read of the key has ended, either way.
     * For a caller that knows of an AI assistant: with none there is nobody to ask.
     */
    suspend fun readFederationId() {
        key.first { it is Reading.Answered || it is Reading.NotAnswered }
        if (_federationId.value != Reading.Idle) return
        _federationId.value = Reading.Pending
        try {
            _federationId.value = readingOf { apiClient.getFederationIdentityAggregate() }
        } finally {
            // Given up before it ended: nothing was asked, as far as the next caller is concerned.
            if (_federationId.value == Reading.Pending) _federationId.value = Reading.Idle
        }
    }
}
