package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CheckState
import ai.ciris.mobile.shared.api.LlmConfigCheck
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.servedEverywhere
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What Add sends: all three were on the screen when it was pressed. */
data class CloudProviderToAdd(val provider: CloudProvider, val key: String, val model: String) {
    /** The key stays out of every text this is turned into. */
    override fun toString(): String = "CloudProviderToAdd(${provider.id}, $model)"
}

/**
 * The cloud form of the AI settings page (CSD-021 `add`): a provider, the person's key for it, and a model from the list
 * that the check of the two brought.
 *
 * What a check says is about one provider and one key, and is let go with either of them (CSD/5 L11, CIRISClient#80): its
 * verdict on the key, its models, the one picked, its failure, and the check itself while it is still out. The key is
 * held only here, for as long as the form needs it: it goes with the provider it was typed for, and [take] is the last
 * that is seen of it.
 */
class CloudProviderForm(
    private val scope: CoroutineScope,
    private val ask: suspend (provider: CloudProvider, key: String) -> LlmConfigCheck,
) {
    var isOpen by mutableStateOf(false)
        private set
    var provider by mutableStateOf(CLOUD_PROVIDERS.first())
        private set
    var key by mutableStateOf("")
        private set
    var check by mutableStateOf<LlmRead<LlmConfigCheck>>(LlmRead.Idle)
        private set
    var model by mutableStateOf<String?>(null)
        private set

    private var asking: Job? = null

    /** The models the check brought, the provider's own or saved ones; none before it and after it failed. */
    val models: List<ModelInfo> get() = check.answer()?.availableModels.orEmpty()

    /** Check is offered with a key, while no check is out and no models are held. */
    val canCheck: Boolean get() = key.isNotBlank() && check != LlmRead.Loading && models.isEmpty()

    fun toggle() {
        isOpen = !isOpen
    }

    fun pickProvider(id: String) {
        val picked = CLOUD_PROVIDERS.firstOrNull { it.id == id } ?: return
        if (picked == provider) return
        provider = picked
        // The key was typed for the provider before (CIRISClient#744).
        key = ""
        letCheckGo()
    }

    fun typeKey(typed: String) {
        if (typed == key) return
        key = typed
        letCheckGo()
    }

    fun pickModel(id: String) {
        if (models.any { it.id == id }) model = id
    }

    /** Check Key & Fetch Models: one question, for the provider and the key that are on the screen now. */
    fun runCheck() {
        if (!canCheck) return
        letCheckGo()
        check = LlmRead.Loading
        val asked = provider
        // A key that was pasted with a space or a new line around it is refused for that alone.
        val with = key.trim()
        asking = scope.launch {
            val came: LlmRead<LlmConfigCheck> = try {
                LlmRead.Ok(ask(asked, with))
            } catch (e: Exception) {
                if (e is CancellationException && !currentCoroutineContext().isActive) throw e
                LlmRead.Failed(ReadFailure.of(e).servedEverywhere())
            }
            check = came
            model = came.answer()?.let(::pickedForThePerson)
        }
    }

    /** What Add sends, or null while no model is picked. The form is closed with it, and the key is gone from it. */
    fun take(): CloudProviderToAdd? {
        val picked = model ?: return null
        val taken = CloudProviderToAdd(provider, key.trim(), picked)
        key = ""
        letCheckGo()
        isOpen = false
        return taken
    }

    private fun letCheckGo() {
        asking?.cancel()
        asking = null
        check = LlmRead.Idle
        model = null
    }
}

/**
 * The model that is picked for the person: only from a list the PROVIDER gave. Choosing a saved one on their behalf is
 * what shipped a configuration that could never work (CIRISAgent#1062).
 */
private fun pickedForThePerson(check: LlmConfigCheck): String? {
    if (check.models != CheckState.OK) return null
    val offered = check.availableModels
    return (offered.firstOrNull { it.cirisRecommended } ?: offered.firstOrNull { it.cirisCompatible } ?: offered.firstOrNull())?.id
}
