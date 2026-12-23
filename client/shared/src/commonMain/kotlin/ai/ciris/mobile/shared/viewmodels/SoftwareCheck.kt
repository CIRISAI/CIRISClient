package ai.ciris.mobile.shared.viewmodels

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * **A software check: are the files installed here the ones that were published?** (CSD-052, CIRISClient#638)
 *
 * As the answer carries it: `manifest` for this device (0.7.7: pending, CIRISServer), `agent_manifest` for the AI
 * assistant (pending, CIRISAgent). Everything is read leniently: the members inside `files` may still change, so a
 * member that is missing or of another type is null, and what is null is not drawn.
 */
@Serializable
data class SoftwareManifest(
    val state: String? = null,
    val reasonId: String? = null,
    val checkedAt: String? = null,
    val checked: Int? = null,
    val passed: Int? = null,
    val notChecked: Int? = null,
    val caches: Int? = null,
    val failedCount: Int? = null,
    /** Relative paths, at most 20, sent only to the owner's session or on the device itself. */
    val failed: List<String> = emptyList(),
) {
    companion object {
        /** Null when the answer has no such member. A member that is there and cannot be read has no [state]. */
        fun parse(member: JsonElement?): SoftwareManifest? {
            if (member == null || member is JsonNull) return null
            val o = member as? JsonObject ?: return SoftwareManifest()
            val files = o["files"] as? JsonObject
            return SoftwareManifest(
                state = o.text("state"),
                reasonId = o.text("reason_id"),
                checkedAt = o.text("checked_at"),
                checked = files.count("checked"),
                passed = files.count("passed"),
                notChecked = files.count("not_checked"),
                caches = files.count("caches"),
                failedCount = o.count("files_failed_count"),
                failed = (o["files_failed"] as? JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content },
            )
        }

        private fun JsonObject.text(key: String): String? =
            (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

        private fun JsonObject?.count(key: String): Int? =
            (this?.get(key) as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toIntOrNull()?.takeIf { it >= 0 }
    }
}

/** The states a software check is drawn in: the six the answer sends, and the two that are the app's own. */
enum class SoftwareState(val wire: String) {
    VERIFIED("verified"),
    FILES_MATCH_WITH_CACHES("files_match_with_caches"),
    MISMATCH("mismatch"),
    NOT_REGISTERED("not_registered"),
    WAITING("waiting"),
    NOT_CHECKABLE("not_checkable"),

    /** The answer names a state this app does not know. */
    UNKNOWN("unknown"),

    /** The answer has no such member. */
    NOT_REPORTED("not_reported");

    companion object {
        fun of(sent: String?): SoftwareState =
            entries.firstOrNull { it.wire == sent && it != UNKNOWN && it != NOT_REPORTED } ?: UNKNOWN
    }
}

/** [GOOD] is `verified` and nothing else; [PROBLEM] is `mismatch` and nothing else. */
enum class SoftwareTone { GOOD, PROBLEM, ATTENTION, NEUTRAL }

/** One software check as it is drawn, whoever's software it is. */
data class SoftwareCheck(val state: SoftwareState, val facts: SoftwareManifest = SoftwareManifest()) {

    /** The reason without its family, so `self_manifest.row_waiting` and `row_waiting` are one reason. */
    val reason: String? = facts.reasonId?.removePrefix(FAMILY)

    val tone: SoftwareTone = when {
        state == SoftwareState.VERIFIED -> SoftwareTone.GOOD
        state == SoftwareState.MISMATCH -> SoftwareTone.PROBLEM
        state == SoftwareState.NOT_REGISTERED && reason in ATTENTION_REASONS -> SoftwareTone.ATTENTION
        else -> SoftwareTone.NEUTRAL
    }

    /** The sentences that can say this check, best first. The first one the bundle holds is drawn. */
    val sentenceKeys: List<String> = when (state) {
        SoftwareState.NOT_REPORTED -> listOf("mobile.trust_not_reported")
        SoftwareState.UNKNOWN -> listOf("mobile.settings_unknown")
        else -> listOfNotNull(
            // A reason that states an outcome is said only of that outcome.
            reason?.takeIf { OUTCOMES[it] == null || OUTCOMES[it] == state }?.let { FAMILY + it },
            when (state) {
                SoftwareState.VERIFIED -> FAMILY + "verified"
                SoftwareState.FILES_MATCH_WITH_CACHES -> FAMILY + "files_match_with_caches"
                SoftwareState.MISMATCH -> FAMILY + "files_differ"
                else -> "mobile.trust_check_incomplete"
            },
        ).distinct()
    }

    /**
     * The sentence to draw. [text] looks a key up and answers the key itself when the bundle has none (as
     * `localizedString` does). Inline, so that a composable lookup can be passed.
     */
    inline fun sentence(text: (String, Map<String, String>) -> String): String {
        val caches = facts.caches?.toString() ?: text("surfaces.common.unknown", emptyMap())
        val params = mapOf("caches" to caches)
        for (key in sentenceKeys) {
            val said = text(key, params)
            if (said != key) return said
        }
        return text("mobile.trust_check_incomplete", params)
    }

    companion object {
        const val FAMILY = "self_manifest."

        /** `not_registered` for one of these is something to act on, not only a record that is not there. */
        val ATTENTION_REASONS = setOf("record_withdrawn", "row_refused", "approval_refused")

        private val OUTCOMES = mapOf(
            "verified" to SoftwareState.VERIFIED,
            "files_match_with_caches" to SoftwareState.FILES_MATCH_WITH_CACHES,
            "files_differ" to SoftwareState.MISMATCH,
        )

        /** This device's check, or the AI assistant's when it sends one of its own. */
        fun of(manifest: SoftwareManifest?): SoftwareCheck =
            if (manifest == null) SoftwareCheck(SoftwareState.NOT_REPORTED)
            else SoftwareCheck(SoftwareState.of(manifest.state), manifest)

        /**
         * The AI assistant's check. Until it sends `agent_manifest`, its `module_integrity_ok`, the summary and the
         * lists of files that failed say it. `module_integrity_ok: false` means both "files differ" and "there is no
         * record of this version to compare with"; only the lists and counts tell them apart.
         */
        fun ofAssistant(status: VerifyStatusResponse): SoftwareCheck {
            status.agentManifest?.let { return of(it) }
            val differ = moduleDifferences(status)
            val summary = status.moduleIntegritySummary
            fun check(state: SoftwareState, reason: String? = null) = SoftwareCheck(
                state,
                SoftwareManifest(
                    reasonId = reason?.let { FAMILY + it },
                    checkedAt = status.cachedAt,
                    passed = summary?.get("verified")?.takeIf { it > 0 },
                    failedCount = differ?.count,
                    failed = differ?.files.orEmpty(),
                ),
            )
            return when {
                differ != null -> check(SoftwareState.MISMATCH, "files_differ")
                status.moduleIntegrityOk == true -> check(SoftwareState.VERIFIED, "verified")
                status.moduleIntegrityOk == null -> SoftwareCheck(SoftwareState.NOT_REPORTED)
                status.attestationNotRunYet -> check(SoftwareState.WAITING, "not_checked_yet")
                TrustPlatform.of(status) == TrustPlatform.PHONE -> check(SoftwareState.NOT_CHECKABLE, "phone_app")
                (summary?.get("total_manifest") ?: 0) == 0 && (status.totalFiles ?: 0) == 0 ->
                    check(SoftwareState.NOT_REGISTERED, "not_registered")
                // A record is there and nothing differs, yet the check did not pass (files it lists are not here).
                else -> check(SoftwareState.NOT_CHECKABLE)
            }
        }
    }
}

/** Files of the AI assistant's that differ from its published record: how many, and those the answer names. */
data class ModuleDifferences(val count: Int, val files: List<String>)

/**
 * Null when the answer shows no difference. A passed `module_integrity_ok` already accounts for the older per-file and
 * Python checks (it leaves out files a platform does not carry), so then only its own findings are read.
 */
fun moduleDifferences(status: VerifyStatusResponse): ModuleDifferences? {
    val own = status.registryMismatchFiles?.keys.orEmpty() + status.diskAgentMismatch?.keys.orEmpty()
    val older = if (status.moduleIntegrityOk == true) emptyList()
    else status.filesFailedList.orEmpty() + status.pythonFailedModules.orEmpty()
    val names = (own + older).distinct()
    val counts = listOfNotNull(
        names.size,
        status.moduleIntegritySummary?.get("failed"),
        status.filesFailed.takeIf { status.moduleIntegrityOk != true },
        status.pythonModulesFailed.takeIf { status.moduleIntegrityOk != true },
    )
    val count = counts.max()
    return if (count > 0) ModuleDifferences(count, names.take(MAX_NAMED_FILES)) else null
}

/** As many names as this device's own check sends. */
const val MAX_NAMED_FILES = 20
