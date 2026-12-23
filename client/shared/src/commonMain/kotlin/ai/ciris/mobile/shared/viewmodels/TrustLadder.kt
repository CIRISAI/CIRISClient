package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.DeviceAttestationResult

/** What the answer says it is about. An unread platform is treated as a phone would be: nothing is excused. */
enum class TrustPlatform {
    PHONE, DESKTOP, UNKNOWN;

    companion object {
        fun of(status: VerifyStatusResponse): TrustPlatform {
            val os = status.platformOs?.lowercase().orEmpty()
            val hints = listOfNotNull(os, status.targetTriple?.lowercase(), status.hardwareType?.lowercase())
            return when {
                hints.any { "android" in it || "ios" in it || it == "ipados" } -> PHONE
                os in setOf("macos", "darwin", "linux", "windows", "win32") -> DESKTOP
                hints.any { "darwin" in it || "linux" in it || "windows" in it || "macos" in it } -> DESKTOP
                else -> UNKNOWN
            }
        }
    }
}

/** What one check, or one level, came to. Only [FAILED] says something is wrong. */
enum class CheckVerdict {
    PASSED,
    FAILED,

    /** It has no answer yet, or could not be made this time. Nothing is wrong, and no level is claimed past it. */
    UNSETTLED,

    /** Looked for, and there is none (no identity key bought yet). Nothing is wrong, and no level past it. */
    NOT_THERE,

    /** The answer does not say. Drawn so, and left out of the level. */
    NOT_REPORTED,

    /** It cannot run on this platform. Drawn so, and left out of the level. */
    NOT_AVAILABLE;

    /** A level above this one can still be claimed (level 4 aside: see [TrustLadder]). */
    val letsPast: Boolean get() = this == PASSED || this == NOT_REPORTED || this == NOT_AVAILABLE
}

/** The line under the level. */
enum class TrustHeading { ISSUES, NOT_STARTED, FULL, ASSISTANT, NOTHING_WRONG }

/**
 * **The AI assistant's level, 0 to 5** (CSD-052 section 2.3 is this rule as a table, and `TrustLadderTest` runs every
 * row of it).
 *
 * The level is the highest one that passed with nothing failed, unsettled or missing below it. A check that cannot run
 * on this platform, and one the answer does not carry, is left out: it neither passes nor holds the level back. A check
 * that failed always holds it, and the heading always says so. Level 4 is the exception to being left out: levels 4 and
 * 5 are claims about the AI assistant's code, so neither is reached unless that check itself passed.
 */
