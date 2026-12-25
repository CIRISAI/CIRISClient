package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.AgentRateGovernor
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.capability.AgentRecord
import ai.ciris.mobile.shared.models.capability.AgentStatus
import ai.ciris.mobile.shared.models.capability.Capability
import ai.ciris.mobile.shared.models.capability.LookupResult
import ai.ciris.mobile.shared.models.capability.NodeCapabilities
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import androidx.compose.runtime.mutableStateOf
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * **Verify a build, drawn and pressed** (CSD-087). What the device said before is no answer to the question that is out,
 * a check belongs to the hash it was sent for, and a no is said as what it is.
 */
class VerifyAgentDrawnTest {
    private val serves = NodeCapabilities(setOf(Capability.REGISTRY_LOOKUP))
    private fun text(tag: String) = FirstRunKit.registered[tag]?.text
    private fun has(tag: String) = tag in FirstRunKit.registered
    private fun words(key: String) = FirstRunKit.english.getString("mobile.$key").also { assertNotEquals("mobile.$key", it, "no such sentence") }

    @BeforeTest fun arm() = FirstRunKit.arm()

    @AfterTest fun disarm() {
        FirstRunKit.disarm()
        server?.stop(0)
        // One 429 and the app holds back what it asks of any server on this computer, in later tests too.
        runBlocking { AgentRateGovernor.resetForTests() }
    }

    private fun FirstRunKit.Scene.until(what: String, holds: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000L
        while (!holds()) {
            assertTrue(System.nanoTime() < end, "$what; drawn: ${FirstRunKit.registered.mapValues { it.value.text }}")
            frames(1)
            Thread.sleep(10)
        }
    }

    /** One press, once the control takes one: what turns it on again can be drawn a frame before it is on. */
    private fun FirstRunKit.Scene.press(tag: String) = until("$tag takes no press") { TestAutomation.triggerClick(tag) }

    // csd-case: CSD-087 caps=failed
    @Test
    fun whileTheDeviceIsAskedNothingFromBeforeIsDrawn() {
        val caps = mutableStateOf(NodeCapabilities.UNREACHABLE)
        val asking = mutableStateOf(true)
        FirstRunKit.Scene(420, 900, 1f) {
            FirstRunKit.Themed {
                VerifyAgentScreen(capabilities = caps.value, asking = asking.value, nodeUrl = "n", onLookup = { LookupResult.NotFound }, onRetryProbe = {}, onBack = {})
            }
        }.use { scene ->
            scene.frames(3)
            // The app's probe starts as "unreachable": before any answer that is not what this device said.
            assertEquals("loading", text("state_verify_declared"))
            assertFalse(has("card_verify_capability"), "a notice about an answer nobody gave")
            assertFalse(has("btn_verify_retry_probe"), "asked again while it is being asked")

            asking.value = false
            scene.until("the answer isn't drawn") { text("state_verify_declared") == "error" }
            assertTrue(has("card_verify_capability") && has("btn_verify_retry_probe"))
            assertEquals(words("verify_unreachable_body"), text("state_verify_declared__error"))

            // Asked again: the answer from before goes, whatever it was.
            for (before in listOf(NodeCapabilities.UNDETERMINED, NodeCapabilities(emptySet()), serves)) {
                caps.value = before
                scene.until("no answer drawn") { text("state_verify_declared") != "error" }
                asking.value = true
                scene.until("the last answer stayed while the device is asked again") { text("state_verify_declared") == "loading" }
                assertFalse(has("card_verify_capability") || has("input_verify_hash"))
                asking.value = false
                caps.value = NodeCapabilities.UNREACHABLE
                scene.until("no answer drawn") { text("state_verify_declared") == "error" }
            }
        }
    }

