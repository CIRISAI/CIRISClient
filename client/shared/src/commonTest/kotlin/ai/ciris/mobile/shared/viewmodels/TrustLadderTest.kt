package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.DeviceAttestationResult
import ai.ciris.mobile.shared.viewmodels.CheckVerdict.FAILED
import ai.ciris.mobile.shared.viewmodels.CheckVerdict.NOT_AVAILABLE
import ai.ciris.mobile.shared.viewmodels.CheckVerdict.NOT_REPORTED
import ai.ciris.mobile.shared.viewmodels.CheckVerdict.NOT_THERE
import ai.ciris.mobile.shared.viewmodels.CheckVerdict.PASSED
import ai.ciris.mobile.shared.viewmodels.CheckVerdict.UNSETTLED
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * **The level table of CSD-052 section 2.3, every row** (CIRISClient#638). Each row changes one check of an answer
 * whose other checks all passed, and holds what that check, the level and the heading then are. [level] is what the
 * whole answer reads with only that check changed.
 */
class TrustLadderTest {

    private val phone = VerifyStatusResponse(
        loaded = true, attestationStatus = "verified", platformOs = "android",
        binaryOk = true, binarySelfCheck = "verified", functionSelfCheck = "verified",
        envOk = true, playIntegrityOk = true,
        sources = listOf(VerifySource("https://a", reachable = true, verified = true, bundleFingerprint = "f")),
        moduleIntegrityOk = true, registryKeyStatus = "active", auditOk = true,
    )
    private val desktop = phone.copy(platformOs = "macos")
    private val unread = phone.copy(platformOs = null)

    private class Row(
        val name: String,
        val answer: VerifyStatusResponse,
        val which: (TrustLadder) -> CheckVerdict,
        val verdict: CheckVerdict,
        val level: Int,
        val heading: TrustHeading,
        val device: DeviceAttestationResult? = null,
        val loading: Boolean = false,
    )

    private fun run(rows: List<Row>) {
        for (r in rows) {
            val l = TrustLadder.of(r.answer, r.device, r.loading)
            assertEquals(r.verdict, r.which(l), "${r.name}: the check")
            assertEquals(r.level, l.level, "${r.name}: the level")
            assertEquals(r.heading, l.heading, "${r.name}: the heading")
            assertEquals(r.verdict == FAILED, l.heading == TrustHeading.ISSUES, "${r.name}: wrong exactly when a check failed")
        }
    }

    private val full = TrustHeading.FULL
    private val issues = TrustHeading.ISSUES
    private val fine = TrustHeading.NOTHING_WRONG

    @Test
    fun level1TheSelfCheck() = run(listOf(
        Row("verified", phone, { it.binary }, PASSED, 5, full),
        Row("ok, the device's word", phone.copy(binarySelfCheck = "ok"), { it.binary }, PASSED, 5, full),
        Row("verified, but binary_ok false", phone.copy(binaryOk = false), { it.binary }, FAILED, 0, issues),
        Row("failed", phone.copy(binarySelfCheck = "failed", binaryOk = false), { it.binary }, FAILED, 0, issues),
        Row("mismatch", desktop.copy(binarySelfCheck = "mismatch"), { it.binary }, FAILED, 0, issues),
        Row("unavailable", desktop.copy(binarySelfCheck = "unavailable:no_manifest", binaryOk = false), { it.binary }, NOT_AVAILABLE, 5, fine),
        Row("absent", phone.copy(binarySelfCheck = null, binaryOk = null), { it.binary }, NOT_REPORTED, 5, fine),
        Row("absent, binary_ok false", phone.copy(binarySelfCheck = null, binaryOk = false), { it.binary }, FAILED, 0, issues),
        Row("a word not known", phone.copy(binarySelfCheck = "resting"), { it.binary }, UNSETTLED, 0, fine),
    ))

    @Test
    fun level1TheFunctionCheck() = run(listOf(
        Row("failed under a passed self-check: said, and the level kept as before", phone.copy(functionSelfCheck = "failed"), { it.functions }, FAILED, 5, issues),
        Row("failed with nothing to compare", desktop.copy(binarySelfCheck = "unavailable:no_manifest", functionSelfCheck = "failed"), { it.functions }, NOT_AVAILABLE, 5, fine),
        Row("a named function failed, no self-check", desktop.copy(binarySelfCheck = "unavailable:no_manifest", functionSelfCheck = "failed", functionsFailedList = listOf("sign")), { it.functions }, FAILED, 0, issues),
        Row("unavailable", phone.copy(functionSelfCheck = "unavailable:x"), { it.functions }, NOT_AVAILABLE, 5, full),
        Row("absent", phone.copy(functionSelfCheck = null), { it.functions }, NOT_REPORTED, 5, full),
    ))

    @Test
    fun level2TheEnvironment() = run(listOf(
        Row("true", desktop, { it.environment }, PASSED, 5, full),
        Row("false", phone.copy(envOk = false), { it.environment }, FAILED, 1, issues),
        Row("false on a desktop", desktop.copy(envOk = false, playIntegrityOk = false), { it.environment }, FAILED, 1, issues),
        Row("absent", phone.copy(envOk = null), { it.environment }, NOT_REPORTED, 5, fine),
    ))

    @Test
    fun level2TheDeviceCheck() = run(listOf(
        Row("desktop, false", desktop.copy(playIntegrityOk = false), { it.device }, NOT_AVAILABLE, 5, full),
        Row("desktop, false and pending", desktop.copy(playIntegrityOk = false, levelPending = true), { it.device }, NOT_AVAILABLE, 5, full),
        Row("desktop, absent", desktop.copy(playIntegrityOk = null), { it.device }, NOT_AVAILABLE, 5, full),
        Row("phone, true", phone, { it.device }, PASSED, 5, full),
        Row("phone, pending", phone.copy(playIntegrityOk = false, levelPending = true), { it.device }, UNSETTLED, 1, fine),
        Row("phone, being asked", phone.copy(playIntegrityOk = false), { it.device }, UNSETTLED, 1, fine, loading = true),
        Row("phone, false", phone.copy(playIntegrityOk = false), { it.device }, FAILED, 1, issues),
        Row("phone, the platform said no", phone, { it.device }, FAILED, 1, issues, DeviceAttestationResult.Success(false, "NONE")),
        Row("phone, the platform said yes", phone.copy(playIntegrityOk = false), { it.device }, PASSED, 5, full, DeviceAttestationResult.Success(true, "MEETS_DEVICE_INTEGRITY")),
        Row("phone, the ask failed", phone.copy(playIntegrityOk = false, levelPending = true), { it.device }, FAILED, 1, issues, DeviceAttestationResult.Error("x")),
        Row("phone, not supported", phone.copy(playIntegrityOk = false), { it.device }, UNSETTLED, 1, fine, DeviceAttestationResult.NotSupported),
        Row("phone, absent", phone.copy(playIntegrityOk = null), { it.device }, NOT_REPORTED, 5, fine),
        Row("platform not sent, false", unread.copy(playIntegrityOk = false), { it.device }, FAILED, 1, issues),
    ))

    @Test
    fun level3TheTrustRootHosts() {
        fun hosts(vararg h: VerifySource) = phone.copy(sources = h.toList())
        val down = VerifySource("https://b", reachable = false)
        run(listOf(
            Row("one of two verified", hosts(phone.sources[0], down), { it.hosts }, PASSED, 5, full),
            Row("two disagree", hosts(phone.sources[0], VerifySource("https://b", true, true, "g")), { it.hosts }, FAILED, 2, issues),
            Row("reached, none verified", hosts(VerifySource("https://a", reachable = true)), { it.hosts }, FAILED, 2, issues),
            Row("none reached", hosts(down), { it.hosts }, UNSETTLED, 2, fine),
            Row("no list, 2 of 3 agree", hosts().copy(sourcesAgreeing = 2), { it.hosts }, PASSED, 5, full),
            Row("no list, 1 of 3 agrees", hosts().copy(sourcesAgreeing = 1), { it.hosts }, FAILED, 2, issues),
            Row("an empty list, none agrees, none reached", hosts().copy(sourcesAgreeing = 0, httpsUsOk = false), { it.hosts }, UNSETTLED, 2, fine),
            Row("absent", hosts(), { it.hosts }, NOT_REPORTED, 5, fine),
        ))
    }

    @Test
    fun level4TheAssistantsCode() = run(listOf(
        Row("true", desktop, { it.code }, PASSED, 5, full),
        Row("false, files named", desktop.copy(moduleIntegrityOk = false, pythonFailedModules = listOf("x.py")), { it.code }, FAILED, 3, issues),
        Row("false, files named, on a phone", phone.copy(moduleIntegrityOk = false, filesFailedList = listOf("x.py")), { it.code }, FAILED, 3, issues),
        Row("false, no record, desktop", desktop.copy(moduleIntegrityOk = false), { it.code }, UNSETTLED, 3, fine),
        Row("false, phone: never past 3, whatever level 5 says", phone.copy(moduleIntegrityOk = false), { it.code }, NOT_AVAILABLE, 3, fine),
        Row("absent", phone.copy(moduleIntegrityOk = null), { it.code }, NOT_REPORTED, 3, fine),
        Row("true on a desktop, the device check left out", desktop.copy(playIntegrityOk = false, registryKeyStatus = "not_found"), { it.code }, PASSED, 4, TrustHeading.ASSISTANT),
        Row("its own check: mismatch", desktop.copy(agentManifest = SoftwareManifest("mismatch")), { it.code }, FAILED, 3, issues),
        Row("its own check: verified", desktop.copy(moduleIntegrityOk = null, agentManifest = SoftwareManifest("verified")), { it.code }, PASSED, 5, full),
        Row("its own check: verified, files named", desktop.copy(moduleIntegrityOk = false, filesFailed = 1, agentManifest = SoftwareManifest("verified")), { it.code }, FAILED, 3, issues),
        Row("its own check: a withdrawn record", desktop.copy(agentManifest = SoftwareManifest("not_registered", "self_manifest.record_withdrawn")), { it.code }, UNSETTLED, 3, fine),
        Row("its own check: caches", desktop.copy(moduleIntegrityOk = null, agentManifest = SoftwareManifest("files_match_with_caches")), { it.code }, UNSETTLED, 3, fine),
    ))

    @Test
    fun level5TheKeyAndTheAuditTrail() = run(listOf(
        Row("active", desktop, { it.registryKey }, PASSED, 5, full),
        Row("not_found", desktop.copy(registryKeyStatus = "not_found"), { it.registryKey }, NOT_THERE, 4, TrustHeading.ASSISTANT),
        Row("revoked", desktop.copy(registryKeyStatus = "revoked"), { it.registryKey }, FAILED, 4, issues),
        Row("inactive", desktop.copy(registryKeyStatus = "inactive"), { it.registryKey }, FAILED, 4, issues),
        Row("not_checked", desktop.copy(registryKeyStatus = "not_checked"), { it.registryKey }, UNSETTLED, 4, TrustHeading.ASSISTANT),
        Row("absent", desktop.copy(registryKeyStatus = null), { it.registryKey }, NOT_REPORTED, 4, TrustHeading.ASSISTANT),
        Row("audit false", desktop.copy(auditOk = false), { it.audit }, FAILED, 4, issues),
        Row("audit absent", desktop.copy(auditOk = null), { it.audit }, NOT_REPORTED, 4, TrustHeading.ASSISTANT),
    ))

    @Test
    fun beforeTheFirstRunNoFalseIsAFailure() {
        val l = TrustLadder.of(phone.copy(
            attestationStatus = "pending", levelPending = true, binarySelfCheck = null, functionSelfCheck = null, registryKeyStatus = null,
            binaryOk = false, envOk = false, playIntegrityOk = false, moduleIntegrityOk = false, sources = emptyList(), sourcesAgreeing = 0,
        ))
        assertEquals(0, l.level)
        assertEquals(TrustHeading.NOT_STARTED, l.heading)
        assertEquals(emptyList(), l.failed)
    }

    /** CIRISAgent 3.1.0 on a desktop whose version is registered: the level was 0, "Issues Detected". */
    @Test
    fun aRegisteredDesktopReadsLevel4() {
        val l = TrustLadder.of(desktop.copy(
            attestationStatus = "partial", binaryOk = false, binarySelfCheck = "unavailable:no_manifest", functionSelfCheck = "failed",
            playIntegrityOk = false, registryKeyStatus = "not_found",
        ))
        assertEquals(4, l.level)
        assertEquals(TrustHeading.ASSISTANT, l.heading)
        assertEquals(listOf(2, 3, 4), l.passed)
        assertEquals(listOf(1), l.notChecked)
    }

    /**
     * Over every combination of the five levels: a level is claimed only if it passed, never over one that failed or
     * has no answer, and a passed level under nothing worse is never lost. Levels 4 and 5 need level 4 itself.
     */
    @Test
    fun noFailureIsPassedOverAndNoPassIsLost() {
        val values = CheckVerdict.entries
        fun each(n: Int): List<List<CheckVerdict>> = if (n == 0) listOf(emptyList()) else each(n - 1).flatMap { l -> values.map { l + it } }
        for (v in each(5)) {
            val l = TrustLadder(v[0], NOT_REPORTED, v[1], v[1], v[2], v[3], v[4], v[4], true)
            assertEquals(v, l.tiers)
            val holds = v.indexOfFirst { it == FAILED || it == UNSETTLED || it == NOT_THERE }.let { if (it < 0) 5 else it }
            val claimable = if (v[3] == PASSED) holds else minOf(holds, 3)
            assertEquals((v.take(claimable).lastIndexOf(PASSED)) + 1, l.level, "$v")
            assertTrue(l.level < 4 || v[3] == PASSED, "4 or 5 with the code never passed: $v")
            assertEquals(FAILED in v, l.heading == TrustHeading.ISSUES, "$v")
            assertTrue(l.heading != TrustHeading.FULL || v.all { it == PASSED }, "$v")
        }
    }
}
