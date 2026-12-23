package ai.ciris.mobile.shared.viewmodels

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** **What each answer of the software check is drawn as** (CSD-052 section 2.2, CIRISClient#638). */
class SoftwareCheckTest {

    private fun manifest(json: String) = SoftwareManifest.parse(Json.parseToJsonElement(json))
    private fun check(state: String, reason: String? = null) = SoftwareCheck.of(SoftwareManifest(state = state, reasonId = reason))

    /** A bundle with the sentences this test needs; a key it does not hold answers itself, as `localizedString` does. */
    private val bundle = mapOf(
        "self_manifest.verified" to "MATCH",
        "self_manifest.files_match_with_caches" to "CACHES {caches}",
        "self_manifest.files_differ" to "DIFFER",
        "self_manifest.record_withdrawn" to "WITHDRAWN",
        "self_manifest.cannot_compare_yet" to "CANNOT COMPARE YET",
        "mobile.trust_check_incomplete" to "NOT COMPLETE",
        "mobile.trust_not_reported" to "NOT REPORTED",
        "mobile.settings_unknown" to "UNKNOWN",
        "surfaces.common.unknown" to "unknown",
    )

    private fun SoftwareCheck.said() = sentence { key, params ->
        params.entries.fold(bundle[key] ?: key) { s, (k, v) -> s.replace("{$k}", v) }
    }

    @Test
    fun onlyVerifiedIsGoodAndOnlyAMismatchIsAProblem() {
        val tones = SoftwareState.entries.associateWith { SoftwareCheck(it).tone }
        assertEquals(setOf(SoftwareState.VERIFIED), tones.filterValues { it == SoftwareTone.GOOD }.keys)
        assertEquals(setOf(SoftwareState.MISMATCH), tones.filterValues { it == SoftwareTone.PROBLEM }.keys)
        assertEquals(emptySet(), tones.filterValues { it == SoftwareTone.ATTENTION }.keys)
    }

    @Test
    fun threeReasonsOfNotRegisteredNeedAttention() {
        for (reason in listOf("record_withdrawn", "row_refused", "approval_refused")) {
            assertEquals(SoftwareTone.ATTENTION, check("not_registered", "self_manifest.$reason").tone, reason)
            assertEquals(SoftwareTone.NEUTRAL, check("not_checkable", "self_manifest.$reason").tone, reason)
        }
        assertEquals(SoftwareTone.NEUTRAL, check("not_registered", "self_manifest.not_registered").tone)
        assertEquals(SoftwareTone.NEUTRAL, check("not_registered", "self_manifest.something_new").tone)
    }

    @Test
    fun theReasonsSentenceIsDrawnAndAReasonWithNoneGetsItsStatesLine() {
        assertEquals("CANNOT COMPARE YET", check("not_checkable", "self_manifest.cannot_compare_yet").said())
        assertEquals("WITHDRAWN", check("not_registered", "self_manifest.record_withdrawn").said())
        for (state in listOf("not_registered", "waiting", "not_checkable")) {
            assertEquals("NOT COMPLETE", check(state, "self_manifest.something_new").said(), state)
            assertEquals("NOT COMPLETE", check(state).said(), state)
        }
        assertEquals("DIFFER", check("mismatch", "self_manifest.something_new").said())
        assertEquals("MATCH", check("verified").said())
    }

    @Test
    fun aReasonThatStatesAnotherOutcomeIsNotSaid() {
        assertEquals("DIFFER", check("mismatch", "self_manifest.verified").said())
        assertEquals("NOT COMPLETE", check("not_checkable", "self_manifest.verified").said())
    }

    @Test
    fun theCacheCountIsFilledAndAMissingOneIsUnknown() {
        val counted = manifest("""{"state":"files_match_with_caches","reason_id":"self_manifest.files_match_with_caches","files":{"caches":812}}""")
        assertEquals("CACHES 812", SoftwareCheck.of(counted).said())
        assertEquals("CACHES unknown", check("files_match_with_caches").said())
    }

    @Test
    fun noMemberIsNotReportedAndAnUnknownStateIsUnknown() {
        assertEquals("NOT REPORTED", SoftwareCheck.of(null).said())
        for (json in listOf("""{"state":"halted","reason_id":"self_manifest.verified"}""", """{"state":7}""", "{}", "[]", "\"verified\"",
            """{"state":"unknown"}""", """{"state":"not_reported"}""")) {
            val c = SoftwareCheck.of(manifest(json))
            assertEquals(SoftwareState.UNKNOWN, c.state, json)
            assertEquals("UNKNOWN", c.said(), json)
            assertEquals(SoftwareTone.NEUTRAL, c.tone, json)
        }
        assertNull(SoftwareManifest.parse(null))
        assertNull(manifest("null"))
    }

    @Test
    fun countsAreReadLeniently() {
        val m = manifest("""{"state":"mismatch","files":{"checked":1200,"passed":"many","not_checked":-1,"new":{"a":1}},
            "files_failed_count":2,"files_failed":["a/b.py",3,null,"c.so"],"checked_at":"2026-12-22T10:00:00Z"}""")!!
        assertEquals(1200, m.checked)
        assertNull(m.passed)
        assertNull(m.notChecked)
        assertNull(m.caches)
        assertEquals(2, m.failedCount)
        assertEquals(listOf("a/b.py", "c.so"), m.failed)
        assertNull(manifest("""{"state":"verified","files":[1]}""")!!.checked)
    }

    // ── the AI assistant's, before it sends a check of its own ──

    private val base = VerifyStatusResponse(loaded = true, attestationStatus = "partial", platformOs = "linux")

    @Test
    fun noRecordAndFilesDifferAreToldApart() {
        val noRecord = base.copy(moduleIntegrityOk = false)
        assertEquals("not_registered", SoftwareCheck.ofAssistant(noRecord).reason)
        assertEquals(SoftwareTone.NEUTRAL, SoftwareCheck.ofAssistant(noRecord).tone)
        val evidence = listOf(
            base.copy(moduleIntegrityOk = false, pythonFailedModules = listOf("x.py")),
            base.copy(moduleIntegrityOk = false, pythonModulesFailed = 1),
            base.copy(moduleIntegrityOk = false, filesFailedList = listOf("x.py")),
            base.copy(moduleIntegrityOk = false, filesFailed = 1),
            base.copy(moduleIntegrityOk = false, moduleIntegritySummary = mapOf("failed" to 1)),
            base.copy(moduleIntegrityOk = false, registryMismatchFiles = mapOf("x.py" to Json.parseToJsonElement("{}"))),
            // A pass that carries its own difference is not a pass.
            base.copy(moduleIntegrityOk = true, diskAgentMismatch = mapOf("x.py" to Json.parseToJsonElement("{}"))),
        )
        for (e in evidence) {
            assertEquals(SoftwareState.MISMATCH, SoftwareCheck.ofAssistant(e).state, "$e")
            assertEquals(1, SoftwareCheck.ofAssistant(e).facts.failedCount)
        }
        // Passed: the older per-file counts it already accounts for do not turn it.
        assertEquals(SoftwareState.VERIFIED, SoftwareCheck.ofAssistant(base.copy(moduleIntegrityOk = true, filesFailed = 9)).state)
    }

    @Test
    fun aRecordWithMissingFilesIsNeitherNoRecordNorADifference() {
        val c = SoftwareCheck.ofAssistant(base.copy(moduleIntegrityOk = false, moduleIntegritySummary = mapOf("total_manifest" to 10, "verified" to 8, "missing" to 2)))
        assertEquals(SoftwareState.NOT_CHECKABLE, c.state)
        assertEquals("NOT COMPLETE", c.said())
    }

    @Test
    fun onAPhoneItIsNotAvailableUnlessFilesDiffer() {
        val phone = base.copy(platformOs = "android", moduleIntegrityOk = false)
        assertEquals("phone_app", SoftwareCheck.ofAssistant(phone).reason)
        assertEquals(SoftwareState.MISMATCH, SoftwareCheck.ofAssistant(phone.copy(filesFailedList = listOf("x.py"))).state)
        assertEquals(SoftwareState.VERIFIED, SoftwareCheck.ofAssistant(phone.copy(moduleIntegrityOk = true)).state)
    }

    @Test
    fun notSentIsNotReportedAndBeforeTheFirstRunItWaits() {
        assertEquals(SoftwareState.NOT_REPORTED, SoftwareCheck.ofAssistant(base).state)
        assertEquals(SoftwareState.WAITING, SoftwareCheck.ofAssistant(base.copy(moduleIntegrityOk = false, attestationStatus = "pending")).state)
    }

    @Test
    fun itsOwnCheckIsReadWhenItSendsOne() {
        val sent = base.copy(moduleIntegrityOk = false, agentManifest = SoftwareManifest(state = "verified"))
        assertEquals(SoftwareState.VERIFIED, SoftwareCheck.ofAssistant(sent).state)
    }

    @Test
    fun atMostTwentyNamesAreDrawnAndTheCountIsWhole() {
        val c = SoftwareCheck.ofAssistant(base.copy(moduleIntegrityOk = false, filesFailedList = List(37) { "f$it" }))
        assertEquals(37, c.facts.failedCount)
        assertEquals(MAX_NAMED_FILES, c.facts.failed.size)
        assertFalse(c.tone == SoftwareTone.NEUTRAL)
    }
}
