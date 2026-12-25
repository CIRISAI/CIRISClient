package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.federation.OwnedNodesDto
import ai.ciris.mobile.shared.models.safety.AgeAssurance
import ai.ciris.mobile.shared.models.safety.AgeBand
import ai.ciris.mobile.shared.models.safety.AssuranceLevel
import ai.ciris.mobile.shared.models.safety.ExistenceVerdict
import ai.ciris.mobile.shared.models.safety.ModerationDuty
import ai.ciris.mobile.shared.models.safety.ModerationResponse
import ai.ciris.mobile.shared.models.safety.NamedModeratorResponse
import ai.ciris.mobile.shared.models.safety.SafetyHonesty
import ai.ciris.mobile.shared.models.safety.SafetyStatusResponse
import ai.ciris.mobile.shared.models.safety.WatchlistClass
import ai.ciris.mobile.shared.models.safety.WatchlistEnable
import ai.ciris.mobile.shared.models.safety.WatchlistHonesty
import ai.ciris.mobile.shared.models.safety.WatchlistListResponse
import ai.ciris.mobile.shared.models.safety.WatchlistMode
import ai.ciris.mobile.shared.models.safety.WatchlistResponse
import ai.ciris.mobile.shared.platform.errorForLog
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

private const val TAG = "SafetyViewModel"

/** The device's own key could not be read. Never "this device has no identity": a device always has a key, and says so. */
private const val OWN_KEY_UNREAD = "mobile.safety_own_key_unread"

/** What a press names when a field it needs is blank. The line goes when that field is typed into. */
private const val COMMUNITY_REQUIRED = "mobile.moderation_community_required"
private const val SUBJECT_REQUIRED = "mobile.moderation_subject_required"
private const val ALLEGATION_REQUIRED = "mobile.moderation_allegation_required"
private const val GROUP_REQUIRED = "mobile.child_safety_group_required"
private const val WATCHLIST_ID_REQUIRED = "mobile.child_safety_watchlist_id_required"

/**
 * The node calls the Safety card makes (CSD-066 §3), as an interface so the
 * view model is driven by a fake in `SafetyCardTest`. Every call goes to the
 * LOCAL node (`CIRISApiClient.LOCAL_NODE_URL`); the app does no crypto.
 */
interface SafetyApi {
    /** `GET /v1/setup/owned-nodes` — `owner` is the bound owner's fed-ID, the PERSON. */
    suspend fun ownedNodes(): OwnedNodesDto

    /** `GET /v1/federation/self-key-record` — the NODE's own signer key, not the person. */
    suspend fun selfKeyId(): String

    /** `GET /v1/safety/status/{key_id}`. */
    suspend fun safetyStatus(keyId: String): SafetyStatusResponse

    /** `GET /v1/safety/watchlist/{group_key_id}`. */
    suspend fun watchlist(groupKeyId: String): WatchlistListResponse

    /** `POST /v1/safety/watchlist` — hybrid-signed on the node; throws [NodeRefusal] on a non-2xx. */
    suspend fun setWatchlist(
        signerKeyId: String,
        groupKeyId: String,
        watchlistId: String,
        watchlistClass: WatchlistClass,
        enabled: Boolean,
        mode: WatchlistMode,
        routeToModerator: String?,
    ): WatchlistResponse

    /** `POST /v1/safety/moderation` — a ModerationEvent; throws on a non-2xx. */
    suspend fun fileModeration(
        signerKeyId: String,
        communityKeyId: String,
        duty: ModerationDuty,
        allegationType: String,
        targetKeyIds: List<String>,
        note: String?,
    ): ModerationResponse

    /** `POST /v1/safety/flag` — returns the flag id; throws [NodeRefusal] on a non-2xx. */
    suspend fun flagSubject(
        signerKeyId: String,
        communityKeyId: String,
        subjectKeyId: String,
        contentClass: String,
        action: String,
    ): String

    /** `GET /v1/safety/named-moderator/{community_key_id}` — the CC 4.5.4 existence verdict. */
    suspend fun namedModerator(communityKeyId: String): NamedModeratorResponse

    /** `POST /v1/self/age {band}` — owner-session; the node signs as the owner's fed-ID. */
    suspend fun setAgeSelf(band: AgeBand): String
}

/**
 * `GET /v1/self/age`'s band as the posture the Safety card draws. The node's
 * minor bands (`minor`, `under_13`, `13_15`, `16_17`) are one band here; `adult`
 * is adult; anything else (`unknown`: nothing stated, a statement that raises
 * nothing, or an expired one) is no band on record, never a guess. Always
 * self-declared: 0.6 has no verified rung.
 */
