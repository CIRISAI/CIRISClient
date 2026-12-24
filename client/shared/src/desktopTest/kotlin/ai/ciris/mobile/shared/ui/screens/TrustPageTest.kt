package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.ClientMode
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.OneThread
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.use
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **The trust page over a server's answer** (CSD-052, CIRISClient#638): the real page and the real client, against a
 * stub that answers what each kind of server and AI assistant sends. Read through the tags a driver sees.
 */
// csd-case: CSD-052 verify=ok
// csd-case: CSD-052 verify=failed
class TrustPageTest {

    private val registered: MutableMap<String, String> = ConcurrentHashMap()
    private val seen = CopyOnWriteArrayList<String>()
    private val main = OneThread()
    @Volatile private var node = ""
    @Volatile private var assistant: String? = null
    /** What the AI assistant's route answers in place of a success. */
    @Volatile private var failing: Pair<Int, String>? = null

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            val uri = exchange.requestURI
            val body = when (uri.rawPath) {
                "/v1/system/verify-status" -> node
                "/v1/agent/verify-status" -> assistant
                else -> null
            }
            if ("verify-status" in uri.rawPath) seen += uri.rawPath + (uri.rawQuery?.let { "?$it" } ?: "")
            val no = failing.takeIf { uri.rawPath == "/v1/agent/verify-status" }
            val bytes = (no?.second ?: body?.let { """{"data":$it}""" } ?: """{"detail":"Not Found"}""").toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(no?.first ?: if (body == null) 404 else 200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        start()
    }

    @AfterTest
    fun stop() {
        server.stop(0)
        TestAutomation.configure(onRegister = { _, _, _, _, _, _ -> }, onUnregister = {}, onSetScreen = {}, onClear = {}, isEnabled = { false })
    }

    /** The page, once it has drawn an answer. [then] may go on driving it; `until` renders until its condition holds. */
    private fun page(mode: ClientMode, then: (until: (() -> Boolean) -> Boolean) -> Unit) {
        registered.clear()
        seen.clear()
        TestAutomation.configure(
            onRegister = { tag, _, _, _, _, text -> registered[tag] = text.orEmpty() },
            onUnregister = { registered.remove(it) },
            onSetScreen = {}, onClear = { registered.clear() }, isEnabled = { true },
        )
        val client = CIRISApiClient("http://127.0.0.1:${server.address.port}", "sess:test").apply { setClientMode(mode) }
        ImageComposeScene(width = 500, height = 3000, coroutineContext = main) { TrustPage(apiClient = client, onNavigateBack = {}) }.use { scene ->
            var frame = 0L
            fun until(ms: Long = 9_000, done: () -> Boolean): Boolean {
                val end = System.currentTimeMillis() + ms
                while (System.currentTimeMillis() < end) {
                    frame += 16_000_000L
                    main.turn()
                    scene.render(frame).close()
                    if (done()) return true
                    Thread.sleep(16)
                }
                return false
            }
            assertTrue(until { "btn_learn_more" in registered || "btn_trust_retry" in registered }, "an answer is drawn: $registered")
            until(100) { false }
            then { until(done = it) }
        }
    }

    private fun tag(name: String): String? = registered[name]

    // ── the answers ──

    /** CIRISServer 0.7.6 (`src/health.rs`, v0.7.6), member for member. */
    private fun server076(extra: String = "", os: String = "macos") = """{"loaded":true,"binary_ok":true,"version":"0.7.6",
        "agent_version":"0.7.6","role":"fabric-node","hardware_type":"SOFTWARE_ONLY","hardware_backed":false,
        "key_storage_mode":"software","key_status":"active","key_id":"k-1","ed25519_fingerprint":"1","attestation_status":"verified",
        "registry_ok":true,"audit_ok":true,"binary_self_check":"ok","max_level":2,"level_pending":false,"attestation_mode":"partial",
        "platform_os":"$os","platform_arch":"aarch64","checks":{"verify_loaded":true},"disclaimer":"d"$extra}"""

