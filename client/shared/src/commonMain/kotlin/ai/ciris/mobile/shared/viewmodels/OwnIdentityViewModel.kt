package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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

/** What the last read of the name came to. Each has its own line on the block (CSD-092). */
sealed interface OwnNameRead {
    /** Nothing was asked. */
    data object Idle : OwnNameRead
    data object Loading : OwnNameRead
    /** The node answered: [OwnIdentity.name], or none is stated. */
    data object Read : OwnNameRead
    /** The node said no, by its id. */
    data class Refused(val reasonId: String) : OwnNameRead
    /** No answer, or one that names no reason. */
    data object Failed : OwnNameRead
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
    val read: OwnNameRead = OwnNameRead.Idle,
)

/** The rename, from the field to the node's answer. */
sealed interface OwnRename {
    data object Closed : OwnRename
    /** The field is open with [draft]; [confirming] is the confirm that says who sees it. */
    data class Editing(val draft: String, val confirming: Boolean = false) : OwnRename
    data object Saving : OwnRename
    /** The node took it. */
    data class Done(val name: String) : OwnRename
    /** The node said no: by id (`names.not_a_name`, `names.store_unavailable`), or without one (null). */
    data class Refused(val reasonId: String?, val draft: String) : OwnRename
    /** No answer: not known. The name is read again and drawn beside the line that says so. */
    data class NotKnown(val draft: String) : OwnRename
}

class OwnIdentityViewModel(
    private val api: OwnIdentityApi,
    private val nodeUrl: () -> String = { CIRISApiClient.LOCAL_NODE_URL },
) : ViewModel() {
    private val _identity = MutableStateFlow(OwnIdentity())
    val identity: StateFlow<OwnIdentity> = _identity.asStateFlow()

    private val _rename = MutableStateFlow<OwnRename>(OwnRename.Closed)
    val rename: StateFlow<OwnRename> = _rename.asStateFlow()

    private var nameRead: Job? = null
    private var codeReads: Job? = null

    /**
     * The block is drawn, on Share my contact code or on Devices & keys: the name and both codes are read afresh, and
     * nothing of the last visit stands while they are out or after one fails (CIRISClient#701). A rename left open is
     * closed and its last outcome put away; one whose answer is still out is waited for. Each read is on its own: one
     * that fails leaves the others drawn.
     */
    fun load() {
        val url = nodeUrl()
        codeReads?.cancel()
        _identity.value = OwnIdentity()
        if (_rename.value != OwnRename.Saving) _rename.value = OwnRename.Closed
        readName(url)
        codeReads = viewModelScope.launch {
            launch { readCode(url, null) }
            launch { readCode(url, "none") }
        }
    }

    /**
     * A page that only wants to know whether there is a name, for whoever is signed in where ([session]): read once for
     * each, again after a read that failed, and nothing else is touched.
     */
    fun wantName(session: Any) {
        if (session == nameFor && _identity.value.read !in listOf(OwnNameRead.Idle, OwnNameRead.Failed)) return
        nameFor = session
        readName(nodeUrl())
    }

    private var nameFor: Any? = null

    private fun readName(url: String) {
        nameRead?.cancel()
        _identity.update { it.copy(keyId = null, name = null, read = OwnNameRead.Loading) }
        nameRead = viewModelScope.launch {
            try {
                val (of, name) = api.readName(url)
                _identity.update { it.copy(keyId = of, name = name?.takeIf { n -> n.isNotBlank() }, read = OwnNameRead.Read) }
                if (of != null && name != null) ai.ciris.mobile.shared.ceg.PersonNames.learnOwn(of, name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = (e as? NodeRefusal)?.reasonId
                PlatformLogger.w(TAG, "own name not read: ${reason ?: e::class.simpleName}")
                _identity.update { it.copy(read = reason?.let { id -> OwnNameRead.Refused(id) } ?: OwnNameRead.Failed) }
            }
        }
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
            } catch (e: Exception) {
                val refusal = (e as? NodeRefusal)?.takeUnless { it.isNoAnswer() }
                if (refusal != null) {
                    _rename.value = OwnRename.Refused(refusal.reasonId, draft)
                } else {
                    // Not known: the name the node holds now is read and drawn. Nothing is sent again.
                    _rename.value = OwnRename.NotKnown(draft)
                    readName(url)
                }
            }
        }
    }

    private companion object {
        const val TAG = "OwnIdentityVM"
    }
}