internal fun selfAgeStatus(keyId: String, band: String): SafetyStatusResponse {
    val read = when (band) {
        "minor", "under_13", "13_15", "16_17" -> AgeBand.MINOR
        "adult" -> AgeBand.ADULT
        else -> null
    }
    return SafetyStatusResponse(
        keyId = keyId,
        ageAssurance = read?.let { AgeAssurance(it, AssuranceLevel.SELF_DECLARED) },
        honesty = SafetyHonesty(),
        ownStatementOnly = true,
    )
}

/**
 * The sentence under "Your protective posture" (CIRISClient#379). A band is its own line. No band
 * from the 0.5 aggregate read is the protective default that node applies. No band from a 0.6
 * node's `GET /v1/self/age` ([ownStatementOnly]) says that nothing is on record, and no more: since
 * 0.6.10 a stated adult reads `adult` there, and the node gates nothing on the band.
 */
internal fun postureLineKey(band: AgeBand?, ownStatementOnly: Boolean): String = when (band) {
    AgeBand.ADULT -> "mobile.child_safety_posture_adult"
    AgeBand.MINOR -> "mobile.child_safety_posture_minor"
    null -> if (ownStatementOnly) "mobile.child_safety_posture_nothing_recorded" else "mobile.child_safety_posture_unknown"
}

/** [SafetyApi] over the real client. */
class ClientSafetyApi(private val client: CIRISApiClient) : SafetyApi {
    override suspend fun ownedNodes(): OwnedNodesDto = client.getOwnedNodes()
    override suspend fun selfKeyId(): String = client.getSelfKeyRecord(CIRISApiClient.LOCAL_NODE_URL).keyId
    /**
     * The 0.5 aggregate read first. A 0.6 node serves none of the safety routes, but it
     * does hold the owner's own stated band at `GET /v1/self/age` (0.6.4+), so a
     * failed aggregate read asks that. If that fails too, the FIRST failure is
     * the one reported: the screen keeps its "not on this node" state.
     */
    override suspend fun safetyStatus(keyId: String): SafetyStatusResponse = try {
        client.getSafetyStatus(keyId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val band = try {
            client.getAgeSelf()
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            throw e
        }
        selfAgeStatus(keyId, band)
    }
    override suspend fun watchlist(groupKeyId: String): WatchlistListResponse = client.getWatchlist(groupKeyId)
    override suspend fun setWatchlist(
        signerKeyId: String,
        groupKeyId: String,
        watchlistId: String,
        watchlistClass: WatchlistClass,
        enabled: Boolean,
        mode: WatchlistMode,
        routeToModerator: String?,
    ): WatchlistResponse = client.setWatchlist(
        signerKeyId = signerKeyId,
        groupKeyId = groupKeyId,
        watchlistId = watchlistId,
        watchlistClass = watchlistClass,
        enabled = enabled,
        mode = mode,
        routeToModerator = routeToModerator,
    )
    override suspend fun fileModeration(
        signerKeyId: String,
        communityKeyId: String,
        duty: ModerationDuty,
        allegationType: String,
        targetKeyIds: List<String>,
        note: String?,
    ): ModerationResponse = client.fileModeration(signerKeyId, communityKeyId, duty, allegationType, targetKeyIds, note)
    override suspend fun flagSubject(
        signerKeyId: String,
        communityKeyId: String,
        subjectKeyId: String,
        contentClass: String,
        action: String,
    ): String = client.flagSubject(signerKeyId, communityKeyId, subjectKeyId, contentClass, action)
    override suspend fun namedModerator(communityKeyId: String): NamedModeratorResponse =
        client.getNamedModerator(communityKeyId)
    override suspend fun setAgeSelf(band: AgeBand): String =
        client.setAgeSelf(ai.ciris.mobile.shared.viewmodels.AgeBandWire.tokenOf(band))
}

/**
 * The last read of a group's enables. Four states, four renderings: an empty
 * list, a failed read and a group never asked about must not look alike on a
 * mechanism whose default is "off" (CSD-066 §2).
 */
sealed interface WatchlistRead {
    data object NotAsked : WatchlistRead
    data object Loading : WatchlistRead
    data class Loaded(val enables: List<WatchlistEnable>, val honesty: WatchlistHonesty?) : WatchlistRead
    data class Failed(val failure: ReadFailure) : WatchlistRead
}

/**
 * Why the node did not take a watchlist enable/disable. [Unsigned] is the
 * node asking for the moderate-holder's request signature (`x-ciris-signing-key-id` +
 * Ed25519/ML-DSA), which this app does not produce: not a wrong password, and
 * not "not a holder" — that is [NotAHolder], the 403.
 */
sealed interface WatchlistWriteRefusal {
    data object Unsigned : WatchlistWriteRefusal
    data object NotAHolder : WatchlistWriteRefusal
    /** Any other no, as the device gave it: the page makes the sentence of it. */
    data class Refused(val refusal: NodeRefusal) : WatchlistWriteRefusal
    data object Failed : WatchlistWriteRefusal

