package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.AdminLadderCommitRequest
import ai.ciris.mobile.shared.models.AdminOpOutcome
import ai.ciris.mobile.shared.models.AdminOpResponse
import ai.ciris.mobile.shared.models.AdminPreviewOutcome
import ai.ciris.mobile.shared.models.AdminPreviewResponse
import ai.ciris.mobile.shared.models.AdminRefusal
import ai.ciris.mobile.shared.models.AdminSelectionDto
import ai.ciris.mobile.shared.models.CatalogueSource
import ai.ciris.mobile.shared.models.LadderRung
import ai.ciris.mobile.shared.models.selfreader.OwnerDelegationDto
import ai.ciris.mobile.shared.models.selfreader.SelfStandingOutcome
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "AdminLadderVM"

/**
 * UI state for the **graded enforcement ladder** (the `/v1/admin` routes).
 *
 * (Written without the glob: Kotlin block comments NEST, so a literal
 * `/v1/admin` followed by a star opens a comment inside this one and eats its
 * terminator. That cost one build.)
 *
 * The load-bearing invariant lives in this class and not in the screen:
 * [previewedSelection] and [preview] are captured TOGETHER by
 * [AdminLadderViewModel.runPreview], and a commit sends exactly that pair —
 * never the selection currently in the form. Every setter that touches a
 * hash-covered field drops both, so an edited selection cannot be signed under
 * a stale hash. If preview and commit could disagree, the pattern is defeated.
 */