    /** CIRISAgent 3.1.0's merged answer: the device's own members, and every flag of its attestation (`exclude_none`). */
    private fun assistant310(
        os: String = "macos", binary: String = "unavailable:no_manifest", module: Boolean = false, play: Boolean = false,
        pending: Boolean = false, status: String = "partial", extra: String = "",
    ) = """{"loaded":true,"version":"0.7.6","agent_version":"3.1.0","role":"fabric-node","hardware_type":"SOFTWARE_ONLY","hardware_backed":false,
        "key_storage_mode":"software","key_status":"active","key_id":"k-1","ed25519_fingerprint":"1","registry_ok":true,"audit_ok":true,
        "platform_os":"$os","platform_arch":"aarch64","checks":{"verify_loaded":true},
        "attestation_status":"$status","dns_us_ok":false,"dns_eu_ok":false,"https_us_ok":true,"https_eu_ok":true,
        "binary_ok":${binary == "verified"},"file_integrity_ok":false,"env_ok":true,"play_integrity_ok":$play,"max_level":0,
        "level_pending":$pending,"attestation_mode":"partial","binary_self_check":"$binary","function_self_check":"${if (binary == "verified") "verified" else "failed"}",
        "function_integrity":"failed","registry_key_status":"not_found","python_integrity_ok":false,"python_hash_valid":false,
        "module_integrity_ok":$module,"sources_agreeing":1,
        "sources":[{"endpoint":"https://a.example","reachable":true,"verified":true,"bundle_fingerprint":"sha256:f"}],
        "registry_reachable":true,"cached_at":"2026-12-22T10:00:00.123456Z"$extra}"""

    private fun manifest(state: String, reason: String, rest: String = "") =
        ""","verify_version":"25.3.0","manifest":{"project":"ciris-server","version":"0.7.7","target":"t","state":"$state",
            "reason_id":"self_manifest.$reason","checked_at":"2026-12-22T10:00:00Z","row_id":null,"standing":null,"approval":null,"files":{}$rest}"""

    // ── this device's check ──

    @Test
    fun eachStateIsDrawnForThisDevice() {
        val states = mapOf(
            "verified" to "verified", "files_match_with_caches" to "files_match_with_caches", "mismatch" to "files_differ",
            "not_registered" to "record_withdrawn", "waiting" to "row_waiting", "not_checkable" to "cannot_compare_yet",
        )
        for ((state, reason) in states) {
            node = server076(manifest(state, reason))
            page(ClientMode.NODE) {
                assertEquals(state, tag("txt_trust_check_state.device"))
                assertEquals(reason, tag("txt_trust_check_reason.device"))
            }
        }
    }

    @Test
    fun anUnknownStateAndAnUnknownReasonAreDrawnWithoutTheirIds() {
        node = server076(manifest("halted", "verified"))
        page(ClientMode.NODE) { assertEquals("unknown", tag("txt_trust_check_state.device")) }
        node = server076(manifest("not_checkable", "something_new"))
        page(ClientMode.NODE) { assertEquals("not_checkable", tag("txt_trust_check_state.device")) }
    }

    @Test
    fun theFilesThatDifferAreListedWhenTheAnswerNamesThem() {
        node = server076(manifest("mismatch", "files_differ", ""","files_failed_count":2,"files_failed":["a/b.py","c.so"]"""))
        page(ClientMode.NODE) { assertEquals("a/b.py\nc.so", tag("txt_trust_check_files.device")) }
        // Not the owner's session: the count, and no list.
        node = server076(manifest("mismatch", "files_differ", ""","files_failed_count":2"""))
        page(ClientMode.NODE) { assertFalse("txt_trust_check_files.device" in registered) }
    }

    @Test
    fun withNoAssistantThereIsNoLevelAndNoAssistantsPart() {
        node = server076()
        page(ClientMode.NODE) {
            assertEquals("not_reported", tag("txt_trust_check_state.device"), "0.7.6 sends no such member")
            for (t in listOf("card_trust_summary", "txt_trust_level", "trust_tiers", "item_tier_1", "card_trust_check.assistant")) assertFalse(t in registered, t)
            assertEquals(listOf("/v1/system/verify-status"), seen.toList())
        }
    }

    // ── with an AI assistant ──

    @Test
    fun anAssistantBefore31HasNoLevelBecauseTheDevicesAnswerMakesNone() {
        assistant = null
        for (answer in listOf(server076(), server076(manifest("not_checkable", "cannot_compare_yet")).replace("\"binary_ok\":true", "\"binary_ok\":false"))) {
            node = answer
            page(ClientMode.AGENT) {
                assertEquals("not_reported", tag("txt_trust_check_state.assistant"))
                for (t in listOf("card_trust_summary", "txt_trust_level", "txt_trust_verdict", "trust_tiers", "item_tier_1", "card_trust_log")) {
                    assertFalse(t in registered, "$t is drawn from this device's own answer")
                }
            }
        }
    }

    @Test
    fun a310DesktopWithARegisteredVersion() {
        assistant = assistant310(module = true, extra = ""","module_integrity_summary":{"total_manifest":900,"verified":900,"failed":0}""")
        page(ClientMode.AGENT) {
            assertEquals("not_reported", tag("txt_trust_check_state.device"))
            assertEquals("verified", tag("txt_trust_check_state.assistant"))
            assertEquals("4", tag("txt_trust_level"))
            assertEquals("assistant", tag("txt_trust_verdict"))
            assertEquals("not_available", tag("chip_trust_tier_verdict.1"))
            assertEquals("passed", tag("chip_trust_tier_verdict.4"))
        }
    }

