package ai.ciris.mobile.shared.models.federation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The HUMANITY_ACCORD server surface — the constitutional safe-mesh floor
 * (CIRISServer #41, src/accord.rs). The accord is a small roster of
 * hardware-attested holders who jointly hold a `quorum:2/3` kill-switch over
 * constitutional invocations (CC 4.2.1). The app drives the LOCAL node only with
 * the owner session — it holds NO keys and does NO crypto; the server signs.
 *
 * Sources:
 *   - family    : ``GET /v1/accord/family``
 *   - holders   : ``GET /v1/accord-holders``
 *   - invocations: ``GET /v1/accord/invocations``
 */

/** One member of the accord family roster. */
@Serializable
data class AccordFamilyMemberDto(
    @SerialName("key_id")
    val keyId: String,
    /** Optional role label (e.g. ``founder``), or null. */
    val role: String? = null,
)

/**
 * The accord family — the entrenched constitutional roster + its consensus
 * protocol. ``GET /v1/accord/family`` (404 / empty when no accord family yet).
 */
@Serializable
data class AccordFamilyDto(
    @SerialName("family_key_id")
    val familyKeyId: String,
    @SerialName("family_name")
    val familyName: String,
    /** The consensus protocol — e.g. ``quorum:2/3``. */
    @SerialName("consensus_protocol")
    val consensusProtocol: String,
    /** Whether the accord is entrenched (constitutionally fixed). */
    val entrenched: Boolean = false,
    val members: List<AccordFamilyMemberDto> = emptyList(),
)

/**
 * One accord holder in the registry — a key that may raise invocations. The
 * holder is FIPS / hardware-attested; the app never sees private material, only
 * the published public keys. ``GET /v1/accord-holders``.
 */
@Serializable
data class AccordHolderDto(
    /** The holder's key id on 0.5.x; its `identity_ref` on 0.6 (see [AccordHoldersV62Response]). */
    @SerialName("key_id")
    val keyId: String,
    @SerialName("pubkey_ed25519_base64")
    val pubkeyEd25519Base64: String = "",
    @SerialName("pubkey_ml_dsa_65_base64")
    val pubkeyMlDsa65Base64: String? = null,
    /** 0.6 only: the holder's hardware class, as the genesis bundle seats it. */
    @SerialName("hardware_class")
    val hardwareClass: String? = null,
    /** 0.6 only: how the holder's post-quantum key is kept. */
    @SerialName("pq_custody")
    val pqCustody: String? = null,
)

/**
 * ``GET /v1/accord/holders`` (0.6, open): the holders in force as the node reads the
 * genesis bundle. A holder is its `identity_ref`; 0.6 has no holder labels and no
 * threshold on this route. 503 `accord.holders_not_judged` when the node cannot read
 * the root lane: never an empty list for that.
 */
@Serializable
data class AccordHoldersV62Response(
    /** Required: a 200 without it is not an answered empty roster. */
    val holders: List<AccordHolderV62Dto>,
)

@Serializable
data class AccordHolderV62Dto(
    @SerialName("identity_ref")
    val identityRef: String,
    @SerialName("hardware_class")
    val hardwareClass: String? = null,
    @SerialName("pq_custody")
    val pqCustody: String? = null,
    /** The holder's record, hex. Not read by the client. */
    val record: String? = null,
) {
    /** The shape the sheets and cards draw: the holder keyed by its `identity_ref`. */
    fun asHolder() = AccordHolderDto(keyId = identityRef, hardwareClass = hardwareClass, pqCustody = pqCustody)
}

/**
 * ``POST /v1/accord/halt`` and ``/drill`` 200 on 0.6: what `/v1/accord/rows` answers
 * for an invocation plus `kind`, `holder`, `invocation_id` and `statement_hex`. Every
 * member is optional: a 200 is a success whatever it carries.
 */
@Serializable
data class AccordInvokeV62Response(
    val kind: String? = null,
    val holder: String? = null,
    @SerialName("invocation_id")
    val invocationId: String? = null,
    @SerialName("statement_hex")
    val statementHex: String? = null,
    val latched: Boolean? = null,
    val held: Boolean? = null,
)

/** ``GET /v1/accord-holders`` response. */
@Serializable
data class AccordHoldersResponse(
    /** The accord's m-of-n threshold as served. **0 = unknown**, never guessed. */
    val threshold: Int = 0,
    @SerialName("holder_count")
    val holderCount: Int = 0,
    val holders: List<AccordHolderDto> = emptyList(),
)

/**
 * The kind of an accord invocation, as ``invocation_kind`` carries it. CC
 * 4.2.1.2 requires a consumer to show the FOUR kinds distinctly, and names the
 * pairing it forbids: a `lifecycle:active` resumption drawn as a `notify`.
 *
 * `lifecycle:active` signs its own canonical-bytes domain (CC 4.2.1.3) but is
 * listed on the same ``GET /v1/accord/invocations`` read — ciris-verify-core's
 * `InvocationKind::LifecycleActive`, echoed verbatim by `list_invocations`.
 *
 * [UNKNOWN] is explicit: a kind this client does not know is shown as unknown,
 * never folded into one it does. A fall-through to `notify` is how a
 * resumption came to be badged as a notice.
 */
enum class InvocationKind {
    CONSTITUTIONAL,
    NOTIFY,
    DRILL,
    /** `lifecycle:active` — the resumption from a constitutional halt (CC 4.2.1.3). */
    LIFECYCLE_ACTIVE,
    /**
     * `lifecycle:confirmed` — the CONFIRMATION of the named halt already in force
     * (CC 4.2.1.2, the fifth kind): never a fresh halt and never a notify. A
     * strict majority of the standing roster confirming it stops its fuse.
     */
    LIFECYCLE_CONFIRMED,
    UNKNOWN;

    companion object {
        /** Case-insensitive on the three invoke kinds (the wire spells CONSTITUTIONAL upper, the others lower). */
        fun fromWire(kind: String?): InvocationKind = when (kind?.trim()?.lowercase()) {
            "constitutional" -> CONSTITUTIONAL
            "notify" -> NOTIFY
            "drill" -> DRILL
            "lifecycle:active" -> LIFECYCLE_ACTIVE
            "lifecycle:confirmed" -> LIFECYCLE_CONFIRMED
            else -> UNKNOWN
        }
    }
}

/**
 * One pending (or settled) accord invocation. The [invocationKind] drives a
 * MANDATED distinct visual treatment per CC 4.2.1.2 — see [InvocationKind]:
 *   - ``CONSTITUTIONAL``   — strong / emergency (the kill-switch)
 *   - ``notify``           — neutral informational
 *   - ``drill``            — muted / test
 *   - ``lifecycle:active`` — reactivated: resumed from a constitutional halt
 *
 * ``GET /v1/accord/invocations``.
 */
@Serializable
data class AccordInvocationDto(
    @SerialName("invocation_kind")
    val invocationKind: String,
    @SerialName("invocation_id")
    val invocationId: String,
    @SerialName("quorum_met")
    val quorumMet: Boolean = false,
    /** The holder key_ids that have validly signed this invocation. */
    @SerialName("valid_signers")
    val validSigners: List<String> = emptyList(),
    @SerialName("quorum_threshold")
    /**
     * The m-of-n threshold as reported by the substrate. **0 = unknown** — never
     * defaulted to a literal: the accord's threshold is governance state, and a
     * guessed number in a quorum badge misreports how many humans an operation
     * actually needs.
     */
    val quorumThreshold: Int = 0,
    /** The holder key_ids on the roster for this invocation. */
    @SerialName("roster_member_ids")
    val rosterMemberIds: List<String> = emptyList(),
)

/** ``GET /v1/accord/invocations`` response. */
@Serializable
data class AccordInvocationsResponse(
    val invocations: List<AccordInvocationDto> = emptyList(),
)

/** ``GET /v1/accord/events`` response. */
@Serializable
data class AccordEventsResponse(
    /** The accord's whole history, oldest first (`accord:history`, 0.7.7). Null when the answer has no such member: that is a read without an answer, never an empty history. */
    val events: List<AccordHistoryEventDto>? = null,
)

/**
 * One row of the accord's history as the device lists it (CIRISServer 0.7.7, `src/accord_waiting.rs`): a halt, a drill, a
 * notice, or one holder's voice for confirming or ending a halt. A row says who signed it, not how many voices its count
 * needs; that is on the invocations read ([AccordInvocationDto.quorumThreshold]).
 */
@Serializable
data class AccordHistoryEventDto(
    @SerialName("row_id")
    val rowId: String,
    /** The spelling [InvocationKind.fromWire] reads. */
    @SerialName("invocation_kind")
    val invocationKind: String,
    /** Whether the signer is a holder in force: a row anyone else signed counts for nothing. */
    @SerialName("signer_holder")
    val signerHolder: Boolean,
    val signer: String? = null,
    /** The instant the signer states, RFC 3339. */
    @SerialName("asserted_at")
    val assertedAt: String? = null,
    /** True when a withdrawal of the row stands; null when the device cannot tell yet. */
    val withdrawn: Boolean? = null,
    /** On a halt alone: whether THIS device holds it in force. Its fuse is the device's own, so another may read it differently (CC 3.3.4). */
    @SerialName("in_force_here")
    val inForceHere: Boolean? = null,
)

/** The disk halt-latch record, when the node is halted (who/when/which invocation). */
@Serializable
data class AccordHaltRecordDto(
    @SerialName("invocation_kind")
    val invocationKind: String? = null,
    @SerialName("invocation_id")
    val invocationId: String? = null,
    @SerialName("valid_signers")
    val validSigners: List<String> = emptyList(),
    @SerialName("quorum_threshold")
    /**
     * The m-of-n threshold as reported by the substrate. **0 = unknown** — never
     * defaulted to a literal: the accord's threshold is governance state, and a
     * guessed number in a quorum badge misreports how many humans an operation
     * actually needs.
     */
    val quorumThreshold: Int = 0,
    @SerialName("latched_at")
    val latchedAt: String? = null,
)

/**
 * ``GET /v1/accord/halt-status`` — the read-only state of the enforceable
 * kill-switch (the disk halt latch, CC 4.2.1 / 4.2.3). [halted] drives the
 * unmissable ACTIVE-HALT banner on the Trust Root card; [record] names the halting
 * invocation when present. Read-only — the app never writes or clears the latch.
 *
 * Since CIRISServer 0.5.225 (the kill switch, CC 4.2 rc7/rc8) [halted] is computed
 * on every read from the latch's FUSE, and is JSON `null` when the latch exists but
 * cannot be read ([error] names why). Null is NOT "not halted": a non-nullable
 * Boolean here made that body fail to decode, so the screen kept whatever it had
 * last shown — "disarmed" included. [lapsed] is a latch whose fuse ran out with no
 * majority confirmation (history, not a halt); [halt] is the server's summary of
 * the standing latch (`fuse_secs`, `lapses_at`, `confirmed`, …), kept raw.
 */
@Serializable
data class AccordHaltStatusResponse(
    /** A body without the member is unknown, never "not halted". */
    val halted: Boolean? = null,
    val lapsed: Boolean = false,
    val halt: kotlinx.serialization.json.JsonObject? = null,
    @SerialName("latch_path")
    val latchPath: String? = null,
    val record: AccordHaltRecordDto? = null,
    val error: String? = null,
)

/** What a 0.5 node answers to ``POST /v1/accord/drill`` and ``/halt``: the invocation it signed and whether its quorum is met. */
@Serializable
data class AccordConcurResponse(
    @SerialName("invocation_kind")
    val invocationKind: String,
    @SerialName("invocation_id")
    val invocationId: String,
    @SerialName("quorum_met")
    val quorumMet: Boolean = false,
    @SerialName("valid_signers")
    val validSigners: List<String> = emptyList(),
)

// ========== POST /v1/self/identity/inspect (CIRISServer#404) ==========

/**
 * Request: which folder to look in.
 */
@kotlinx.serialization.Serializable
data class KeysetInspectRequest(val dir: String)

/**
 * What a folder holds, **as the importer itself sees it**.
 *
 * The node answers this, not the app. "Is there a keyset here" has exactly one
 * correct answer — the one `install_portable_software_keyset` will act on — and a
 * second implementation here (glob for `*.seed`, hope) would drift from it in the
 * worst direction: a picker that says "looks fine" and an import that then
 * refuses. So this is the importer's own discovery, run without importing.
 */
@kotlinx.serialization.Serializable
data class KeysetInspection(
    val dir: String = "",
    /** `true` iff the import would accept this folder. */
    val importable: Boolean = false,
    /** The discovered alias, when exactly one keyset is present. */
    val alias: String? = null,
    /** Which conventional files are present, by NAME (no bytes, no sizes). */
    val files_present: List<String> = emptyList(),
    /** The files the importer wanted and did not find. */
    val files_missing: List<String> = emptyList(),
    /**
     * A sentence for the operator — shown whether or not [importable], because
     * "this folder is fine" is as useful to see as why it is not.
     */
    val detail: String = "",
)