    companion object {
        fun of(e: Throwable): WatchlistWriteRefusal = when {
            e is NodeRefusal && e.statusCode == 401 -> Unsigned
            e is NodeRefusal && e.statusCode == 403 -> NotAHolder
            // A 5xx is no answer about whether the change was made, not a refusal.
            e is NodeRefusal && e.statusCode >= 500 -> Failed
            e is NodeRefusal -> Refused(e)
            else -> Failed
        }
    }
}

/** Restating the owner's self-declared band from the Safety card (`POST /v1/self/age`). */
sealed interface AgeRestate {
    data object Idle : AgeRestate
    data class Working(val band: AgeBand) : AgeRestate
    data class Recorded(val band: AgeBand) : AgeRestate
    /** The device said no, and why ([refusal]): nothing was recorded. */
    data class Failed(val band: AgeBand, val refusal: NodeRefusal) : AgeRestate
    /** The node gave no answer at all: whether the band was recorded is not known. */
    data class Unanswered(val band: AgeBand) : AgeRestate
}

/**
 * UI state for the holistic SAFETY surface (moderation + child-safety cards).
 *
 * The app holds NO keys and performs NO crypto: this VM only DRIVES the local
 * node's `/v1/safety/` endpoints and surfaces the results. The caller's
 * identity key_id is resolved by probing the local node's self-key-record (it
 * becomes both the `signer_key_id` for actions and the `key_id` for status).
 */
data class SafetyState(
    // ── Caller identity (probed from the local node) ──
    /** This device's federation key_id, or null until probed (no identity yet). */
    val selfKeyId: String? = null,
    val identityProbed: Boolean = false,

    // ── Protective posture (GET /v1/safety/status/{key_id}) ──
    /**
     * WHOSE posture the card shows: the bound owner's fed-ID (the person),
     * read from owned-nodes `owner`; only an unclaimed node falls back to its
     * own signer key. Null until resolved. The read is gated to THIS key on
     * the client — the node serves the status and age-assurance reads to any
     * caller, and this card never asks about anyone else (CSD-066 §3).
     */
    val subjectKeyId: String? = null,
    /** True when [subjectKeyId] is the owner's fed-ID; false when it is the node's key (unclaimed). */
    val subjectIsOwner: Boolean = false,
    /**
     * Why whose posture this is could not be resolved: the owned-nodes read
     * FAILED. Not "unclaimed" — only a successful answer naming no owner is
     * that — so no posture is read and the node key is never substituted.
     */
    val subjectFailure: ReadFailure? = null,
    val ageAssurance: AgeAssurance? = null,
    /** The posture came from the owner's own statement read (a 0.6 node), see [postureLineKey]. */
    val postureOwnStatementOnly: Boolean = false,
    val statusHonesty: SafetyHonesty? = null,
    val statusLoading: Boolean = false,
    /** Why the posture could not be read — never rendered as "no band on record". */
    val statusFailure: ReadFailure? = null,
    val ageRestate: AgeRestate = AgeRestate.Idle,

    // ── Moderation card ──
    /** The community key_id the report / named-moderator lookup is scoped to. */
    val communityKeyId: String = "",
    val selectedDuty: ModerationDuty = ModerationDuty.MODERATE,
    /** The `moderation:{allegation_type}` token (free-vocab). */
    val allegationType: String = "",
    /** Comma-separated target key_ids the report names (optional). */
    val targetKeyIdsRaw: String = "",
    val reportNote: String = "",
    val filing: Boolean = false,
    // ── Flag a subject (POST /v1/safety/flag) ──
    val flagSubjectKeyId: String = "",
    /** `infohazard` | `reported`. */
    val flagClass: String = "reported",
    /** `flag` | `clear`. */
    val flagAction: String = "flag",
    val flagging: Boolean = false,
    val lastFlagId: String? = null,
    /** Result of the last filing: the attestation id, or null. */
    val lastModerationAttestationId: String? = null,

    // ── Named-moderator existence invariant (GET /v1/safety/named-moderator) ──
    val namedModeratorLoading: Boolean = false,
    val namedModeratorVerdict: ExistenceVerdict? = null,
    /** Always true on the wire — surfaced verbatim (better no group than one
     *  with no moderator). */
    val namedModeratorFailsSecure: Boolean = true,
    /**
     * Why the last verdict read produced no verdict. Its own field, never the
     * shared [error]: on a fail-secure invariant "we could not ask" and "this
     * community has no moderator" are opposites, and a null verdict alone
     * cannot tell them apart from "never asked" (CSD-065 §2).
     */
    val namedModeratorFailure: ReadFailure? = null,

    // ── Child-safety / watchlist card ──
    /** The group key_id the watchlist applies to (you must hold `moderate`). */
    val watchlistGroupKeyId: String = "",
    val watchlistId: String = "",
    val watchlistClass: WatchlistClass = WatchlistClass.OTHER_CONTENT,
    val watchlistMode: WatchlistMode = WatchlistMode.ALERT_ONLY,
    val routeToModerator: String = "",
    val watchlistLoading: Boolean = false,
    val watchlistEnables: List<WatchlistEnable> = emptyList(),
    val watchlistHonesty: WatchlistHonesty? = null,
    /** The typed read: what the enables list, the empty line, the spinner and the failure render from. */
    val watchlistRead: WatchlistRead = WatchlistRead.NotAsked,
    val watchlistMutating: Boolean = false,
    /** The node's answer to the last enable/disable, when it did not take it. */
    val watchlistWriteRefusal: WatchlistWriteRefusal? = null,

    // ── Shared ──
    /** The line under the forms: a key of the bundle, or the device's own words where the bundle has none for its reason. */
    val error: String? = null,
    /** A write got no answer, so it is not known whether it was recorded. Drawn as the `mobile.safety_no_answer` key. */
    val noAnswer: Boolean = false,
    /** What a write that was taken came to: a key of the bundle. */
    val message: String? = null,
)

/**
 * Drives the **holistic SAFETY surface** — moderation + child-safety, built
 * AHEAD of content. Every action is a localhost call to THIS device's local node
 * (`http://127.0.0.1:8080`). The app does NO crypto; the node's substrate signs
 * + runs the admission gates (the §11.10 duty gate, the CC 4.5.4 existence
 * invariant). 403s from non-duty-holders are surfaced honestly.
 */
class SafetyViewModel(
    private val apiClient: CIRISApiClient,
    /** The Safety card's node calls. The real client's by default; a fake in tests. */
    private val api: SafetyApi = ClientSafetyApi(apiClient),
) : ViewModel() {

    private val _state = MutableStateFlow(SafetyState())
    val state: StateFlow<SafetyState> = _state.asStateFlow()

    /**
     * Probe THIS device's local node for the caller's federation key_id, then
     * load the protective posture (age assurance) for the PERSON. The node key
     * is the `signer_key_id` for moderation/watchlist actions; the posture's
     * subject is the bound owner's fed-ID (owned-nodes `owner`), the way
     * IdentityManagement resolves it — a node's signer key has no age, and
     * asking about it drew "unknown" for a person who had declared a band
     * (CSD-066 §3). Only an unclaimed node falls back to its own key.
     * If the node holds no identity yet, the cards surface that honestly.
     */
    fun probeIdentityAndStatus() {
        // What the last visit read is let go: until this one is answered nobody knows whose posture it is, or what it says.
        // Its lines too: Moderation and Child safety share this state, and one's line is no answer on the other.
        _state.value = _state.value.copy(
            identityProbed = false, subjectKeyId = null, subjectIsOwner = false, subjectFailure = null,
            ageAssurance = null, postureOwnStatementOnly = false, statusHonesty = null, statusFailure = null,
            error = null, noAnswer = false, message = null, watchlistWriteRefusal = null,
            ageRestate = _state.value.ageRestate.takeIf { it is AgeRestate.Working } ?: AgeRestate.Idle,
            lastFlagId = null, lastModerationAttestationId = null,
        )
        viewModelScope.launch {
            var keyFailure: Throwable? = null
            val keyId = try {
                api.selfKeyId()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "probeIdentity: self key unreadable: ${errorForLog(e)}")
                keyFailure = e
                null
            }
            // The PERSON: the bound owner's fed-ID. A node's signer key has no
            // age; only an unclaimed node — a SUCCESSFUL owned-nodes answer
            // naming no owner — is asked about its own. A FAILED lookup is not
            // "unclaimed": substituting the node key there showed the wrong
            // posture and hid the owner's controls (Codex, PR #126).
            val owner: Result<String?> = try {
                Result.success(api.ownedNodes().owner?.takeIf { it.isNotBlank() })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "probeIdentity: owned-nodes unreadable (${errorForLog(e)}); whose posture is unresolved")
                Result.failure(e)
            }
            val failure = owner.exceptionOrNull()
            val ownerKey = owner.getOrNull()
            // The node never answers "no identity": a self-key read that failed
            // with no owner to fall back on is a failed read, not an absence.
            val subjectFailure = failure ?: if (ownerKey == null) keyFailure else null
            val subject = if (subjectFailure != null) null else ownerKey ?: keyId
            _state.value = _state.value.copy(
                selfKeyId = keyId,
                identityProbed = true,
                subjectKeyId = subject,
                subjectIsOwner = ownerKey != null,
                subjectFailure = subjectFailure?.let { ReadFailure.of(it) },
            )
            if (subject != null) loadStatus(subject)
        }
    }

    /**
     * Load the aggregate protective posture (`GET /v1/safety/status/{key_id}`)
     * — for the resolved subject only. A failed read is its own state
     * ([SafetyState.statusFailure]), never "no band on record".
     */
    fun loadStatus(keyId: String) {
        _state.value = _state.value.copy(statusLoading = true, statusFailure = null, error = null)
        viewModelScope.launch {
            try {
                val resp = api.safetyStatus(keyId)
                _state.value = _state.value.copy(
                    statusLoading = false,
                    ageAssurance = resp.ageAssurance,
                    postureOwnStatementOnly = resp.ownStatementOnly,
                    statusHonesty = resp.honesty,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "safety status read failed for $keyId: ${errorForLog(e)}")
                _state.value = _state.value.copy(
                    statusLoading = false,
                    ageAssurance = null,
                    postureOwnStatementOnly = false,
                    statusFailure = ReadFailure.of(e),
                )
            }
        }
    }

    /**
     * **(Re)state the owner's self-declared age band** — `POST /v1/self/age`,
     * the owner-session route the wizard uses. The node signs the attestation
     * as the OWNER's fed-ID; the app holds no keys. The federation route
     * (`POST /v1/safety/age-assurance`) wants a subject-signed request and is
     * not used. After the node answers, the posture is re-read from the node:
     * the card shows what the node recorded, not what was asked for.
     */
    fun restateAgeBand(band: AgeBand) {
        val s = _state.value
        if (s.ageRestate is AgeRestate.Working) return
        _state.value = s.copy(ageRestate = AgeRestate.Working(band), error = null, message = null)
        viewModelScope.launch {
            try {
                api.setAgeSelf(band)
                _state.value = _state.value.copy(ageRestate = AgeRestate.Recorded(band))
                _state.value.subjectKeyId?.let { loadStatus(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                PlatformLogger.w(TAG, "restateAgeBand: status=${e.statusCode}")
                if (e.statusCode >= 500) {
                    // A server error may follow a recorded write: not known, so read again.
                    _state.value = _state.value.copy(ageRestate = AgeRestate.Unanswered(band))
                    _state.value.subjectKeyId?.let { loadStatus(it) }
                } else {
                    _state.value = _state.value.copy(ageRestate = AgeRestate.Failed(band, e))
                }
            } catch (e: Exception) {
                // No answer: whether it was recorded is unknown, so read the posture again.
                PlatformLogger.w(TAG, "restateAgeBand: no answer: ${e::class.simpleName}")
                _state.value = _state.value.copy(ageRestate = AgeRestate.Unanswered(band))
                _state.value.subjectKeyId?.let { loadStatus(it) }
            }
        }
    }

    /**
     * Open the moderation forms for one item, from its menu (a chat message or
     * a file in a room): the community is the room, and the target and flag
     * subject are the item's AUTHOR key, since moderation acts on keys. What was typed about
     * another author, or in another room, is no report on this one, so it doesn't come along.
     */
    fun prefillFromItem(communityKeyId: String, authorKeyId: String) {
        val s = _state.value
        if (s.communityKeyId.trim() != communityKeyId || s.targetKeyIdsRaw.trim() != authorKeyId) {
            _state.value = s.copy(allegationType = "", reportNote = "")
        }
        setCommunityKeyId(communityKeyId)
        _state.value = _state.value.copy(
            targetKeyIdsRaw = authorKeyId,
            flagSubjectKeyId = authorKeyId,
            error = null,
            noAnswer = false,
            message = null,
        )
    }

    /** The line that named [key] as missing goes once that field is typed into. */
    private fun SafetyState.named(key: String): SafetyState = if (error == key) copy(error = null) else this

    /**
     * This device's own key, which goes with every report, flag and watchlist change. Asked again where the visit's own
     * read of it failed, or is still out. Null when it could not be read then either.
     */
    private suspend fun ownKey(): String? = _state.value.selfKeyId ?: try {
        api.selfKeyId().also { _state.value = _state.value.copy(selfKeyId = it) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        PlatformLogger.w(TAG, "own key unreadable: ${errorForLog(e)}")
        null
    }

    fun setFlagSubject(v: String) { _state.value = _state.value.copy(flagSubjectKeyId = v).named(SUBJECT_REQUIRED) }
    fun setFlagClass(v: String) { _state.value = _state.value.copy(flagClass = v) }
    fun setFlagAction(v: String) { _state.value = _state.value.copy(flagAction = v) }

    /** Flag or clear [SafetyState.flagSubjectKeyId] in the community (`POST /v1/safety/flag`); a non-moderator is refused by the node. */
    fun flagSubject() {
        val s = _state.value
        if (s.flagging) return
        val missing = when {
            s.communityKeyId.isBlank() -> COMMUNITY_REQUIRED
            s.flagSubjectKeyId.isBlank() -> SUBJECT_REQUIRED
            else -> null
        }
        if (missing != null) {
            _state.value = s.copy(error = missing, noAnswer = false, message = null)
            return
        }
        _state.value = s.copy(flagging = true, error = null, noAnswer = false, message = null, lastFlagId = null)
        viewModelScope.launch {
            val signer = ownKey()
            if (signer == null) {
                _state.value = _state.value.copy(flagging = false, error = OWN_KEY_UNREAD)
                return@launch
            }
            try {
                val id = api.flagSubject(
                    signerKeyId = signer,
                    communityKeyId = s.communityKeyId.trim(),
                    subjectKeyId = s.flagSubjectKeyId.trim(),
                    contentClass = s.flagClass,
                    action = s.flagAction,
                )
                _state.value = _state.value.copy(flagging = false, lastFlagId = id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(flagging = false).notTaken(e)
                if (_state.value.noAnswer) rereadAfterFlagNoAnswer(s.communityKeyId.trim())
            }
        }
    }

    // ── Moderation card setters ──
    /** The in-flight existence read, so an edit of the key can cancel it. */
    private var namedModeratorJob: Job? = null

    /**
     * A different community drops the last one's verdict: it answered about a key no longer on
     * screen. The read still in flight is cancelled and loading cleared, so a late answer can
     * never land under the edited key (a late `operate` there would be a false clean).
     */
    fun setCommunityKeyId(v: String) {
        val s = _state.value
        _state.value = if (v.trim() == s.communityKeyId.trim()) {
            s.copy(communityKeyId = v)
        } else {
            namedModeratorJob?.cancel()
            namedModeratorJob = null
            s.copy(
                communityKeyId = v,
                namedModeratorLoading = false,
                namedModeratorVerdict = null,
                namedModeratorFailure = null,
            ).named(COMMUNITY_REQUIRED)
        }
    }
    fun setDuty(d: ModerationDuty) { _state.value = _state.value.copy(selectedDuty = d) }
    fun setAllegationType(v: String) { _state.value = _state.value.copy(allegationType = v).named(ALLEGATION_REQUIRED) }
    fun setTargetKeyIdsRaw(v: String) { _state.value = _state.value.copy(targetKeyIdsRaw = v) }
    fun setReportNote(v: String) { _state.value = _state.value.copy(reportNote = v) }

    /**
     * **File a ModerationEvent** (`POST /v1/safety/moderation`). Admitted by the
     * node IFF the signer holds the duty or sits on a live delegated chain;
     * non-holders get a 403 surfaced here. The app does no crypto.
     */
    fun fileModeration() {
        val s = _state.value
        if (s.filing) return
        val missing = when {
            s.communityKeyId.isBlank() -> COMMUNITY_REQUIRED
            s.allegationType.isBlank() -> ALLEGATION_REQUIRED
            else -> null
        }
        if (missing != null) {
            _state.value = s.copy(error = missing, noAnswer = false, message = null)
            return
        }
        val targets = s.targetKeyIdsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        _state.value = s.copy(filing = true, error = null, noAnswer = false, message = null, lastModerationAttestationId = null)
        viewModelScope.launch {
            val signer = ownKey()
            if (signer == null) {
                _state.value = _state.value.copy(filing = false, error = OWN_KEY_UNREAD)
                return@launch
            }
            try {
                val resp = api.fileModeration(
                    signerKeyId = signer,
                    communityKeyId = s.communityKeyId.trim(),
                    duty = s.selectedDuty,
                    allegationType = s.allegationType.trim(),
                    targetKeyIds = targets,
                    note = s.reportNote.trim().ifBlank { null },
                )
                _state.value = _state.value.copy(
                    filing = false,
                    lastModerationAttestationId = resp.attestationId,
                    message = "mobile.moderation_report_filed",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(filing = false).notTaken(e)
                if (_state.value.noAnswer) rereadAfterReportNoAnswer(s.communityKeyId.trim())
            }
        }
    }

    /**
     * **Look up the named moderator** for the current community
     * (`GET /v1/safety/named-moderator/{community_key_id}`). Surfaces the CC
     * 4.5.4 existence verdict (operate / auto_promote / quiesce).
     */
    fun loadNamedModerator() {
        val community = _state.value.communityKeyId.trim()
        if (community.isBlank()) {
            _state.value = _state.value.copy(error = COMMUNITY_REQUIRED)
            return
        }
        readNamedModerator(community, clearError = true)
    }

    /**
     * What a report or a flag is told as that this device did not take. An answer that says no is a
     * refusal, and nothing was recorded: also the 404 with no reason of a device that has no such
     * route (0.6 and later). Only a failure of the device (5xx), or no answer at all, leaves open
     * whether it was recorded.
     */
    private fun SafetyState.notTaken(e: Exception): SafetyState {
        val refusal = (e as? NodeRefusal)?.takeIf { it.reasonId != null || it.statusCode in 400..499 }
            ?: return copy(noAnswer = true)
        val id = refusal.reasonId ?: if (refusal.statusCode == 404) "moderation.ladder.not_on_this_node" else "ceremony.refused"
        val said = id.takeIf { LocalizationHelper.getString(it) != it }
        return copy(error = (if (refusal.reasonId == null && refusal.statusCode != 404) refusal.detail else said) ?: said ?: refusal.detail ?: id)
    }

    /**
     * A report that got no answer may or may not have been recorded; the one read of the
     * community this screen has is asked again, and the no-answer line stays. No route reads the
     * filed rows back (0.6: pending), so the verdict is all the node can be asked.
     */
    private fun rereadAfterReportNoAnswer(community: String) = rereadIfStillShown(community)

    /** The same for a flag that got no answer. */
    private fun rereadAfterFlagNoAnswer(community: String) = rereadIfStillShown(community)

    private fun rereadIfStillShown(community: String) {
        if (community.isBlank() || _state.value.communityKeyId.trim() != community) return
        readNamedModerator(community, clearError = false)
    }

    private fun readNamedModerator(community: String, clearError: Boolean) {
        // The previous community's verdict is dropped the moment a new one is
        // asked about: a stale "Moderated" under a new key is a false clean.
        _state.value = _state.value.copy(
            namedModeratorLoading = true,
            namedModeratorVerdict = null,
            namedModeratorFailure = null,
            error = if (clearError) null else _state.value.error,
            noAnswer = if (clearError) false else _state.value.noAnswer,
        )
        namedModeratorJob?.cancel()
        namedModeratorJob = viewModelScope.launch {
            try {
                val resp = api.namedModerator(community)
                val now = _state.value
                // The key in the field is the one asked about, or the answer is dropped.
                if (now.communityKeyId.trim() != community) return@launch
                _state.value = now.copy(
                    namedModeratorLoading = false,
                    namedModeratorVerdict = resp.existence,
                    namedModeratorFailsSecure = resp.failsSecure,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "named-moderator read failed: ${errorForLog(e)}")
                val now = _state.value
                if (now.communityKeyId.trim() != community) return@launch
                _state.value = now.copy(
                    namedModeratorLoading = false,
                    namedModeratorFailure = ReadFailure.of(e),
                )
            }
        }
    }

    // ── Child-safety / watchlist setters ──
    /** A different group drops the last group's answer: it was about a key no longer on screen. */
    fun setWatchlistGroupKeyId(v: String) {
        val s = _state.value
        _state.value = if (v.trim() == s.watchlistGroupKeyId.trim()) {
            s.copy(watchlistGroupKeyId = v)
        } else {
            s.copy(
                watchlistGroupKeyId = v,
                watchlistRead = WatchlistRead.NotAsked,
                watchlistLoading = false,
                watchlistEnables = emptyList(),
                watchlistHonesty = null,
                watchlistWriteRefusal = null,
                message = null,
            ).named(GROUP_REQUIRED)
        }
    }
    fun setWatchlistId(v: String) { _state.value = _state.value.copy(watchlistId = v).named(WATCHLIST_ID_REQUIRED) }
    fun setWatchlistClass(c: WatchlistClass) { _state.value = _state.value.copy(watchlistClass = c) }
    fun setWatchlistMode(m: WatchlistMode) { _state.value = _state.value.copy(watchlistMode = m) }
    fun setRouteToModerator(v: String) { _state.value = _state.value.copy(routeToModerator = v) }

    /** Load the current watchlist enables + honesty block for the group. */
    fun loadWatchlist() {
        val group = _state.value.watchlistGroupKeyId.trim()
        if (group.isBlank()) {
            _state.value = _state.value.copy(error = GROUP_REQUIRED)
            return
        }
        // A new read drops the last group's list: a stale "nothing watched"
        // under a new key would be a false clean (the same rule as the
        // named-moderator verdict).
        _state.value = _state.value.copy(
            watchlistLoading = true,
            watchlistRead = WatchlistRead.Loading,
            watchlistEnables = emptyList(),
            error = null,
        )
        viewModelScope.launch {
            try {
                val resp = api.watchlist(group)
                // The key on screen changed while this answered: it is about another group.
                if (_state.value.watchlistGroupKeyId.trim() != group) return@launch
                _state.value = _state.value.copy(
                    watchlistLoading = false,
                    watchlistEnables = resp.enables,
                    watchlistHonesty = resp.honesty,
                    watchlistRead = WatchlistRead.Loaded(resp.enables, resp.honesty),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "watchlist read failed: ${errorForLog(e)}")
                if (_state.value.watchlistGroupKeyId.trim() != group) return@launch
                _state.value = _state.value.copy(
                    watchlistLoading = false,
                    watchlistRead = WatchlistRead.Failed(ReadFailure.of(e)),
                )
            }
        }
    }

    /** The field a watchlist change still needs, or null. */
    private fun SafetyState.watchlistMissing(): String? = when {
        watchlistGroupKeyId.isBlank() -> GROUP_REQUIRED
        watchlistId.isBlank() -> WATCHLIST_ID_REQUIRED
        else -> null
    }

    /**
     * Enable or Disable was pressed: [open] its confirm, and only over a change that can be sent. A blank field is named
     * in the line under the form, and so is this device's own key when it could not be read; then nothing opens.
     */
    fun beforeWatchlistChange(open: () -> Unit) {
        val s = _state.value
        if (s.watchlistMutating) return
        val missing = s.watchlistMissing()
        _state.value = s.copy(error = missing, message = null)
        if (missing != null) return
        if (s.selfKeyId != null) return open()
        viewModelScope.launch {
            if (ownKey() != null) open() else _state.value = _state.value.copy(error = OWN_KEY_UNREAD)
        }
    }

    /**
     * **Enable or disable** a per-group watchlist (`POST /v1/safety/watchlist`).
     * Opt-in, default OFF, per-group, NEVER global. `moderate`-gated; CSAM also
     * `takedown`-gated. Disable is a POST with `enabled=false` (the node emits a
     * `withdraws`). Non-authorized signers get a 403 surfaced here.
     */
    fun setWatchlistEnabled(enabled: Boolean) {
        val s = _state.value
        if (s.watchlistMutating) return
        val signer = s.selfKeyId
        val missing = s.watchlistMissing() ?: OWN_KEY_UNREAD.takeIf { signer == null }
        if (missing != null || signer == null) {
            _state.value = s.copy(error = missing)
            return
        }
        val group = s.watchlistGroupKeyId.trim()
        _state.value = s.copy(watchlistMutating = true, watchlistWriteRefusal = null, error = null, message = null)
        viewModelScope.launch {
            try {
                api.setWatchlist(
                    signerKeyId = signer,
                    groupKeyId = group,
                    watchlistId = s.watchlistId.trim(),
                    watchlistClass = s.watchlistClass,
                    enabled = enabled,
                    mode = s.watchlistMode,
                    routeToModerator = s.routeToModerator.trim().ifBlank { null },
                )
                if (_state.value.watchlistGroupKeyId.trim() != group) {
                    _state.value = _state.value.copy(watchlistMutating = false)
                    return@launch
                }
                _state.value = _state.value.copy(
                    watchlistMutating = false,
                    message = if (enabled) "mobile.child_safety_turned_on" else "mobile.child_safety_turned_off",
                )
                // What is on now is what the node lists, not what was asked for.
                loadWatchlist()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "watchlist write: ${errorForLog(e)}")
                if (_state.value.watchlistGroupKeyId.trim() != group) {
                    _state.value = _state.value.copy(watchlistMutating = false)
                    return@launch
                }
                val r = WatchlistWriteRefusal.of(e)
                _state.value = _state.value.copy(watchlistMutating = false, watchlistWriteRefusal = r)
                // No answer: whether it was made is unknown, so read what the node lists.
                if (r is WatchlistWriteRefusal.Failed) loadWatchlist()
            }
        }
    }

    fun clearMessages() { _state.value = _state.value.copy(error = null, message = null) }
}
