package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What the person's own federation ID is called, and the forms it is handed out in
 * (CIRISClient#405). The node serves the name (server 0.6.7+, `src/names.rs`):
 * `GET /v1/self/name` answers `{display_name, source, of}`, adopting the label typed when
 * the key was made the first time it is read; `PUT /v1/self/name {display_name}` changes it
 * and writes it into each room the person is in, so the people they share a room with read
 * it and nobody else does. The two codes are `GET /v1/self/contact-code`: the long one names
 * every reachable device (`nodes` absent), the short one names none (`nodes=none`).
 */
interface OwnIdentityApi {
    /** (key id, display name): `GET {nodeUrl}/v1/self/name`. */
    suspend fun readName(nodeUrl: String): Pair<String?, String?>
    /** `PUT {nodeUrl}/v1/self/name {display_name}`. */
    suspend fun writeName(nodeUrl: String, name: String)
    /** The contact code's display form: `GET {nodeUrl}/v1/self/contact-code?nodes=`. */
    suspend fun code(nodeUrl: String, nodes: String?): String
}

class ClientOwnIdentityApi(private val client: CIRISApiClient) : OwnIdentityApi {
    override suspend fun readName(nodeUrl: String) = client.getSelfName(localNodeUrl = nodeUrl)
    override suspend fun writeName(nodeUrl: String, name: String) = client.putSelfName(name, localNodeUrl = nodeUrl)
    override suspend fun code(nodeUrl: String, nodes: String?): String = client.getContactCode(nodes, nodeUrl = nodeUrl).code
}

/** The person's own federation ID, as the identity block draws it. */
data class OwnIdentity(
    /** The full key id (`urn:ietf:params:oauth:ckt:sha-256:…`), or null before the node said. */
    val keyId: String? = null,
    /** The name the node serves; null when none is stated. */
    val name: String? = null,
    /** The long code (every reachable device), when read. */
    val longCode: String? = null,
    /** The short code (the federation ID alone, `nodes=none`), when read. */
    val shortCode: String? = null,
    val loading: Boolean = false,
    /** The name could not be read (no answer, or the node's refusal id). */
    val readFailed: Boolean = false,
)

/** The rename, from the field to the node's answer. */
sealed interface OwnRename {
    data object Closed : OwnRename
    /** The field is open with [draft]; [confirming] is the confirm that says who sees it. */
    data class Editing(val draft: String, val confirming: Boolean = false) : OwnRename
    data object Saving : OwnRename
    /** The node took it. */
    data class Done(val name: String) : OwnRename
    /** Refused by id (`names.not_a_name`, `names.store_unavailable`), or no answer (null). */
    data class Refused(val reasonId: String?, val draft: String) : OwnRename
}

class OwnIdentityViewModel(
    private val api: OwnIdentityApi,
    private val nodeUrl: () -> String = { CIRISApiClient.LOCAL_NODE_URL },
) : ViewModel() {
    private val _identity = MutableStateFlow(OwnIdentity())
    val identity: StateFlow<OwnIdentity> = _identity.asStateFlow()

    private val _rename = MutableStateFlow<OwnRename>(OwnRename.Closed)
    val rename: StateFlow<OwnRename> = _rename.asStateFlow()

    /** Read the name and both codes. Each read is on its own: one that fails leaves the others drawn. */
    fun load() {
        val url = nodeUrl()
        _identity.update { it.copy(loading = true, readFailed = false) }
        viewModelScope.launch {
            try {
                val (of, name) = api.readName(url)
                _identity.update { it.copy(keyId = of ?: it.keyId, name = name?.takeIf { n -> n.isNotBlank() }, loading = false) }
                if (of != null && name != null) ai.ciris.mobile.shared.ceg.PersonNames.learnOwn(of, name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "own name not read: ${(e as? NodeRefusal)?.reasonId ?: e::class.simpleName}")
                _identity.update { it.copy(loading = false, readFailed = true) }
            }
        }
        viewModelScope.launch { readCode(url, null) }
        viewModelScope.launch { readCode(url, "none") }
    }

    private suspend fun readCode(url: String, nodes: String?) {
        try {
            val c = api.code(url, nodes)
            _identity.update { if (nodes == null) it.copy(longCode = c) else it.copy(shortCode = c) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "own ${if (nodes == null) "long" else "short"} code not read: ${(e as? NodeRefusal)?.reasonId ?: e::class.simpleName}")
        }
    }

    fun startRename() {
        _rename.value = OwnRename.Editing(_identity.value.name.orEmpty())
    }

    fun editDraft(text: String) {
        _rename.update { r -> if (r is OwnRename.Editing) r.copy(draft = text) else OwnRename.Editing(text) }
    }

    /** Save asks first: the confirm names who will see the name. A blank or unchanged name asks nothing. */
    fun askConfirm() {
        val r = _rename.value as? OwnRename.Editing ?: return
        val draft = r.draft.trim()
        if (draft.isEmpty() || draft == _identity.value.name) return
        _rename.value = r.copy(confirming = true)
    }

    fun cancel() {
        _rename.value = OwnRename.Closed
    }

    /** The confirm's yes: `PUT /v1/self/name`. Nothing reaches the node before it. */
    fun confirm() {
        val r = _rename.value as? OwnRename.Editing ?: return
        if (!r.confirming) return
        val draft = r.draft.trim()
        val url = nodeUrl()
        _rename.value = OwnRename.Saving
        viewModelScope.launch {
            try {
                api.writeName(url, draft)
                _identity.update { it.copy(name = draft) }
                _identity.value.keyId?.let { ai.ciris.mobile.shared.ceg.PersonNames.learnOwn(it, draft) }
                _rename.value = OwnRename.Done(draft)
            } catch (e: CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                _rename.value = OwnRename.Refused(e.reasonId, draft)
            } catch (e: Exception) {
                _rename.value = OwnRename.Refused(null, draft)
            }
        }
    }

    private companion object {
        const val TAG = "OwnIdentityVM"
    }
}
