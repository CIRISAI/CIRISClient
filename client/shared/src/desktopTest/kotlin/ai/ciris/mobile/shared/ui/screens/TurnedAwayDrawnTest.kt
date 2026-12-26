package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.Declares
import ai.ciris.mobile.shared.api.DeviceAt
import ai.ciris.mobile.shared.api.NodeReprobe
import ai.ciris.mobile.shared.api.knownAfter
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.models.capability.NodeCapabilities
import ai.ciris.mobile.shared.platform.NodeRoutes
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.viewmodels.DevicePagesWire
import ai.ciris.mobile.shared.viewmodels.NodeSwitcherViewModel
import ai.ciris.mobile.shared.viewmodels.SUPPORTED_LANGUAGES
import ai.ciris.mobile.shared.viewmodels.ServerConnectionViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.File
import java.nio.file.Files
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **A device that is too old closes the app, and every way out of there leads somewhere** (CSD-080, CSD-084): the page that
 * turns away, the connection page behind its button and the app behind both, over real sockets and with this device's own
 * storage. CIRISApp can't be drawn here: [app] does in small what it does with [turnedAway], and the last test reads there
 * that it does so.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TurnedAwayDrawnTest {
    /** This device's CIRIS, and two others. */
    private val here = DevicePagesWire()
    private val cabin = DevicePagesWire()
    private val barn = DevicePagesWire()

    /** An address the app takes for another device's. */
    private val DevicePagesWire.elsewhere get() = url.replace("127.0.0.1", "127.1")

    private val made = mutableListOf<ViewModel>()
    private val home = Files.createTempDirectory("turned-away-").toFile()
    private val kept: Preferences = Preferences.userRoot().node("ai.ciris.test.turnedaway")
    private val storage = SecureStorage(home, home) { kept }
    private val savedWords = LocalizationHelper.getManager()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(PageThread)
        LocalizationHelper.setManager(FirstRunKit.english)
        NodeRoutes.nodePort = here.url.substringAfterLast(':').toInt() // where Disconnect goes: this device's own CIRIS
        for (device in listOf(here, cabin, barn)) {
            device.answers[HEALTH] = 200 to """{"data":{"status":"ok"}}"""
            device.answers[Declares.ROUTE] = 200 to Declares.TODAY
        }
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(made)
        listOf(here, cabin, barn).forEach { it.close() }
        NodeRoutes.nodePort = NodeRoutes.NODE_READ_PORT
        kept.removeNode()
        home.deleteRecursively()
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    /** One start of the app. The device in use is [inUse] until the person leaves it. */
    private inner class Started(val client: CIRISApiClient, inUse: String) {
        val nodes = NodeSwitcherViewModel(client).also { made += it }
        val connection = ServerConnectionViewModel(client, null, storage).also { made += it; it.roundMs = 50; it.settleMs = 0 }
        var again by mutableStateOf(0)
        val page = DevicePageOnScreen(width = 420, height = 900) { app(this, inUse) }
    }

    @Composable
    private fun app(start: Started, first: String) {
        var switched by remember { mutableStateOf(false) }
        val inUse = start.nodes.activeProfile?.baseUrl?.takeIf { switched } ?: first
        var caps by remember(inUse) { mutableStateOf(NodeCapabilities.UNREACHABLE) }
        LaunchedEffect(inUse, start.again) {
            NodeReprobe.untilAnswered<NodeCapabilities>({ !it.unreachable }, { caps = knownAfter(it, caps) }) { start.client.getNodeCapabilities(inUse) }
        }
        if (turnedAway(
                client = start.client,
                inUse = DeviceAt(inUse, caps),
                gate = NodeRoutes.gate(assistantInstalled = false, caps),
                again = start.again,
                nodes = start.nodes,
                connection = start.connection,
                deviceVersion = null,
                onLeft = { left -> if (left) switched = true; start.again++ },
            )
        ) return
        Text(inUse, Modifier.testable(APP, inUse))
    }

    private fun start(client: CIRISApiClient = here.client(), inUse: String = here.url, read: Started.() -> Unit) {
        val started = Started(client, inUse)
        started.page.use { started.read() }
    }

    private fun said(key: String, vararg params: Pair<String, String>) = FirstRunKit.english.getString(key, params.toMap())
    private fun keptAddress() = runBlocking { storage.get(KEPT).getOrThrow() }
    private fun keep(address: String) = runBlocking { storage.save(KEPT, address).getOrThrow() }

    /** What must not happen has no sign to wait for: half a second of the app, and what was asked is answered. */
    private fun Started.later() = repeat(10) { page.frames(); Thread.sleep(50) }

    // ── an address the version before kept ──

    /** Unencrypted over the internet: nothing is sent there, it is said once, and the address stays kept (CIRISClient#746). */
    @Test
    fun aKeptAddressThatIsNotEncryptedIsNotAskedAndIsSaidOnce() {
        val far = "http://192.0.2.7:4243"
        keep(far)
        val client = here.client()
        start(client) {
            page.await("it is said") { PAGE in page }
            assertEquals(said("mobile.address_not_encrypted", "address" to far, "example" to "http://192.168.1.20:4243"), page[SENTENCE])
            assertEquals(here.url, client.baseUrl, "the app stays with this device")
            page.press(BUTTON)
            page.await("the connection page says it too") { page["txt_server_error"] == said("mobile.address_not_encrypted", "address" to far, "example" to "http://192.168.1.20:4243") }
            page.press("btn_server_back")
            page.await("the app") { page[APP] == here.url }
        }
        assertEquals(far, keptAddress())
        start {
            page.await("the app") { page[APP] == here.url }
            later()
            assertFalse(PAGE in page, "said once")
        }
    }

    @Test
    fun aKeptAddressWhoseCirisIsTooOldIsSaidAndCanBeLeftForGood() {
        cabin.answers[Declares.ROUTE] = 200 to Declares.OLD
        keep(cabin.elsewhere)
        start {
            page.await("it is turned away") { PAGE in page }
            assertFalse(APP in page, "nothing else is drawn")
            assertEquals(said("mobile.device_too_old_for_app", "name" to cabin.elsewhere), page[SENTENCE], "it is that device, not this one")

            page.press(BUTTON)
            page.await("the connection page, on that address") { page["txt_server_url"] == cabin.elsewhere && page.canPress("btn_disconnect") }
            assertFalse(PAGE in page || APP in page)
            page.press("btn_disconnect")
            page.await("back on this device") { page["state_server_status"] == "populated" && "btn_disconnect" !in page }
            assertFalse(APP in page, "the page stays until the person leaves it")
            page.press("btn_server_back")
            page.await("the app") { page[APP] == here.url }
            later()
            assertFalse(PAGE in page)
        }
        assertEquals("http://localhost:${NodeRoutes.nodePort}", keptAddress(), "this device's own is the one kept")

        val asked = cabin.count(Declares.ROUTE)
        start {
            page.await("the next start opens") { page[APP] == here.url }
            later()
            assertFalse(PAGE in page)
        }
        assertEquals(asked, cabin.count(Declares.ROUTE), "the next start knows nothing of it")
    }

    /** The other way out: another device's address, typed there. One that is too old as well is refused, and nothing changes. */
    @Test
    fun fromThereThePersonConnectsToADeviceOfToday() {
        cabin.answers[Declares.ROUTE] = 200 to Declares.OLD
        barn.answers[Declares.ROUTE] = 200 to Declares.OLD
        keep(cabin.elsewhere)
        start {
            page.await("it is turned away") { PAGE in page }
            page.press(BUTTON)
            page.await("the connection page") { "input_server_url" in page && page["txt_server_url"] == cabin.elsewhere }
            page.type("input_server_url", barn.elsewhere)
            page.await("Connect") { page.canPress("btn_connect") }
            page.press("btn_connect")
            page.await("that one is refused") { page["txt_server_error"] == said("mobile.device_too_old_for_app", "name" to barn.elsewhere) }
            assertEquals(cabin.elsewhere, keptAddress())
            page.press("btn_server_back")
            page.await("still turned away") { page[SENTENCE] == said("mobile.device_too_old_for_app", "name" to cabin.elsewhere) }

            barn.answers[Declares.ROUTE] = 200 to Declares.TODAY
            page.press(BUTTON)
            page.await("the field") { "input_server_url" in page }
            page.type("input_server_url", barn.elsewhere)
            page.await("Connect") { page.canPress("btn_connect") }
            page.press("btn_connect")
            page.await("connected") { page["txt_server_outcome"] == said("mobile.server_connected_to", "address" to barn.elsewhere) }
            assertEquals(barn.elsewhere, keptAddress())
            page.press("btn_server_back")
            page.await("the app") { APP in page }
            assertEquals(here.url, page[APP], "the device in use is this one, as after every Connect by address")
        }
    }

    // ── the device in use ──

    /** The CIRIS on this device is updated here. A way on would lead to an app that still asks it. */
    // csd-case: CSD-080 declared=ok
    @Test
    fun thisDevicesOwnCirisHasNoButton() {
        here.answers[Declares.ROUTE] = 200 to Declares.OLD
        start {
            page.await("it is turned away") { PAGE in page }
            assertEquals(said("mobile.node_too_old_for_app"), page[SENTENCE])
            assertFalse(BUTTON in page || HOME in page || APP in page)
            assertTrue("btn_help_open" in page)

            // Updated, it is let in at the next question; until then a read that fails takes nothing back.
            here.answers[Declares.ROUTE] = 500 to ""
            val asked = here.count(Declares.ROUTE)
            PageThread.run { again++ }
            page.await("asked again") { here.answered(Declares.ROUTE) > asked }
            later()
            assertTrue(PAGE in page)
            here.answers[Declares.ROUTE] = 200 to Declares.TODAY
            PageThread.run { again++ }
            page.await("the app") { page[APP] == here.url }
        }
    }

    /**
     * A second CIRIS on this computer, or a tunnel to another machine: the address is this computer's and the CIRIS isn't the
     * app's own. Kept, it closed the app at every start, with Help and nothing else.
     */
    @Test
    fun anotherPortOfThisComputerLeadsBackToTheAppsOwnCirisForGood() {
        cabin.answers[Declares.ROUTE] = 200 to Declares.OLD
        keep(cabin.url)
        val client = here.client().also { it.updateBaseUrl(cabin.url) }
        start(client, inUse = cabin.url) {
            page.await("it is turned away") { PAGE in page }
            assertEquals(said("mobile.device_too_old_for_app", "name" to cabin.url), page[SENTENCE], "not a word of this device's own CIRIS")
            assertTrue(BUTTON in page, "Server Connection, as for any other device")
            page.press(HOME)
            page.await("the app asks its own CIRIS") { client.baseUrl == "http://localhost:${NodeRoutes.nodePort}" }
            page.await("and keeps that") { keptAddress() == "http://localhost:${NodeRoutes.nodePort}" }
        }
        val asked = cabin.count(Declares.ROUTE)
        start {
            page.await("the next start opens") { page[APP] == here.url }
            later()
            assertFalse(PAGE in page)
        }
        assertEquals(asked, cabin.count(Declares.ROUTE), "the next start knows nothing of it")
    }

    /** What the app asked at another port was another CIRIS's: with its own it begins anew, and it is not asked to from its own. */
    @Test
    fun goingHomeFromAnotherPortBeginsTheAppAnew() {
        for ((from, began) in listOf(cabin.url to 1, here.url to 0)) {
            val at = java.util.concurrent.CopyOnWriteArrayList<String>()
            val connection = ServerConnectionViewModel(here.client().also { it.updateBaseUrl(from) }, null, storage, beginAt = { at += it }).also { made += it }
            assertEquals(began == 1, connection.awayFromOwn(from))
            PageThread.run { connection.disconnect() }
            val end = System.nanoTime() + 10_000_000_000L
            while (connection.state.value.press != null || keptAddress() != "http://localhost:${NodeRoutes.nodePort}") { check(System.nanoTime() < end) { "from $from" }; Thread.sleep(20) }
            assertEquals(List(began) { "http://localhost:${NodeRoutes.nodePort}" }, at.toList(), from)
        }
    }

    /** A device the app was switched to, or the one a phone was started with. Left, it is no longer the one in use. */
    @Test
    fun anotherDeviceInUseIsLeftForTheOneThePersonConnectsTo() {
        cabin.answers[Declares.ROUTE] = 200 to Declares.OLD
        val client = here.client().also { it.updateBaseUrl(cabin.elsewhere) }
        start(client, inUse = cabin.elsewhere) {
            page.await("it is turned away") { PAGE in page }
            // The name comes later than the page: it takes the address's place there.
            PageThread.run { nodes.saveProfile("Cabin", cabin.elsewhere) }
            page.await("by its name") { page[SENTENCE] == said("mobile.device_too_old_for_app", "name" to "Cabin") }

            // The page opened and closed again changes nothing.
            page.press(BUTTON)
            page.await("the connection page") { "btn_server_back" in page }
            page.press("btn_server_back")
            page.await("still turned away") { PAGE in page }

            page.press(BUTTON)
            page.await("the field") { "input_server_url" in page }
            page.type("input_server_url", barn.elsewhere)
            page.await("Connect") { page.canPress("btn_connect") }
            page.press("btn_connect")
            page.await("connected") { page["txt_server_outcome"] == said("mobile.server_connected_to", "address" to barn.elsewhere) }
            page.press("btn_server_back")
            page.await("the app, on that device") { page[APP] == barn.elsewhere }
            assertEquals(barn.elsewhere, nodes.activeProfile?.baseUrl)
            assertEquals(barn.elsewhere, nodes.activeProfile?.name, "no name is made up for it")
            later()
            assertFalse(PAGE in page)
        }
    }

    // ── an answer that comes late, and one that never comes ──

    // csd-case: CSD-080 declared=failed
    @Test
    fun whoIsInIsNotThrownOutByALateAnswerOrByAReadThatFails() {
        val late = here.hold(Declares.ROUTE)
        start {
            page.await("asked") { here.count(Declares.ROUTE) == 1 }
            later()
            assertTrue(APP in page, "not read yet is not too old")
            here.free(Declares.ROUTE)
            late.countDown()
            page.await("answered") { here.answered(Declares.ROUTE) == 1 }
            later()
            assertTrue(APP in page)

            for (failed in listOf(500 to "", 404 to """{"detail":"Not Found"}""", 200 to "<html>")) {
                here.answers[Declares.ROUTE] = failed
                val asked = here.answered(Declares.ROUTE)
                PageThread.run { again++ }
                page.await("asked again") { here.answered(Declares.ROUTE) > asked }
                later()
                assertTrue(APP in page && PAGE !in page, "$failed")
            }
        }
    }

    @Test
    fun aKeptAddressThatDoesNotAnswerTurnsNobodyAwayAndOneThatAnswersLateDoesOnlyWhenItIsTooOld() {
        cabin.answers[Declares.ROUTE] = 200 to Declares.OLD
        val late = cabin.hold(Declares.ROUTE)
        keep(cabin.elsewhere)
        start {
            page.await("that device is asked too") { cabin.count(Declares.ROUTE) == 1 }
            later()
            assertTrue(APP in page && PAGE !in page, "until it answers, nothing is known of it")
            late.countDown()
            page.await("it is too old") { PAGE in page }
        }
        cabin.free(Declares.ROUTE)
        for (answer in listOf(200 to Declares.TODAY, 500 to "", 404 to "")) {
            cabin.answers[Declares.ROUTE] = answer
            val asked = cabin.answered(Declares.ROUTE)
            start {
                page.await("it answered") { cabin.answered(Declares.ROUTE) > asked }
                later()
                assertTrue(APP in page && PAGE !in page, "$answer")
            }
        }
    }

    // ── on a small phone, with large text ──

    /** Every language, at 360 dp and 200 %: the text is whole from its first line on, and the button is there to be pressed. */
    @Test
    fun atTwoHundredPercentOnASmallPhoneEverythingCanBeReadAndPressed() {
        val words = LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader())
        val languages = SUPPORTED_LANGUAGES.map { it.code }
        runBlocking { words.initialize(); words.preloadLanguages(languages) }
        for (language in languages) {
            words.setTemporaryLanguage(language)
            for (address in listOf(null, "http://192.168.178.120:4243")) {
                var pressed = 0
                var home = 0
                val page = DevicePageOnScreen(words, width = 360, height = 640, textScale = 2f) {
                    HelpDoor(null) { NodeTooOldForAppScreen(elsewhere = address, onHome = { home++ }, onConnection = { pressed++ }) }
                }
                page.use {
                    val sentence = if (address == null) words.getString("mobile.node_too_old_for_app")
                        else words.getString("mobile.device_too_old_for_app", mapOf("name" to address))
                    val at = "$language, $address"
                    assertEquals(sentence, page[SENTENCE], at)
                    assertFalse("mobile." in sentence || "{" in sentence, "$at: $sentence")
                    if (address != null) assertTrue(address in sentence, "$at: $sentence")
                    page.box(SENTENCE).let { assertTrue(it.y >= 24 && it.x >= 24 && it.x + it.w <= 336, "$at: the first line is cut: $it") }
                    page.scrollToEnd("node_too_old_for_app")
                    page.box("btn_help_open").let { assertTrue(it.h >= 40 && it.y + it.h <= 640, "$at: Help: $it") }
                    assertEquals(address != null, BUTTON in page, at)
                    assertEquals(address != null, HOME in page, at)
                    if (address != null) {
                        page.box(BUTTON).let { assertTrue(it.h >= 40 && it.x >= 0 && it.x + it.w <= 360, "$at: the button: $it") }
                        page.press(BUTTON)
                        assertEquals(1, pressed, at)
                        page.box(HOME).let { assertTrue(it.h >= 40 && it.x >= 0 && it.x + it.w <= 360, "$at: the way home: $it") }
                        page.press(HOME)
                        assertEquals(1, home, at)
                    }
                }
            }
        }
    }

    // ── the app does it ──

    /** CIRISApp can't be drawn here, so what this test does in small is read in its source. */
    @Test
    fun theAppAsksBeforeItDrawsAnythingAndKeepsWhatWasRead() {
        val app = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin")
            .map { File(it, "ai/ciris/mobile/shared/CIRISApp.kt") }.first { it.exists() }.readText()
            .lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
        val gate = app.indexOf("if (ai.ciris.mobile.shared.ui.screens.turnedAway(")
        assertTrue(gate > 0, "the app doesn't ask")
        val call = app.substring(gate).substringBefore("return@CirisTheme")
        for (part in listOf(
            "inUse = ai.ciris.mobile.shared.api.DeviceAt(inUse, nodeCapabilities)",
            "gate = agentRoutesGate",
            "again = nodeReprobeEpoch",
            "nodeReprobeEpoch++",
        )) assertTrue(part in call, "missing: $part in $call")
        for (drawn in listOf("showSidebar", "DestinationsShell(", "ServerConnectionScreen(")) {
            assertTrue(app.indexOf(drawn) > gate, "$drawn comes before the gate")
        }
        assertEquals(1, Regex("""NodeRoutes\.gate\(""").findAll(app).count())
        assertTrue("val awayFromOwn = !inBrowser && serverConnectionViewModel.awayFromOwn(inUse)" in app)
        assertTrue("takeIf {\n                            awayFromOwn\n" in app, "Login has the way back too")
        assertTrue("connectedTo = if (elsewhere || awayFromOwn) nameInUse else null" in app, "Data offers what can't be undone at the app's own CIRIS alone")
        assertTrue("another = elsewhere" in app, "the first device's assistant is counted for another device")

        // Three places write what is known of the device in use: its start value, the read, and the start's own question.
        val writes = Regex("""(?<![\w.])nodeCapabilities = ([^\n]+)""").findAll(app).map { it.groupValues[1] }.toList()
        assertEquals(listOf("ai.ciris.mobile.shared.api.knownAfter(caps, nodeCapabilities)", "declared"), writes)
        val start = app.substringAfter("val declared = apiClient.getNodeCapabilities(CIRISApiClient.LOCAL_NODE_URL)").substringBefore("nodeCapabilities = declared")
        assertTrue("!declared.unreachable" in start, "the start hands on an answer that wasn't read")
    }

    private companion object {
        const val HEALTH = "GET /v1/system/health"
        const val KEPT = "current_server_url"
        const val PAGE = "screen_node_too_old_for_app"
        const val SENTENCE = "txt_node_too_old_for_app"
        const val BUTTON = "btn_node_too_old_connection"
        const val HOME = "btn_node_too_old_home"
        const val APP = "the_app"
    }
}