data class AdminLadderState(
    // ── The selection (every field is covered by the selection hash) ──
    /** Rows authored BY this key — the key being judged, in almost every op. */
    val attestingKeyId: String = "",
    /**
     * **Many keys at once**, as pasted by the operator — newline / comma /
     * space separated, because a list arrives from wherever they keep it (an
     * incident ticket, a shell, a spreadsheet column) and reformatting it by
     * hand is exactly the tax this removes.
     *
     * Parsed by [parsedAttestingKeyIds]. Empty means the singular field alone
     * decides, so the ordinary one-subject act is unchanged.
     */
    val attestingKeyIdsRaw: String = "",
    /** `scores` / `delegates_to` / `withdraws` / … */
    val attestationType: String = "",
    /** One hierarchical dimension prefix. */
    val dimensionPrefix: String = "",
    /** RFC3339 lower bound on `asserted_at`. CHANGES THE SELECTION AND THE HASH. */
    val selectionAfter: String = "",

    // ── Attribution: MANDATORY, and not covered by the hash ──
    /** The `delegates_to` row the act is taken under. The node re-walks it. */
    val delegationId: String = "",
    /**
     * True while [delegationId] holds an id THIS app filled from the node's
     * list rather than one the operator typed, so a rung change can swap it
     * for one carrying the new rung's scope instead of carrying a wrong one.
     */
    val delegationPrefilled: Boolean = false,
    /** WHY. Recorded in the tombstone, never interpreted. */
    val reason: String = "",

    // ── Per-op extras (none of them covered by the hash) ──
    /** Quarantine only: the community whose authority the marker is filed under. */
    val communityId: String = "",
    /** Descend only: the OTHER authorities' delegation ids, comma/newline separated. */
    val quorumDelegationIdsRaw: String = "",
    /**
     * De-admit only: the history bound on the revocation. Deliberately its own
     * field, NOT the selection's `after` — it bounds what is revoked without
     * re-scoping the preview, so it does not invalidate the hash.
     */
    val revokedAfter: String = "",

    /**
     * The ladder as the node states it (`GET /v1/operations`), or the compiled
     * fallback until and unless it answers. Never empty: the fallback is the
     * starting value, and [catalogueSource] says which one this is.
     */
    val rungs: List<LadderRung> = LadderRung.fallback(),
    val catalogueSource: CatalogueSource = CatalogueSource.NotLoaded,
    val selectedOp: LadderRung = rungs.first(),

    // ── The node's own delegation ids (GET /v1/admin/self, CIRISServer#676) ──
    /** What the node returned for `owner_delegations`, and whether it could. */
    val nodeDelegations: NodeDelegations = NodeDelegations.NotLoaded,

    // ── Preview ──
    val previewing: Boolean = false,
    /** The preview that is currently ratifiable, or null. */
    val preview: AdminPreviewResponse? = null,
    /** The exact selection [preview]'s hash covers. Submitted verbatim. */
    val previewedSelection: AdminSelectionDto? = null,
    val previewRefusal: AdminRefusal? = null,
    /** Transport/parse fault while previewing — a third fact, not a refusal. */
    val previewError: String? = null,

    // ── Commit ──
    val confirmOpen: Boolean = false,
    /** Tier 3's typed acknowledgement. Compared against the localized ack word. */
    val descendAck: String = "",
    val committing: Boolean = false,
    val result: AdminOpResponse? = null,
    val commitRefusal: AdminRefusal? = null,
    val commitError: String? = null,
    /** The second look after a commit that got no answer (CSD-065 `held_rows_line`). */
    val heldRows: HeldRows = HeldRows.NOT_ASKED,
) {
    /** A hash may be presented only while a preview is held for THIS selection. */
    val canCommit: Boolean
        get() = preview != null &&
            previewedSelection != null &&
            delegationId.isNotBlank() &&
            reason.isNotBlank() &&
            (!selectedOp.requiresCommunityId || communityId.isNotBlank()) &&
            !committing

    /**
     * The node's delegations that carry the scope [selectedOp] requires. The
     * node re-checks it (`authority_scope_absent`); offering a row it will
     * refuse is how an operator learns the ladder from refusals.
     */
    val usableDelegations: List<OwnerDelegationDto>
        get() = (nodeDelegations as? NodeDelegations.Read)?.rows
            ?.filter { selectedOp.scope != null && it.scope == selectedOp.scope }
            .orEmpty()

    /** Distinct quorum ids the operator has typed, in submission order. */
    val quorumDelegationIds: List<String>
        get() = quorumDelegationIdsRaw
            .split(',', '\n', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
}

/**
 * How the second look stands: what the same selection holds, asked again after a commit that got no answer. It is let go
 * with that selection, and by the next preview or commit.
 */
enum class HeldRows { NOT_ASKED, ASKING, READ, UNREAD }

/**
 * What `GET /v1/admin/self` said about the owner's delegation ids. Four facts,
 * never one blank field: read (maybe none carrying this rung's scope), a node
 * before 0.5.218 that returns no such field, a failed or refused read, and
 * not asked yet.
 */
sealed class NodeDelegations {
    data object NotLoaded : NodeDelegations()
    data class Read(val rows: List<OwnerDelegationDto>) : NodeDelegations()
    /** The body carried no `owner_delegations` (CIRISServer#676 is in 0.5.218). */
    data object NotReturned : NodeDelegations()
    data class Unreadable(val detail: String?) : NodeDelegations()
}

/**
 * Drives the owner-gated **graded enforcement ladder** — tiers 0–4 of
 * `src/admin_ops.rs` (CIRISServer#346 / #361, plus #375's AV-77 write door).
 *
 * Two things this VM refuses to do, both on purpose:
 *
 *  - **It never re-derives a selection at commit time.** The commit body is
 *    built from [AdminLadderState.previewedSelection] + the hash that came back
 *    with it. The server would refuse a mismatch, but a client that could
 *    produce one at all has already shown the operator something other than
 *    what it signed.
 *  - **It never swallows a refusal.** Refusals carry the sentence describing
 *    what the op reaches and what it does not; they are surfaced as state, and
 *    only transport faults become [AdminLadderState.commitError].
 */
class AdminLadderViewModel(
    private val apiClient: CIRISApiClient,
    /** The two admin calls a commit and its re-read make. The real client's by default; a fake in tests. */
    private val ladder: AdminLadderApi = ClientAdminLadderApi(apiClient),
    /**
     * The node's edition, read when asked (the app's one source, never a second read here).
     * No default: a caller that does not know must say so.
     */
    private val edition: () -> ai.ciris.mobile.shared.models.capability.NodeEdition,
) : ViewModel() {

    /**
     * True when the ladder is offered on this node ([LadderEditionGate]). Where it is not,
     * [load], [runPreview] and [commit] send nothing: the `/v1/admin` family is listed by an
     * edition 2 node's `GET /v1/operations` and served by none of them (CIRISServer#914).
     */
    fun offered(): Boolean = LadderEditionGate.offered(edition.invoke())

    private fun notOnThisNode(what: String): Boolean {
        if (offered()) return false
        PlatformLogger.i(TAG, "[$what] ladder_not_on_this_node: nothing sent (edition ${edition.invoke()})")
        return true
    }

    private val _state = MutableStateFlow(AdminLadderState())
    val state: StateFlow<AdminLadderState> = _state.asStateFlow()

    // ── Selection setters: each one INVALIDATES an outstanding preview ──

    fun setAttestingKeyId(value: String) = mutateSelection { it.copy(attestingKeyId = value) }

    /** The pasted key list. Changes the selection, therefore changes the hash. */
    fun setAttestingKeyIdsRaw(value: String) =
        mutateSelection { it.copy(attestingKeyIdsRaw = value) }

    fun setAttestationType(value: String) = mutateSelection { it.copy(attestationType = value) }

    fun setDimensionPrefix(value: String) = mutateSelection { it.copy(dimensionPrefix = value) }

    fun setSelectionAfter(value: String) = mutateSelection { it.copy(selectionAfter = value) }

    // ── Attribution + per-op setters: the hash does NOT cover these ──

    fun setDelegationId(value: String) {
        _state.value = _state.value.copy(delegationId = value, delegationPrefilled = false)
    }

    fun setReason(value: String) {
        _state.value = _state.value.copy(reason = value)
    }

    fun setCommunityId(value: String) {
        _state.value = _state.value.copy(communityId = value)
    }

    fun setQuorumDelegationIds(value: String) {
        _state.value = _state.value.copy(quorumDelegationIdsRaw = value)
    }

    fun setRevokedAfter(value: String) {
        _state.value = _state.value.copy(revokedAfter = value)
    }

    fun setDescendAck(value: String) {
        _state.value = _state.value.copy(descendAck = value)
    }

    /**
     * Choose a rung. The preview SURVIVES: the selection hash is a function of
     * the selection alone, so the same ratified row set may be walked up or down
     * the ladder without re-previewing. The last op's result does not, because
     * "annotated 9 rows" must never sit under a heading that now says "descend".
     */
    fun selectOp(op: LadderRung) {
        val before = _state.value
        _state.value = before.copy(
            delegationId = if (before.delegationPrefilled) "" else before.delegationId,
            delegationPrefilled = false,
            selectedOp = op,
            result = null,
            commitRefusal = null,
            commitError = null,
            descendAck = "",
            confirmOpen = false,
        ).withNodeDelegationPrefill()
    }

    /**
     * Read what the node offers: the ladder (`GET /v1/operations`) and the
     * owner's delegation ids (`GET /v1/admin/self`). Called when the card opens.
     * Either read failing leaves the compiled ladder / a typed id in place and
     * says so; neither blanks the card.
     */
    fun load() {
        if (notOnThisNode("load")) return
        viewModelScope.launch {
            try {
                val served = LadderRung.fromCatalogue(apiClient.getOperations().operations)
                if (served.isEmpty()) {
                    // A 200 with no graded rows is not a ladder; keep the one we have.
                    _state.value = _state.value.copy(
                        catalogueSource = CatalogueSource.Unreadable("the node served no graded operations"),
                    )
                } else {
                    val current = _state.value.selectedOp
                    val reselected = served.firstOrNull { it.op == current.op }
                        ?: served.firstOrNull { it.route == current.route }
                        ?: served.first()
                    val before = _state.value
                    _state.value = before.copy(
                        rungs = served,
                        selectedOp = reselected,
                        catalogueSource = CatalogueSource.Node,
                        // The served scope may differ from the compiled one.
                        delegationId = if (before.delegationPrefilled) "" else before.delegationId,
                        delegationPrefilled = false,
                    ).withNodeDelegationPrefill()
                }
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "operations catalogue unread: ${errorForLog(e)}")
                _state.value = _state.value.copy(
                    catalogueSource = when (val f = ReadFailure.of(e)) {
                        is ReadFailure.NotOnThisNode -> CatalogueSource.NotOnThisNode(f.detail)
                        is ReadFailure.Refused, is ReadFailure.Failed -> CatalogueSource.Unreadable(f.detail)
                    },
                )
            }
            val delegations = try {
                when (val outcome = apiClient.getSelfStanding()) {
                    is SelfStandingOutcome.Read -> {
                        val body = outcome.response
                        when {
                            body.ownerDelegations != null -> NodeDelegations.Read(body.ownerDelegations)
                            body.ownerDelegationsError != null ->
                                NodeDelegations.Unreadable(body.ownerDelegationsError)
                            else -> NodeDelegations.NotReturned
                        }
                    }
                    is SelfStandingOutcome.Refused -> NodeDelegations.Unreadable(
                        outcome.refusal.refusal ?: "http ${outcome.httpStatus}",
                    )
                    is SelfStandingOutcome.Unreachable -> NodeDelegations.Unreadable(outcome.detail)
                    is SelfStandingOutcome.NotMounted -> NodeDelegations.Unreadable("http ${outcome.httpStatus}")
                }
            } catch (e: Exception) {
                NodeDelegations.Unreadable(e.message)
            }
            _state.value = _state.value.copy(nodeDelegations = delegations).withNodeDelegationPrefill()
        }
    }

    /** Pick one of the node's own delegation ids (a chip, not a paste). */
    fun useNodeDelegation(delegationId: String) {
        _state.value = _state.value.copy(delegationId = delegationId, delegationPrefilled = true)
    }

    /**
     * Prefill the delegation id with the node's own, when exactly one row
     * carries the rung's scope and the operator has typed nothing. Never
     * overwrites a typed id, and never fills one the node would refuse.
     */
    private fun AdminLadderState.withNodeDelegationPrefill(): AdminLadderState {
        if (delegationId.isNotBlank()) return this
        val usable = usableDelegations
        return if (usable.size == 1) {
            copy(delegationId = usable.single().delegationId, delegationPrefilled = true)
        } else {
            this
        }
    }

    fun openConfirm() {
        if (_state.value.preview == null) return
        _state.value = _state.value.copy(
            confirmOpen = true,
            descendAck = "",
            result = null,
            commitRefusal = null,
            commitError = null,
        )
    }

    fun closeConfirm() {
        _state.value = _state.value.copy(confirmOpen = false, descendAck = "")
    }

    /** Clear the last committed result / refusal without touching the preview. */
    fun clearResult() {
        _state.value = _state.value.copy(
            result = null,
            commitRefusal = null,
            commitError = null,
        )
    }

    /**
     * Split a pasted key list on newlines, commas, semicolons or whitespace.
     *
     * Trims, drops blanks, de-duplicates while PRESERVING the order the
     * operator pasted — the preview they ratify should read in the order they
     * supplied, not sorted into something they have to re-check. A blank entry
     * would widen the predicate to a key that cannot exist, so it is dropped
     * rather than sent.
     */
    private fun parseKeyList(raw: String): List<String> =
        raw.split('\n', ',', ';', ' ', '\t')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    /** The selection as the wire sees it — the ONE place the form becomes a filter. */
    private fun AdminLadderState.toSelection(): AdminSelectionDto = AdminSelectionDto(
        attestingKeyId = attestingKeyId.trim().ifBlank { null },
        attestingKeyIds = parseKeyList(attestingKeyIdsRaw),
        attestationType = attestationType.trim().ifBlank { null },
        dimensionPrefixes = dimensionPrefix.trim().let { if (it.isEmpty()) emptyList() else listOf(it) },
        after = selectionAfter.trim().ifBlank { null },
    )

    /**
     * `POST /v1/admin/preview`. Captures the selection and its hash together;
     * everything downstream reads that captured pair.
     */
    fun runPreview() {
        if (notOnThisNode("preview")) return
        val current = _state.value
        if (current.previewing) return
        val selection = current.toSelection()
        _state.value = current.copy(
            previewing = true,
            preview = null,
            previewedSelection = null,
            previewRefusal = null,
            previewError = null,
            result = null,
            commitRefusal = null,
            commitError = null,
            heldRows = HeldRows.NOT_ASKED,
        )
        viewModelScope.launch {
            try {
                val outcome = ladder.preview(selection)
                if (_state.value.toSelection() != selection) {
                    // Edited while this was out: the answer is about another selection than the form holds.
                    _state.value = _state.value.copy(previewing = false)
                    return@launch
                }
                when (outcome) {
                    is AdminPreviewOutcome.Ok -> {
                        PlatformLogger.i(
                            TAG,
                            "preview rows=${outcome.preview.counts.rows} " +
                                "targets=${outcome.preview.counts.targets} " +
                                "truncated=${outcome.preview.counts.truncated} " +
                                "window=${outcome.preview.windowEnforced}",
                        )
                        _state.value = _state.value.copy(
                            previewing = false,
                            preview = outcome.preview,
                            previewedSelection = selection,
                        )
                    }
                    is AdminPreviewOutcome.Refused -> {
                        PlatformLogger.w(
                            TAG,
                            "preview refused ${outcome.status}: ${outcome.refusal.refusal}",
                        )
                        _state.value = _state.value.copy(
                            previewing = false,
                            previewRefusal = outcome.refusal,
                        )
                    }
                }
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "preview failed: ${errorForLog(e)}")
                _state.value = _state.value.copy(
                    previewing = false,
                    previewError = e.message ?: e::class.simpleName ?: "unknown",
                )
            }
        }
    }

    /**
     * Commit the selected rung against the PREVIEWED selection.
     *
     * On a `preview_hash_mismatch` the server hands back the preview that IS
     * current; it is adopted here (together with the selection it was computed
     * for) so the operator re-reads the new blast radius before ratifying it —
     * never silently retried.
     */
    fun commit() {
        if (notOnThisNode("commit")) return
        val current = _state.value
        val preview = current.preview ?: return
        val selection = current.previewedSelection ?: return
        if (current.committing) return
        if (current.delegationId.isBlank() || current.reason.isBlank()) return
        val op = current.selectedOp

        val request = AdminLadderCommitRequest(
            selection = selection,
            selectionHash = preview.selectionHash,
            delegationId = current.delegationId.trim(),
            reason = current.reason.trim(),
            communityId = if (op.requiresCommunityId) current.communityId.trim().ifBlank { null } else null,
            quorumDelegationIds = if (op.requiresQuorum) current.quorumDelegationIds else emptyList(),
            after = if (op.acceptsRevokedAfter) current.revokedAfter.trim().ifBlank { null } else null,
        )

        _state.value = current.copy(
            committing = true,
            result = null,
            commitRefusal = null,
            commitError = null,
            heldRows = HeldRows.NOT_ASKED,
        )
        viewModelScope.launch {
            try {
                when (val outcome = ladder.commit(op, request)) {
                    is AdminOpOutcome.Ok -> {
                        PlatformLogger.w(
                            TAG,
                            "committed ${outcome.response.op} tier=${outcome.response.tier} " +
                                "hash=${preview.selectionHash.take(12)}",
                        )
                        _state.value = _state.value.copy(
                            committing = false,
                            confirmOpen = false,
                            descendAck = "",
                            result = outcome.response,
                        )
                    }
                    is AdminOpOutcome.Refused -> if (outcome.refusal.refusal == UNPARSABLE_RESPONSE) {
                        // A body the node did not author (a proxy's 502, an empty 500): no answer.
                        PlatformLogger.w(TAG, "commit got no readable answer (${outcome.status})")
                        noAnswerAfterCommit(selection, "HTTP ${outcome.status}")
                    } else {
                        PlatformLogger.w(
                            TAG,
                            "commit refused ${outcome.status}: ${outcome.refusal.refusal}",
                        )
                        val fresh = outcome.refusal.current
                        _state.value = _state.value.copy(
                            committing = false,
                            descendAck = "",
                            commitRefusal = outcome.refusal,
                            // The selection did not change — only the rows under
                            // it did — so the fresh preview belongs to the same
                            // selection and is ratifiable once re-read.
                            preview = fresh ?: _state.value.preview,
                            previewedSelection = if (fresh != null) selection else _state.value.previewedSelection,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "commit failed: ${errorForLog(e)}")
                noAnswerAfterCommit(selection, e.message ?: e::class.simpleName ?: "unknown")
            }
        }
    }

    /**
     * A commit that got no answer (a timeout, a 5xx, a dropped connection) is NOT known to have
     * failed: it may have landed. The sheet stays open and says so, then the node is asked again
     * what the same selection holds (`POST /v1/admin/preview`, read only), so what the person sees
     * is the node's answer and not a guess. The old preview and hash stay until that read answers;
     * a retry with the old hash is refused by the node if the commit did land. How the second look
     * stands is [AdminLadderState.heldRows], so a preview nobody asked for doesn't appear without a word.
     */
    private suspend fun noAnswerAfterCommit(selection: AdminSelectionDto, detail: String) {
        _state.value = _state.value.copy(committing = false, commitError = detail)
        // Edited while the commit was out: what is looked at again is no longer what the form names.
        if (_state.value.toSelection() != selection) return
        _state.value = _state.value.copy(heldRows = HeldRows.ASKING)
        val outcome = try {
            ladder.preview(selection)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.e(TAG, "the second look after a commit without an answer failed: ${errorForLog(e)}")
            null
        }
        // Let go while it was out: by an edit, a new preview, or a new commit with a second look of its own.
        if (_state.value.heldRows != HeldRows.ASKING || _state.value.toSelection() != selection) return
        _state.value = when (outcome) {
            is AdminPreviewOutcome.Ok -> _state.value.copy(
                preview = outcome.preview,
                previewedSelection = selection,
                heldRows = HeldRows.READ,
            )
            is AdminPreviewOutcome.Refused -> _state.value.copy(previewRefusal = outcome.refusal, heldRows = HeldRows.UNREAD)
            null -> _state.value.copy(heldRows = HeldRows.UNREAD)
        }
    }

    /**
     * Apply a selection edit and drop the outstanding preview with it. The two
     * happen in one write so no recomposition can observe a hash that no longer
     * describes the form beside it.
     */
    private inline fun mutateSelection(edit: (AdminLadderState) -> AdminLadderState) {
        _state.value = edit(_state.value).copy(
            preview = null,
            previewedSelection = null,
            previewRefusal = null,
            previewError = null,
            result = null,
            commitRefusal = null,
            commitError = null,
            heldRows = HeldRows.NOT_ASKED,
            confirmOpen = false,
        )
    }
}

/** The refusal token `CIRISApiClient.parseAdminRefusal` gives a body the node did not author. */
private const val UNPARSABLE_RESPONSE = "unparsable_response"


/**
 * Which nodes the enforcement ladder is offered on (CSD-065 §3.1).
 *
 * Edition 1 (0.5.x) serves the `/v1/admin` family. Edition 2 (0.6 and later) lists the same
 * operations in `GET /v1/operations` and serves none of them, so a rung offered
 * there is a button that can only fail. An unread edition offers nothing, as
 * [ai.ciris.mobile.shared.models.federation.AccordEditionGate] does.
 *
 * TODO(CIRISClient#512, CIRISServer#914): when a later node serves the ladder again, the node names
 * the member that says so, and this reads that member. Never the version string.
 */
object LadderEditionGate {
    fun offered(edition: ai.ciris.mobile.shared.models.capability.NodeEdition): Boolean =
        edition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1
}

/** The two ladder calls whose answer can fail to arrive: the blast-radius read and the commit. */
interface AdminLadderApi {
    suspend fun preview(selection: AdminSelectionDto): AdminPreviewOutcome
    suspend fun commit(op: LadderRung, request: AdminLadderCommitRequest): AdminOpOutcome
}

/** [AdminLadderApi] over the real client. */
class ClientAdminLadderApi(private val client: CIRISApiClient) : AdminLadderApi {
    override suspend fun preview(selection: AdminSelectionDto): AdminPreviewOutcome = client.adminPreview(selection)
    override suspend fun commit(op: LadderRung, request: AdminLadderCommitRequest): AdminOpOutcome =
        client.adminLadderCommit(op, request)
}