    @Test
    fun aCheckBelongsToTheHashItWasSentFor() {
        val asked = mutableListOf<Pair<String, CompletableDeferred<LookupResult>>>()
        FirstRunKit.Scene(420, 900, 1f) {
            FirstRunKit.Themed {
                VerifyAgentScreen(
                    capabilities = serves, nodeUrl = "n", onBack = {},
                    onLookup = { hash -> CompletableDeferred<LookupResult>().also { asked += hash to it }.await() },
                )
            }
        }.use { scene ->
            scene.frames(3)
            assertEquals("idle", text("state_verify_lookup"))
            assertFalse(TestAutomation.triggerClick("btn_verify_submit"), "Check without a hash")
            scene.until("Check is off without a word") { has("btn_verify_submit__reason") }
            assertEquals("Enter a build hash first.", text("btn_verify_submit__reason"))

            TestAutomation.requestTextInput("input_verify_hash", "aaaa", clearFirst = true)
            scene.until("the reason stayed beside a Check that is on") { text("input_verify_hash") == "aaaa" && !has("btn_verify_submit__reason") }
            scene.press("btn_verify_submit")
            scene.until("the check isn't out") { asked.size == 1 && text("state_verify_lookup") == "loading" }
            assertFalse(TestAutomation.triggerClick("btn_verify_submit"), "one check at a time")
            scene.until("off while a check is out, and no word") { has("btn_verify_submit__reason") }
            assertEquals("Checking...", text("btn_verify_submit__reason"))

            asked[0].second.complete(LookupResult.NotFound)
            scene.until("the answer isn't drawn") { text("state_verify_lookup") == "empty" }
            assertTrue(has("card_verify_result"))

            // The same hash again: the last answer goes at the press, not when the next one lands.
            scene.press("btn_verify_submit")
            scene.until("the last answer stayed under a new check") { asked.size == 2 && text("state_verify_lookup") == "loading" && !has("card_verify_result") }

            // Edited while that check is out: it is let go, and Check is there for the new hash at once.
            TestAutomation.requestTextInput("input_verify_hash", "bbbb", clearFirst = true)
            scene.until("the old check holds Check") { text("input_verify_hash") == "bbbb" && text("state_verify_lookup") == "idle" }
            scene.press("btn_verify_submit")
            scene.until("the new hash isn't asked") { asked.size == 3 }
            assertEquals(listOf("aaaa", "aaaa", "bbbb"), asked.map { it.first })
            asked[1].second.complete(LookupResult.Found(AgentRecord("aaaa", status = AgentStatus.REGISTERED, rawStatus = "REGISTERED")))
            scene.frames(5)
            assertEquals("loading", text("state_verify_lookup"), "the old check's answer under the new hash")
            asked[2].second.complete(LookupResult.NotFound)
            scene.until("the new answer isn't drawn") { text("state_verify_lookup") == "empty" }
        }
    }

    // ── what the device answers ──

    private var server: HttpServer? = null

    private fun lookup(status: Int, body: String): LookupResult {
        server?.stop(0)
        val node = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/v1/registry/lookup") { exchange ->
                val bytes = body.toByteArray()
                exchange.sendResponseHeaders(status, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            start()
        }
        server = node
        val url = "http://127.0.0.1:${node.address.port}"
        return runBlocking { CIRISApiClient(url, null).lookupAgentHash("9f2c", url) }
    }

    /** What the card says for [result]: its state word, and the sentence beside it. */
    private fun drawn(result: LookupResult): Pair<String?, String?> {
        var word: String? = null
        var said: String? = null
        FirstRunKit.Scene(420, 900, 1f) {
            FirstRunKit.Themed { VerifyAgentScreen(capabilities = serves, nodeUrl = "n", onLookup = { result }, onBack = {}) }
        }.use { scene ->
            scene.frames(3)
            TestAutomation.requestTextInput("input_verify_hash", "9f2c", clearFirst = true)
            scene.until("nothing typed") { text("input_verify_hash") == "9f2c" }
            scene.press("btn_verify_submit")
            scene.until("no answer drawn") { has("card_verify_result") }
            word = text("state_verify_lookup")
            said = text("state_verify_lookup__$word")
        }
        return word to said
    }

    /** A device without the registry says that it can't check builds, and names no other: no released server can either. */
    @Test
    fun aDeviceThatCannotCheckBuildsNamesNoOther() {
        FirstRunKit.Scene(420, 900, 1f) {
            FirstRunKit.Themed { VerifyAgentScreen(capabilities = NodeCapabilities(emptySet()), nodeUrl = "n", onLookup = { LookupResult.NotFound }, onBack = {}) }
        }.use { scene ->
            scene.frames(3)
            assertEquals("not_on_this_node", text("state_verify_declared"))
            assertEquals(words("verify_absent_cannot"), text("state_verify_declared__not_on_this_node"))
            assertFalse("other" in words("verify_absent_cannot"), words("verify_absent_cannot"))
        }
    }

