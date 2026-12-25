package ai.ciris.mobile.shared

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.FakeSessionNode
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.PortMapping
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.shell.DestinationPage
import ai.ciris.mobile.shared.ui.shell.DirectConnect
import ai.ciris.mobile.shared.ui.shell.DirectConnectResult
import ai.ciris.mobile.shared.ui.shell.DirectConnectSection
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.use
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The router switch on This device (CSD-150, CIRISClient#369): the node's own bodies (CIRISServer `src/self_network.rs`)
 * through the real client, and what the section draws of each.
 */
class DirectConnectTest {
    private val path = "/v1/self/network/port-mapping"
    private val counts = """"reachability":null,"cgnat_detected":false,"ports":2,"held":0,"pending":0,"failed":0,"no_gateway":0,"remove_failed":0"""
    private fun body(setting: String, applies: String = "now", status: String? = "off", enabled: Boolean = setting == "true") =
        """{"setting":$setting,"asked":${setting != "null"},"applies":"$applies","running":""" +
            (status?.let { """{"enabled":$enabled,"status":"$it",$counts}""" } ?: "null") + "}"
    private fun answer(body: String) = Json { ignoreUnknownKeys = true }.decodeFromString(PortMapping.serializer(), body)

    /** A node that answers the read with [get] and a press with [put]; every request is kept in `answered`. */
    private fun TestScope.node(get: () -> FakeSessionNode.Reply, put: () -> FakeSessionNode.Reply = { error("nobody pressed") }) =
        FakeSessionNode(StandardTestDispatcher(testScheduler)) { hit -> if (hit.path != path) null else if (hit.method == "PUT") put() else get() }

    private fun held(node: FakeSessionNode): DirectConnect {
        val client = CIRISApiClient(node.url, "owner", node.engine)
        return DirectConnect({ client.getPortMapping(node.url) }, { client.putPortMapping(it, node.url) })
    }

    private fun ok(body: String) = FakeSessionNode.Reply(200, body)

    // ── what the read answers ────────────────────────────────────────────────────────────────────────────────

    // csd-case: CSD-150 setting.kind=not_served
    // csd-case: CSD-150 setting.kind=refused
    @Test
    fun noRouteAndNotTheOwnerDrawNothing() = runTest {
        for (reply in listOf(
            FakeSessionNode.Reply(404, ""),
            FakeSessionNode.Reply(403, """{"error":"auth.owner_gate.not_owner","reason_id":"auth.owner_gate.not_owner","detail":"x"}"""),
            FakeSessionNode.Reply(503, """{"error":"auth.owner_gate.store_unavailable","reason_id":"auth.owner_gate.store_unavailable","detail":"x"}"""),
        )) {
            val h = held(node({ reply }))
            h.load()
            assertNull(h.state.value.answer, "status ${reply.status}")
            assertFalse(h.asking(), "and it is not asked again by itself")
        }
        assertEquals(emptySet(), drawn { throw NodeRefusal(null, null, 404) })
    }

    // csd-case: CSD-150 setting=failed
    @Test
    fun noAnswerDrawsNothingAndNeverTakesAwayWhatWasAnswered() = runTest {
        var up = false
        val h = DirectConnect({ if (up) answer(body("true", status = "pending")) else throw IllegalStateException("timeout") }, { error("nobody pressed") })
        h.load()
        assertNull(h.state.value.answer)
        up = true; h.load()
        up = false; h.load()
        assertTrue(h.state.value.answer!!.on, "a later read with no answer changes nothing")
    }

    // csd-case: CSD-150 setting=ok
    // csd-case: CSD-150 setting.kind=served
    @Test
    fun neverAskedIsOffAndReadingWritesNothing() = runTest {
        val node = node({ ok(body("null", status = null)) })
        val h = held(node)
        h.load()
        val p = assertNotNull(h.state.value.answer)
        assertFalse(p.on)
        assertNull(DirectConnect.statusKey(p))
        assertEquals(listOf("GET"), node.hits(path).map { it.hit.method }, "nothing turns it on but a press")
        assertEquals(setOf("txt_direct_connect_what", "btn_direct_connect_turn_on"), drawn { p }, "what it opens stands above the switch before the first press")
    }

    // csd-case: CSD-150 setting.router=opened
    // csd-case: CSD-150 setting.router=asking
    // csd-case: CSD-150 setting.router=no_answer
    // csd-case: CSD-150 setting.router=refused
    // csd-case: CSD-150 setting.router=shared_address
    // csd-case: CSD-150 setting.router=still_open
    @Test
    fun eachWordOfTheRouterIsItsSentenceOrNone() {
        val said = mapOf(
            "mapped" to "opened", "pending" to "asking", "renewing" to "asking", "no_gateway" to "no_answer", "failed" to "router_refused",
            "cgnat" to "shared_address", "remove_failed" to "still_open", "off" to null, "removed" to null, "half_open" to null,
        )
        for ((word, key) in said) {
            val on = word !in setOf("off", "removed", "remove_failed")
            val p = answer(body(on.toString(), status = word))
            assertEquals(key?.let { "mobile.direct_connect_$it" }, DirectConnect.statusKey(p), word)
            assertEquals(key != null, "txt_direct_connect_router" in drawn { p }, word)
        }
        assertNull(DirectConnect.statusKey(answer(body("false", status = null))), "no running mesh")
        assertNull(DirectConnect.statusKey(answer("""{"setting":true,"applies":"now","running":"mapped"}""")), "a shape this app does not know")
    }

    @Test
    fun aChangeThatWaitsForTheNextStartSaysSoAndNotTheOldWord() {
        val waiting = answer(body("true", applies = "next_boot", status = "off", enabled = false))
        assertEquals(setOf("txt_direct_connect_what", "btn_direct_connect_turn_off", "txt_direct_connect_next_start"), drawn { waiting })
        val offWaiting = answer(body("false", applies = "next_boot", status = "mapped", enabled = true))
        assertEquals(setOf("txt_direct_connect_what", "btn_direct_connect_turn_on", "txt_direct_connect_next_start"), drawn { offWaiting })
        assertFalse("txt_direct_connect_next_start" in drawn { answer(body("true", status = "mapped")) }, "nothing for `now`")
    }

    // ── what 0.7.7 adds: `ask`, `enabled`, `offered` ─────────────────────────────────────────────────────────

    // csd-case: CSD-150 setting.kind=not_offered
    @Test
    fun theSwitchIsWhatHoldsAndNothingIsDrawnWhereItIsNotOffered() = runTest {
        fun new(m: String) = answer("""{"setting":true,"asked":true,"applies":"now","running":null,$m}""")
        assertFalse(new(""""enabled":false,"offered":true""").on, "`enabled` is what holds, whatever was stored")
        assertTrue(new(""""offered":true""").on, "without it, the stored answer")
        for ((p, iPhone, shown) in listOf(
            Triple(new(""""offered":false"""), false, false),
            Triple(new(""""offered":true"""), true, true),
            Triple(answer(body("true", status = "mapped")), false, true),
            Triple(answer(body("true", status = "mapped")), true, false),
        )) {
            val h = DirectConnect({ p }, { error("nobody pressed") }, iPhone = iPhone)
            h.load()
            assertEquals(shown, h.state.value.answer != null, "offered=${p.offered} iPhone=$iPhone")
        }
    }

    @Test
    fun theQuestionIsPutOnlyWhenTheNodeSaysSoAndNotNowIsStoredAndNotAskedAgain() = runTest {
        val stored = mutableListOf<Boolean>()
        // The worst a node may do: it goes on saying `ask` after the answer.
        val h = DirectConnect({ PortMapping(ask = true, enabled = false, offered = true) }, { stored += it; PortMapping(setting = it, ask = true, enabled = it, offered = true) })
        h.load()
        assertTrue(h.asks)
        h.set(false)
        assertEquals(listOf(false), stored)
        assertFalse(h.asks)
        h.load()
        assertFalse(h.asks, "answered here: not put again")
        for (p in listOf(PortMapping(ask = false), PortMapping(), PortMapping(ask = true, offered = false))) {
            val quiet = DirectConnect({ p }, { error("nobody pressed") }, iPhone = false)
            quiet.load()
            assertFalse(quiet.asks, "$p")
        }
    }

    @Test
    fun thePageAsksAgainOnlyWhileTheRouterIsBeingAsked() = runTest {
        for ((b, again) in listOf(
            body("true", status = "pending") to true, body("true", status = "renewing") to true,
            body("true", status = "mapped") to false, body("true", status = "no_gateway") to false, body("null", status = null) to false,
            body("false", applies = "next_boot", status = "pending", enabled = true) to false,
        )) {
            val h = held(node({ ok(b) }))
            h.load()
            assertEquals(again, h.asking(), b)
        }
    }

    // ── a press ──────────────────────────────────────────────────────────────────────────────────────────────

    // csd-case: CSD-150 turn_on=done
    // csd-case: CSD-150 turn_off=done
    @Test
    fun theSwitchMovesWhenTheNodeAnswersAndNotBefore() = runTest {
        val gate = CompletableDeferred<PortMapping>()
        val h = DirectConnect({ answer(body("null", status = null)) }, { gate.await() })
        h.load()
        val press = launch { h.set(true) }
        runCurrent()
        assertTrue(h.state.value.saving)
        assertFalse(h.state.value.answer!!.on, "never ahead of the node")
        gate.complete(answer(body("true", applies = "next_boot", status = "off", enabled = false)))
        press.join()
        assertTrue(h.state.value.answer!!.on)
        assertFalse(h.state.value.saving)

        val node = node({ ok(body("true", status = "mapped")) }, { ok(body("false", applies = "next_boot", status = "mapped", enabled = true)) })
        val real = held(node)
        real.load(); real.set(false)
        assertFalse(real.state.value.answer!!.on)
        assertEquals("""{"enabled":false}""", node.hits(path).last().hit.body)
        assertEquals(2, node.hits(path).size, "the answer to the press is the read's own body: nothing more is asked")
    }

    // csd-case: CSD-150 turn_on=refused
    // csd-case: CSD-150 turn_off=refused
    // csd-case: CSD-150 write_result=refused
    @Test
    fun aRefusedPressLeavesTheSwitchAndSaysWhy() = runTest {
        for ((setting, press) in listOf("false" to true, "true" to false)) {
            val h = held(node({ ok(body(setting)) }, { FakeSessionNode.Reply(503, """{"error":"config.write_failed","reason_id":"config.write_failed","detail":"x"}""") }))
            h.load(); h.set(press)
            assertEquals(!press, h.state.value.answer!!.on, "the switch is where it was")
            assertEquals(DirectConnectResult.Refused("config.write_failed"), h.state.value.result)
            assertFalse(h.state.value.saving)
        }
        assertEquals("config.write_failed", DirectConnect.refusalKey("config.write_failed"))
        assertEquals("config.not_owner", DirectConnect.refusalKey("auth.owner_gate.not_owner"), "the setting's own sentence, not the gate's")
        assertEquals("config.delegation_denied", DirectConnect.refusalKey("delegation_denied"))
        assertEquals("config.write_failed", DirectConnect.refusalKey("config.something_new"))
    }

    // csd-case: CSD-150 turn_on=failed
    // csd-case: CSD-150 turn_off=failed
    // csd-case: CSD-150 write_result=not_known
    @Test
    fun aPressWithNoAnswerReadsTheSettingAgain() = runTest {
        for (landed in listOf(true, false)) for (press in listOf(true, false)) {
            var stored = !press
            val h = DirectConnect({ answer(body(stored.toString())) }, { if (landed) stored = it; throw IllegalStateException("timeout") })
            h.load(); h.set(press)
            assertEquals(if (landed) press else !press, h.state.value.answer!!.on, "what the node holds now")
            assertEquals(DirectConnectResult.NotKnown, h.state.value.result)
        }
    }

    @Test
    fun aReadFromBeforeAPressDoesNotUndoIt() = runTest {
        val slow = CompletableDeferred<PortMapping>()
        var first = true
        val h = DirectConnect({ if (first) answer(body("false")).also { first = false } else slow.await() }, { answer(body("true", applies = "next_boot", enabled = false)) })
        h.load()
        launch { h.load() }
        runCurrent()
        h.set(true)
        slow.complete(answer(body("false")))
        advanceUntilIdle()
        assertTrue(h.state.value.answer!!.on)
    }

    // ── where it is, and where it is not ─────────────────────────────────────────────────────────────────────

    @Test
    fun itIsOnThisDevicesPageAndOnNoOtherEntry() {
        val p = answer(body("null", status = null))
        fun page(entry: ShellEntry) = tags {
            DestinationPage(entry.destination, entry, hasAgent = true, onOpen = {}, deviceSetting = { DirectConnectSection("k", { p }, { p }) })
        }
        assertTrue("btn_direct_connect_turn_on" in page(ShellEntry.MORE_DEVICE))
        for (e in ShellEntry.entries.filter { it != ShellEntry.MORE_DEVICE }) assertFalse(page(e).any { "direct_connect" in it }, e.name)
    }

    @Test
    fun setupAsksOnceAfterApplyAndNoOtherScreenNamesIt() {
        val src = listOf("src", "shared/src", "client/shared/src").map(::File).first { File(it, "commonMain/kotlin").isDirectory }
        // "Takes effect the next time CIRIS starts." was written for this setting and says so of any other (PrivateStep.kt).
        val names = Regex("direct_connect(?!_next_start)|DirectConnect|PortMapping|port-mapping")
        val files = src.listFiles()!!.filter { it.name.endsWith("Main") }.flatMap { it.walkTopDown().filter { f -> f.extension == "kt" } }
        assertTrue(files.size > 100, "read ${files.size} files")
        assertEquals(
            setOf("DirectConnect.kt", "PortMapping.kt", "CIRISApiClient.kt", "CIRISApp.kt", "SetupScreen.kt", "SetupFrame.kt", "SetupWizard.kt", "RouterStep.kt"),
            files.filter { names.containsMatchIn(it.readText()) }.map { it.name }.toSet(),
            "the switch is on This device, the question is setup's last, and no step before it speaks of either",
        )
        val app = files.first { it.name == "CIRISApp.kt" }.readText()
        assertEquals(1, Regex("DirectConnectSection\\(").findAll(app).count())
        assertTrue(app.lastIndexOf("deviceSetting = {", app.indexOf("DirectConnectSection(")) > app.indexOf("is Screen.MorePage -> {"), "on More's page")
    }

    @Test
    fun noSentenceCarriesAnAddressOrANumber() {
        val en = Json.parseToJsonElement(javaClass.getResource("/localization/en.json")!!.readText()).jsonObject["mobile"]!!.jsonObject
        val ours = en.filterKeys { it.startsWith("direct_connect_") }.mapValues { it.value.jsonPrimitive.content }
        assertEquals(11, ours.size)
        for ((k, v) in ours) assertFalse(Regex("[0-9{]|listener", RegexOption.IGNORE_CASE).containsMatchIn(v), "$k: $v")
    }

    private fun drawn(read: suspend () -> PortMapping): Set<String> = tags { DirectConnectSection("k", read, { error("nobody pressed") }) }

    private fun tags(content: @androidx.compose.runtime.Composable () -> Unit): Set<String> {
        val got = mutableSetOf<String>()
        TestAutomation.configure(
            onRegister = { tag, _, _, _, _, _ -> got += tag }, onUnregister = { got.remove(it) },
            onSetScreen = {}, onClear = { got.clear() }, isEnabled = { true },
        )
        try {
            ImageComposeScene(width = 1200, height = 2400) { content() }.use { s -> repeat(4) { s.render().close() }; return got.toSet() }
        } finally {
            TestAutomation.configure(onRegister = { _, _, _, _, _, _ -> }, onUnregister = {}, onSetScreen = {}, onClear = {}, isEnabled = { false })
        }
    }
}