    @Test
    fun a310DesktopTellsNoRecordFromFilesThatDiffer() {
        assistant = assistant310()
        page(ClientMode.AGENT) {
            assertEquals("not_registered", tag("txt_trust_check_state.assistant"))
            assertEquals("3", tag("txt_trust_level"))
            assertEquals("nothing_wrong", tag("txt_trust_verdict"))
        }
        assistant = assistant310(extra = ""","python_modules_failed":1,"python_failed_modules":{"ciris_engine/x.py":"hash_mismatch"}""")
        page(ClientMode.AGENT) {
            assertEquals("mismatch", tag("txt_trust_check_state.assistant"))
            assertEquals("ciris_engine/x.py", tag("txt_trust_check_files.assistant"))
            assertEquals("3", tag("txt_trust_level"))
            assertEquals("issues", tag("txt_trust_verdict"))
            assertEquals("failed", tag("chip_trust_tier_verdict.4"))
        }
    }

    @Test
    fun a310PhoneStopsAt3WithNoFailureAndAtOneWhileItsDeviceCheckIsOut() {
        assistant = assistant310(os = "android", binary = "verified", play = true)
        page(ClientMode.AGENT) {
            assertEquals("not_checkable", tag("txt_trust_check_state.assistant"))
            assertEquals("phone_app", tag("txt_trust_check_reason.assistant"))
            assertEquals("3", tag("txt_trust_level"))
            assertEquals("nothing_wrong", tag("txt_trust_verdict"))
        }
        assistant = assistant310(os = "android", binary = "verified", pending = true)
        page(ClientMode.AGENT) {
            assertEquals("1", tag("txt_trust_level"))
            assertEquals("nothing_wrong", tag("txt_trust_verdict"))
        }
        assistant = assistant310(os = "android", binary = "verified")
        page(ClientMode.AGENT) {
            assertEquals("1", tag("txt_trust_level"))
            assertEquals("issues", tag("txt_trust_verdict"))
        }
    }

    @Test
    fun theDevicesMemberArrivesThroughTheAssistantsAnswerAndItsOwnIsDrawnBesideIt() {
        assistant = assistant310(extra = manifest("not_checkable", "cannot_compare_yet") + ""","agent_manifest":{"state":"files_match_with_caches",
            "reason_id":"self_manifest.files_match_with_caches","files":{"caches":812}}""")
        page(ClientMode.AGENT) {
            assertEquals("not_checkable", tag("txt_trust_check_state.device"))
            assertEquals("files_match_with_caches", tag("txt_trust_check_state.assistant"))
        }
    }

    @Test
    fun beforeTheAssistantsFirstRunNothingHasFailed() {
        assistant = """{"loaded":true,"platform_os":"macos","audit_ok":true,"registry_ok":true,"attestation_status":"pending","level_pending":true,
            "max_level":0,"binary_ok":false,"env_ok":false,"play_integrity_ok":false,"module_integrity_ok":false,"sources":[],"sources_agreeing":0}"""
        page(ClientMode.AGENT) {
            assertTrue("text_trust_not_attempted" in registered)
            assertEquals("waiting", tag("txt_trust_check_state.assistant"))
            assertFalse(registered.any { (k, v) -> k.startsWith("chip_trust_tier_verdict") && v == "failed" }, "$registered")
        }
    }

    // ── asking again ──

    @Test
    fun refreshIsOneRequestAndDrawsWhatCameBack() {
        node = server076(manifest("not_checkable", "comparison_stopped"))
        page(ClientMode.NODE) { until ->
            node = server076(manifest("verified", "verified"))
            assertTrue(TestAutomation.triggerClick("btn_trust_refresh"))
            assertTrue(until { tag("txt_trust_check_state.device") == "verified" }, "$registered")
            assertEquals(listOf("/v1/system/verify-status", "/v1/system/verify-status?refresh=true"), seen.toList())
        }
    }

    @Test
    fun aWaitingCheckIsReadAgainAndASettledOneIsNot() {
        node = server076(manifest("waiting", "row_waiting"))
        page(ClientMode.NODE) { until ->
            node = server076(manifest("verified", "verified"))
            assertTrue(until { tag("txt_trust_check_state.device") == "verified" }, "$registered")
            assertEquals(2, seen.size)
            assertFalse(until { seen.size > 2 }, "a settled check is not read again: $seen")
        }
    }