data class TrustLadder(
    val binary: CheckVerdict,
    val functions: CheckVerdict,
    val environment: CheckVerdict,
    val device: CheckVerdict,
    val hosts: CheckVerdict,
    val code: CheckVerdict,
    val registryKey: CheckVerdict,
    val audit: CheckVerdict,
    private val attempted: Boolean,
) {
    /** Level 1 to 5, in order. */
    val tiers: List<CheckVerdict> = listOf(
        // The function check does not lower a level the self-check passed (as before). Where there is no self-check to
        // stand on, a failed function check is the level's answer.
        if (functions == CheckVerdict.FAILED && binary != CheckVerdict.PASSED) CheckVerdict.FAILED else binary,
        together(environment, device),
        hosts,
        code,
        together(registryKey, audit),
    )

    val level: Int = tiers.indices
        .lastOrNull { i ->
            tiers[i] == CheckVerdict.PASSED && tiers.take(i).all { it.letsPast } &&
                (i < CODE || tiers[CODE] == CheckVerdict.PASSED)
        }
        ?.let { it + 1 } ?: 0

    private val foundWrong: Boolean = functions == CheckVerdict.FAILED || CheckVerdict.FAILED in tiers

    val heading: TrustHeading = when {
        foundWrong -> TrustHeading.ISSUES
        !attempted -> TrustHeading.NOT_STARTED
        tiers.all { it == CheckVerdict.PASSED } -> TrustHeading.FULL
        level == 4 -> TrustHeading.ASSISTANT
        else -> TrustHeading.NOTHING_WRONG
    }

    val passed: List<Int> = levels { it == CheckVerdict.PASSED }
    val failed: List<Int> = levels { it == CheckVerdict.FAILED }
    val notChecked: List<Int> = levels {
        it == CheckVerdict.UNSETTLED || it == CheckVerdict.NOT_REPORTED || it == CheckVerdict.NOT_AVAILABLE
    }

    private fun levels(which: (CheckVerdict) -> Boolean): List<Int> =
        tiers.indices.filter { which(tiers[it]) }.map { it + 1 }

    companion object {
        /** Where level 4, the AI assistant's code, is in [tiers]. */
        private const val CODE = 3

        /** Two checks that make one level. The worst one speaks; one that cannot run here leaves it to the other. */
        private fun together(a: CheckVerdict, b: CheckVerdict): CheckVerdict = listOf(
            CheckVerdict.FAILED, CheckVerdict.UNSETTLED, CheckVerdict.NOT_THERE, CheckVerdict.NOT_REPORTED,
            CheckVerdict.PASSED,
        ).firstOrNull { it == a || it == b } ?: CheckVerdict.NOT_AVAILABLE

        fun of(
            status: VerifyStatusResponse,
            deviceResult: DeviceAttestationResult? = null,
            deviceLoading: Boolean = false,
        ): TrustLadder {
            val binary = binaryOf(status)
            return TrustLadder(
                binary = binary,
                functions = functionsOf(status, binary),
                environment = flag(status.envOk, status),
                device = deviceOf(status, deviceResult, deviceLoading),
                hosts = hostsOf(status),
                code = codeOf(status),
                registryKey = registryKeyOf(status),
                // The device's own fact, not one of the assistant's checks: its false is a false from the start.
                audit = when (status.auditOk) {
                    true -> CheckVerdict.PASSED
                    false -> CheckVerdict.FAILED
                    null -> CheckVerdict.NOT_REPORTED
                },
                attempted = status.attestationStatus != "not_attempted" && !status.attestationNotRunYet,
            )
        }

        /** A check's flag. Before the first run every flag is sent as false, which then says nothing. */
        private fun flag(sent: Boolean?, status: VerifyStatusResponse): CheckVerdict = when {
            sent == true -> CheckVerdict.PASSED
            sent == null -> CheckVerdict.NOT_REPORTED
            status.attestationNotRunYet -> CheckVerdict.UNSETTLED
            else -> CheckVerdict.FAILED
        }

        private val FAILED_WORDS = setOf("failed", "mismatch", "tampered", "signature_invalid")

        private fun binaryOf(status: VerifyStatusResponse): CheckVerdict {
            val word = status.binarySelfCheck
            return when {
                word == null -> flag(status.binaryOk.takeIf { it == false }, status)
                // "ok" is the device's own word for it, "verified" the AI assistant's.
                word == "verified" || word == "ok" -> if (status.binaryOk == false) CheckVerdict.FAILED else CheckVerdict.PASSED
                word.startsWith("unavailable") -> CheckVerdict.NOT_AVAILABLE
                word in FAILED_WORDS -> CheckVerdict.FAILED
                else -> CheckVerdict.UNSETTLED
            }
        }

        private fun functionsOf(status: VerifyStatusResponse, binary: CheckVerdict): CheckVerdict {
            val word = status.functionSelfCheck ?: status.functionIntegrity
            return when {
                !status.functionsFailedList.isNullOrEmpty() -> CheckVerdict.FAILED
                word == null -> if (status.attestationNotRunYet) CheckVerdict.UNSETTLED else CheckVerdict.NOT_REPORTED
                word == "verified" -> CheckVerdict.PASSED
                word.startsWith("unavailable") -> CheckVerdict.NOT_AVAILABLE
                // The assistant says "failed" for a check with nothing to compare too. The self-check, held against
                // the same record, says which it was; a function it names is a failure whatever that says.
                word in FAILED_WORDS ->
                    if (binary == CheckVerdict.NOT_AVAILABLE) CheckVerdict.NOT_AVAILABLE else CheckVerdict.FAILED
                else -> CheckVerdict.UNSETTLED
            }
        }

        /** Play Integrity on Android, App Attest on iOS. There is none on a desktop. */
        private fun deviceOf(
            status: VerifyStatusResponse,
            result: DeviceAttestationResult?,
            loading: Boolean,
        ): CheckVerdict = when {
            result is DeviceAttestationResult.Success -> if (result.verified) CheckVerdict.PASSED else CheckVerdict.FAILED
            status.playIntegrityOk == true -> CheckVerdict.PASSED
            result is DeviceAttestationResult.Error -> CheckVerdict.FAILED
            TrustPlatform.of(status) == TrustPlatform.DESKTOP -> CheckVerdict.NOT_AVAILABLE
            // The phone's platform refused to run it. It still holds the level: otherwise a phone whose check was
            // made impossible would read higher than one whose check failed.
            result is DeviceAttestationResult.NotSupported || loading || status.levelPending -> CheckVerdict.UNSETTLED
            else -> flag(status.playIntegrityOk, status)
        }

        private fun hostsOf(status: VerifyStatusResponse): CheckVerdict {
            val hosts = VerifySources.of(status)
            return when {
                hosts.rootAgreed -> CheckVerdict.PASSED
                hosts.disagree -> CheckVerdict.FAILED
                hosts.checked == null && status.sourcesAgreeing == null && !hosts.anyReachable -> CheckVerdict.NOT_REPORTED
                hosts.anyReachable || hosts.verified > 0 -> CheckVerdict.FAILED
                // No host was reached. That is not a failure (they may be down, or blocked from here).
                else -> CheckVerdict.UNSETTLED
            }
        }

        private fun codeOf(status: VerifyStatusResponse): CheckVerdict {
            if (moduleDifferences(status) != null) return CheckVerdict.FAILED
            val check = SoftwareCheck.ofAssistant(status)
            return when {
                check.state == SoftwareState.MISMATCH -> CheckVerdict.FAILED
                check.state == SoftwareState.VERIFIED -> CheckVerdict.PASSED
                status.moduleIntegrityOk == true && check.tone != SoftwareTone.ATTENTION -> CheckVerdict.PASSED
                check.state == SoftwareState.NOT_REPORTED -> CheckVerdict.NOT_REPORTED
                check.state == SoftwareState.NOT_CHECKABLE && TrustPlatform.of(status) == TrustPlatform.PHONE ->
                    CheckVerdict.NOT_AVAILABLE
                else -> CheckVerdict.UNSETTLED
            }
        }

        private fun registryKeyOf(status: VerifyStatusResponse): CheckVerdict {
            val word = status.registryKeyStatus?.lowercase() ?: return CheckVerdict.NOT_REPORTED
            return when {
                "inactive" in word || "revoked" in word || "expired" in word || "invalid" in word -> CheckVerdict.FAILED
                "active" in word -> CheckVerdict.PASSED
                "not_found" in word || word == "none" -> CheckVerdict.NOT_THERE
                else -> CheckVerdict.UNSETTLED
            }
        }
    }
}