    /** A device too old to say what it can do says that, and promises nothing of a newer one: in every language it is one sentence. */
    // csd-case: CSD-087 caps=ok
    @Test
    fun aDeviceTooOldToSayPromisesNoNewerOne() {
        FirstRunKit.Scene(420, 900, 1f) {
            FirstRunKit.Themed { VerifyAgentScreen(capabilities = NodeCapabilities.UNDECLARED, nodeUrl = "n", onLookup = { LookupResult.NotFound }, onBack = {}) }
        }.use { scene ->
            scene.frames(3)
            assertEquals("not_on_this_node", text("state_verify_declared"))
            assertEquals(words("verify_undeclared_body"), text("state_verify_declared__not_on_this_node"))
        }
        val bundles = File("src/desktopMain/resources/localization").listFiles { f -> f.extension == "json" && f.name != "manifest.json" }.orEmpty()
        assertTrue(bundles.size >= 29, "${bundles.size} bundles")
        for (bundle in bundles) {
            val said = Regex(""""verify_undeclared_body": "([^"]*)"""").find(bundle.readText())?.groupValues?.get(1).orEmpty()
            assertTrue(said.isNotBlank() && said.count { it in ".。।။።۔" } <= 1, "${bundle.name}: $said")
        }
    }

    // csd-case: CSD-087 lookup.answer=not_served
    @Test
    fun aRouteTheDeviceDoesNotServeIsSaidAsThat() {
        val answer = lookup(404, """{"detail":"no such route on this node or its brain"}""")
        assertEquals(LookupResult.NotServed, answer)
        assertEquals("not_on_this_node" to words("verify_absent_cannot"), drawn(answer))
    }

    // csd-case: CSD-087 lookup.answer=limited
    @Test
    fun theRateLimitersNoIsARefusal() {
        val answer = lookup(429, """{"detail":"Rate limit exceeded","error":"rate_limit_exceeded","retry_after":7,"message":"slow down"}""")
        assertEquals(LookupResult.TooManyRequests, answer)
        assertEquals("refused" to words("state_too_many_requests"), drawn(answer))
    }

    // csd-case: CSD-087 lookup=failed
    @Test
    fun onlyNoAnswerIsACheckThatCouldNotBeMade() {
        val broke = assertIs<LookupResult.Unavailable>(lookup(502, """{"detail":"bad gateway"}"""))
        assertFalse(broke.answered)
        assertEquals("error" to words("verify_unavailable_body"), drawn(broke))
        val other = assertIs<LookupResult.Unavailable>(lookup(200, """{"found":true,"agent_hash":"ffff","status":"AGENT_STATUS_REGISTERED"}"""))
        assertTrue(other.answered, "an answer about another build is an answer, and says nothing about this one")
        assertEquals("error" to words("verify_unreadable_body"), drawn(other))
        assertIs<LookupResult.Found>(lookup(200, """{"found":true,"agent_hash":"9F2C","status":"AGENT_STATUS_REVOKED","registered_at":"2026-12-01"}"""))
        assertEquals(LookupResult.NotFound, lookup(200, """{"found":false}"""))
    }

    /** No word of the client's or the server's English on the page: the reasons are for the log. */
    @Test
    fun theScreenDrawsNoReasonOfItsOwnMaking() {
        val screen = File("src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/VerifyAgentScreen.kt").readText()
        assertFalse("result.reason" in screen)
        assertFalse(Regex("""Text\("[A-Za-z]""").containsMatchIn(screen), "a word that isn't from the bundle")
    }

    /** The page is told whenever the question goes out, the first time and every time after, and when its answer is in. */
    @Test
    fun theAppSaysThatItIsAsking() {
        val app = File("src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt").readText()
        assertTrue("asking = capabilitiesAsked," in app.substringAfter("VerifyAgentScreen(").substringBefore("onBack ="), "the page isn't told")
        assertTrue("var capabilitiesAsked by remember(effectiveNodeUrl) { mutableStateOf(true) }" in app, "nothing is answered yet when the app starts")
        val asks = Regex("""(capabilitiesAsked = true\s*)?apiClient\.getNodeCapabilities\(effectiveNodeUrl\)""").findAll(app).toList()
        assertTrue(asks.isNotEmpty() && asks.all { it.groupValues[1].isNotEmpty() }, "asked without a word: ${asks.map { it.value }}")
        assertTrue(Regex("""nodeCapabilities = ai\.ciris\.mobile\.shared\.api\.knownAfter\(caps, nodeCapabilities\)\s*capabilitiesAsked = false""").containsMatchIn(app), "an answer came and it is still said to be asked")
    }

    /** Every way back leads to the screen that opened this one: the page's Back, the shell's and the system's. */
    @Test
    fun backLeadsToTheScreenThatOpenedIt() {
        val app = File("src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt").readText()
        for (from in listOf("OwnedAgents", "ManageNodes")) {
            assertTrue(Regex("""verifyAgentReturnScreen = Screen\.$from\s*currentScreen = Screen\.VerifyAgent""").containsMatchIn(app), from)
        }
        assertEquals(2, Regex("""currentScreen = Screen\.VerifyAgent\b""").findAll(app).count(), "a new way in has to say where it is")
        assertTrue("onBack = { currentScreen = verifyAgentReturnScreen }" in app)
        assertEquals(2, Regex("""Screen\.VerifyAgent -> verifyAgentReturnScreen""").findAll(app).count(), "the shell's back and the system's")
    }
}
