package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * AN AUDIT ENTRY'S INTEGRITY IS DRAWN AS THE AGENT FOUND IT (CSD-071).
 *
 * CIRISAgent 3.1 sends `integrity_valid` true (checked, intact), false (not; `integrity_warnings` says why) or null
 * (not checked), and `integrity_checked: true` beside the entries. An agent before 3.1 always sent true and never
 * checked. So: false is "Not intact" with its reasons; null or no member is "Not verified", never intact and never a
 * fault; true is "Intact" only with the marker, and without it nothing is drawn, as before.
 */
class AuditIntegrityTest {

    @BeforeTest fun arm() = FirstRunKit.arm()
    @AfterTest fun disarm() = FirstRunKit.disarm()

    @Test
    fun theFourReadings() {
        assertEquals(AuditIntegrity.INTACT, auditIntegrity(true, agentChecks = true))
        assertEquals(AuditIntegrity.UNSAID, auditIntegrity(true, agentChecks = false), "an unchecked true says nothing")
        assertEquals(AuditIntegrity.NOT_INTACT, auditIntegrity(false, agentChecks = true))
        assertEquals(AuditIntegrity.NOT_INTACT, auditIntegrity(false, agentChecks = false))
        assertEquals(AuditIntegrity.NOT_VERIFIED, auditIntegrity(null, agentChecks = true))
        assertEquals(AuditIntegrity.NOT_VERIFIED, auditIntegrity(null, agentChecks = false))
    }

    private fun entry(id: String, valid: String?) =
        """{"id":"$id","action":"SPEAK","actor":"agent","timestamp":"2026-12-22T00:00:00Z","context":{}""" +
            (if (valid == null) "" else ""","integrity_valid":$valid""") +
            (if (valid == "false") ""","integrity_warnings":["entry_hash_mismatch: row 12"]""" else "") + "}"

    private fun answer(marker: Boolean) = """{"data":{"entries":[""" +
        listOf(entry("aaaa0001", "true"), entry("aaaa0002", "false"), entry("aaaa0003", "null"), entry("aaaa0004", null))
            .joinToString(",") + """],"total":4,"offset":0,"limit":100""" +
        (if (marker) ""","integrity_checked":true""" else "") + "}}"

    private fun read(marker: Boolean): Map<String, Pair<AuditIntegrity, List<String>>> = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                val b = answer(marker).toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, b.size.toLong())
                ex.responseBody.use { it.write(b) }
            }
            start()
        }
        try {
            val data = CIRISApiClient("http://127.0.0.1:${server.address.port}", "sess:test").getAuditEntries()
            assertEquals(marker, data.integrityChecked)
            data.entries.associate { it.id to (auditIntegrity(it.integrityValid, data.integrityChecked) to it.integrityWarnings) }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun withTheMarkerEachEntryReadsAsTheAgentFoundIt() {
        val r = read(marker = true)
        assertEquals(AuditIntegrity.INTACT, r.getValue("aaaa0001").first)
        assertEquals(AuditIntegrity.NOT_INTACT to listOf("entry_hash_mismatch: row 12"), r.getValue("aaaa0002"))
        assertEquals(AuditIntegrity.NOT_VERIFIED, r.getValue("aaaa0003").first, "null")
        assertEquals(AuditIntegrity.NOT_VERIFIED, r.getValue("aaaa0004").first, "no member")
    }

    @Test
    fun withoutTheMarkerTrueSaysNothing() {
        val r = read(marker = false)
        assertEquals(AuditIntegrity.UNSAID, r.getValue("aaaa0001").first, "an agent before 3.1: its true was never checked")
        assertEquals(AuditIntegrity.NOT_INTACT, r.getValue("aaaa0002").first)
        assertEquals(AuditIntegrity.NOT_VERIFIED, r.getValue("aaaa0003").first)
        assertEquals(AuditIntegrity.NOT_VERIFIED, r.getValue("aaaa0004").first)
    }

    private fun drawn(e: AuditEntryData): Map<String, String?> {
        FirstRunKit.registered.clear()
        FirstRunKit.Scene(500, 900, 1f) {
            FirstRunKit.Themed { AuditEntryCard(entry = e, isExpanded = true, onToggleExpand = {}) }
        }.use { scene ->
            scene.frames(5)
            // Read before the scene closes: closing it unregisters every element.
            return FirstRunKit.registered.mapValues { it.value.text }
        }
    }

    private fun data(id: String, i: AuditIntegrity, warnings: List<String> = emptyList()) = AuditEntryData(
        id = id, action = "SPEAK", actor = "agent", timestamp = "2026-12-22T00:00:00Z", outcome = "success",
        integrity = i, integrityWarnings = warnings,
    )

    @Test
    fun eachReadingIsDrawnInItsWords() {
        val en = FirstRunKit.english
        assertEquals(en.getString("audit_integrity_intact"), drawn(data("bbbb0001", AuditIntegrity.INTACT))["txt_audit_integrity_bbbb0001"])
        val broken = drawn(data("bbbb0002", AuditIntegrity.NOT_INTACT, listOf("sequence_gap: 40 to 42")))
        assertEquals("Not intact", broken["txt_audit_integrity_bbbb0002"])
        assertEquals("sequence_gap: 40 to 42", broken["txt_audit_integrity_warning_bbbb0002_0"])
        assertEquals("Not verified", drawn(data("bbbb0003", AuditIntegrity.NOT_VERIFIED))["txt_audit_integrity_bbbb0003"])
        val unsaid = drawn(data("bbbb0004", AuditIntegrity.UNSAID))
        assertFalse("txt_audit_integrity_bbbb0004" in unsaid, "nothing new for an unchecked true: ${unsaid.keys}")
        assertTrue(unsaid.keys.none { it.startsWith("txt_audit_integrity_warning") })
        assertNull(auditIntegrityKey(AuditIntegrity.UNSAID))
    }
}