    @Test
    fun theDevicesReleaseIsNotDrawnAsCirisVerifys() {
        val old = ai.ciris.mobile.shared.viewmodels.VerifyStatusResponse(loaded = true, version = "0.7.6", agentVersion = "3.1.0")
        assertEquals(listOf("mobile.trust_agent_ver" to "3.1.0"), trustVersionBadges(old, isNode = false))
        assertEquals(emptyList(), trustVersionBadges(old, isNode = true))
        assertEquals(emptyList(), trustVersionBadges(old.copy(deviceAnswer = true), isNode = false), "this device's release is no AI assistant's version")
        assertEquals(listOf("mobile.trust_verify_ver" to "25.3.0"), trustVersionBadges(old.copy(verifyVersion = "25.3.0"), isNode = true))
    }

    /** Nobody read the attestation, so nothing is said about it, and nothing of the exception (CIRISClient#695). */
    @Test
    fun aReadThatFailedSaysThatItCouldNotBeRead() {
        node = """{"loaded":false,"error":"Verify status failed: HTTP 502 Bad Gateway"}"""
        page(ClientMode.NODE) {
            assertEquals("error", tag("state_trust_ladder"))
            assertEquals("mobile.state_read_failed\nmobile.state_read_failed_body", tag("state_trust_ladder__error"))
            assertTrue("btn_trust_retry" in registered)
        }
        // The AI assistant's no: it is no answer about the attestation either.
        failing = 401 to """{"detail":"Not signed in"}"""
        page(ClientMode.AGENT) {
            assertEquals("mobile.state_read_failed\nmobile.state_read_failed_body", tag("state_trust_ladder__error"))
        }
    }

    /** Every word of the page comes from the bundle: none is written where it draws, speaks or copies one. */
    @Test
    fun noWordOfThePageIsWrittenInTheCode() {
        val page = java.io.File("src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/TrustPage.kt").readText().replace(Regex("//[^\n]*"), "")
        val written = Regex("""(?:\bText\(\s*|\b(?:text|title|label|value|contentDescription) = |\bTier\(\d, |\bDetailRow\(\s*|\?: )"([A-Za-z]{2}[^"]*)"""")
        assertEquals(emptyList(), written.findAll(page).map { it.groupValues[1] }.toList())
    }

    /**
     * An iPhone asks Apple's App Attest as an Android phone asks Play Integrity, and level 2 names both in every language.
     * Level 5 checks that the audit trail is intact, not that there is one.
     */
    @Test
    fun theExplanationsSayWhatIsChecked() {
        val bundles = java.io.File("src/desktopMain/resources/localization").listFiles { f -> f.extension == "json" && f.name != "manifest.json" }.orEmpty()
        assertTrue(bundles.size >= 29, "${bundles.size} bundles")
        for (bundle in bundles) {
            fun said(key: String) = Regex(""""$key": "([^"]*)"""").find(bundle.readText())?.groupValues?.get(1).orEmpty()
            val how = said("trust_l2_how")
            assertTrue("Play Integrity" in how && "App Attest" in how, "${bundle.name}: $how")
            if (bundle.name == "en.json") assertTrue("audit trail is intact" in said("trust_l5_what"), said("trust_l5_what"))
        }
    }

    /** Copy is off while the answer has no log, and says why beside it. */
    @Test
    fun aCopyWithNothingToCopySaysWhy() {
        assistant = assistant310()
        page(ClientMode.AGENT) {
            assertEquals("mobile.trust_not_reported", tag("btn_copy_diagnostics__reason"))
            assertFalse(TestAutomation.triggerClick("btn_copy_diagnostics"))
        }
        assistant = assistant310(extra = ""","diagnostic_info":"null"""")
        page(ClientMode.AGENT) { assertEquals("mobile.trust_not_reported", tag("btn_copy_diagnostics__reason"), "the word null is no log") }
        assistant = assistant310(extra = ""","diagnostic_info":"=== log ==="""")
        page(ClientMode.AGENT) { until ->
            assertFalse("btn_copy_diagnostics__reason" in registered)
            assertTrue(until { TestAutomation.triggerClick("btn_copy_diagnostics") })
        }
    }

    /** Opened, every level says what it checks, under a tag that is the same in every language. */
    @Test
    fun everyLevelOpensAndExplainsItself() {
        assistant = assistant310(module = true, extra = ""","module_integrity_summary":{"total_manifest":900,"verified":899,"failed":1,"cross_validated":2},
            "mobile_excluded_count":3,"mobile_excluded_list":["a"],"registry_mismatch_files":{"x.py":"h"},"disk_agent_mismatch":{"y.py":"h"}""")
        page(ClientMode.AGENT) { until ->
            for (level in 1..5) {
                assertTrue(until { TestAutomation.triggerClick("item_tier_$level") })
                assertTrue(until { "btn_trust_explain.$level" in registered }, "level $level: ${registered.keys}")
                if (level == 4) {
                    assertEquals("mobile.trust_files_match_all", tag("btn_trust_file_section.match_all"))
                    assertEquals("mobile.trust_files_not_here", tag("btn_trust_file_section.not_here"))
                }
            }
        }
    }
}
