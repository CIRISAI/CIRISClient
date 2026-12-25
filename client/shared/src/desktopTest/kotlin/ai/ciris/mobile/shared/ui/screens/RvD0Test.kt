package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.Declares
import ai.ciris.mobile.shared.api.DeviceAt
import ai.ciris.mobile.shared.api.NodeReprobe
import ai.ciris.mobile.shared.api.hasAssistant
import ai.ciris.mobile.shared.api.knownAfter
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.models.capability.NodeCapabilities
import ai.ciris.mobile.shared.platform.NodeRoutes
import ai.ciris.mobile.shared.platform.PythonRuntimeProtocol
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.viewmodels.DevicePagesWire
import ai.ciris.mobile.shared.viewmodels.FakeCIRISApiClient
import ai.ciris.mobile.shared.viewmodels.FakePythonRuntime
import ai.ciris.mobile.shared.viewmodels.NodeSwitcherViewModel
import ai.ciris.mobile.shared.viewmodels.ServerConnectionViewModel
import ai.ciris.mobile.shared.viewmodels.StartupViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.nio.file.Files
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Scratch: what a second reader wants to see happen. Each test states what ought to be; its message says what is. */
@OptIn(ExperimentalCoroutinesApi::class)
class RvD0Test {
    private val here = DevicePagesWire()
    private val barn = DevicePagesWire()
    private val DevicePagesWire.elsewhere get() = url.replace("127.0.0.1", "127.1")

    private val made = mutableListOf<ViewModel>()
    private val home = Files.createTempDirectory("rv-d0-").toFile()
    private val kept: Preferences = Preferences.userRoot().node("ai.ciris.test.rvd0")
    private val storage = SecureStorage(home, home) { kept }
    private val savedWords = LocalizationHelper.getManager()
    private var again by mutableStateOf(0)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(PageThread)
        LocalizationHelper.setManager(FirstRunKit.english)
        NodeRoutes.nodePort = here.url.substringAfterLast(':').toInt()
        for (device in listOf(here, barn)) {
            device.answers[HEALTH] = 200 to """{"data":{"status":"ok"}}"""
            device.answers[Declares.ROUTE] = 200 to Declares.TODAY
        }
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(made)
        listOf(here, barn).forEach { it.close() }
        NodeRoutes.nodePort = NodeRoutes.NODE_READ_PORT
        kept.removeNode()
        home.deleteRecursively()
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private class Starting : PythonRuntimeProtocol by FakePythonRuntime() {
        override suspend fun startServer(): Result<String> = awaitCancellation()
    }

    private fun nodes(client: CIRISApiClient) = NodeSwitcherViewModel(client).also { made += it }
    private fun connection(client: CIRISApiClient) =
        ServerConnectionViewModel(client, null, storage).also { made += it; it.roundMs = 50; it.settleMs = 0 }

    @Composable
    private fun starting(client: CIRISApiClient, nodes: NodeSwitcherViewModel, connection: ServerConnectionViewModel, launch: StartupViewModel) {
        var caps by remember { mutableStateOf(NodeCapabilities.UNREACHABLE) }
        LaunchedEffect(again) {
            NodeReprobe.untilAnswered<NodeCapabilities>({ !it.unreachable }, { caps = knownAfter(it, caps) }) { client.getNodeCapabilities(here.url) }
        }
        if (turnedAway(client, DeviceAt(here.url, caps), NodeRoutes.gate(false, caps), again, nodes, connection, null) { again++ }) return
        HelpDoor(null) { StartupScreen(launch) }
    }

    /** F1: the page that takes the starting screen's place is read in the person's own language. */
    @Test
    fun f1_language() {
        val words = LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(home, home) { kept }, LocalizationResourceLoader())
        runBlocking { words.initialize() }
        val own = words.currentLanguage.value
        here.answers[Declares.ROUTE] = 200 to Declares.OLD
        val late = here.hold(Declares.ROUTE)
        val client = here.client()
        val nodes = nodes(client)
        val connection = connection(client)
        val launch = StartupViewModel(Starting(), FakeCIRISApiClient()).also { made += it }
        DevicePageOnScreen(words, width = 420, height = 1600) { starting(client, nodes, connection, launch) }.use { page ->
            page.await("the start turns through the languages") { "screen_startup" in page && words.currentLanguage.value != own }
            here.free(Declares.ROUTE)
            late.countDown()
            PageThread.run { again++ }
            page.await("it is turned away") { PAGE in page }
            val until = System.nanoTime() + 6_000_000_000L
            while (System.nanoTime() < until) { page.frames(2); Thread.sleep(50) }
            println("RV F1: own=$own now=${words.currentLanguage.value} says=${page[SENTENCE]}")
            assertEquals(own to FirstRunKit.english.getString("mobile.node_too_old_for_app"), words.currentLanguage.value to page[SENTENCE], "six seconds after the page came")
        }
    }

    @Composable
    private fun switched(client: CIRISApiClient, nodes: NodeSwitcherViewModel, connection: ServerConnectionViewModel) {
        val id by nodes.activeProfileId.collectAsState()
        val mode by nodes.switchedMode.collectAsState()
        val inUse = remember(id) { nodes.activeProfile?.baseUrl ?: here.url }
        var caps by remember(inUse) { mutableStateOf(NodeCapabilities.UNREACHABLE) }
        LaunchedEffect(inUse, again) {
            NodeReprobe.untilAnswered<NodeCapabilities>({ !it.unreachable }, { caps = knownAfter(it, caps) }) { client.getNodeCapabilities(inUse) }
        }
        val gate = NodeRoutes.gate(hasAssistant(mode, foundHere = false, another = nodes.activeProfile?.isLocal != true), caps)
        if (turnedAway(client, DeviceAt(inUse, caps), gate, again, nodes, connection, null) { again++ }) return
        ManageNodesScreenStandIn()
    }

    @Composable private fun ManageNodesScreenStandIn() = androidx.compose.material3.Text("the app")

    /** F3: a device the page then turns away is not switched to. */
    @Test
    fun f3_secondNeed() {
        // ciris-server 0.6.0 to 0.7.3 beside an AI assistant: `edition` 2, the assistant answers in the health, no forwarding named.
        barn.answers[HEALTH] = 200 to """{"data":{"status":"ok","cognitive_state":"WORK","agent":{"folded":true,"reachable":true}}}"""
        val client = here.client()
        val nodes = nodes(client)
        val connection = connection(client)
        DevicePageOnScreen(width = 420, height = 900) { switched(client, nodes, connection) }.use { page ->
            page.frames()
            PageThread.run { nodes.saveProfile("Barn", barn.url) }
            val row = nodes.profiles.value.first { it.baseUrl == barn.url }
            PageThread.run { nodes.switchTo(row) }
            page.await("the switch is over") { !nodes.isSwitching.value && barn.count(HEALTH) > 0 || nodes.error.value != null }
            repeat(20) { page.frames(); Thread.sleep(50) }
            println("RV F3: base=${client.baseUrl} here=${here.url} barn=${barn.url} said=${nodes.error.value} mode=${nodes.switchedMode.value} page=${PAGE in page} sentence=${page[SENTENCE]}")
            assertEquals(here.url, client.baseUrl.trimEnd('/'), "the app has moved; the page is drawn: ${PAGE in page}, it says ${page[SENTENCE]}")
        }
    }

    /** F4: a later read that fails lets nobody in who was turned away, for either of the two needs. */
    @Test
    fun f4_failedRead() {
        val old = runBlocking { barn.answers[Declares.ROUTE] = 200 to Declares.OLD; here.client().getNodeCapabilities(barn.url) }
        val without = runBlocking { barn.answers[Declares.ROUTE] = 200 to Declares.TODAY; here.client().getNodeCapabilities(barn.url) }
        val failed = runBlocking { barn.answers[Declares.ROUTE] = 500 to ""; here.client().getNodeCapabilities(barn.url) }
        val said = listOf(old, without).map { NodeRoutes.gate(true, it) to NodeRoutes.gate(true, knownAfter(failed, before = it)) }
        println("RV F4: $said")
        assertEquals(List(2) { NodeRoutes.Gate.NODE_TOO_OLD to NodeRoutes.Gate.NODE_TOO_OLD }, said)
    }

    /** F5: a JSON answer of something that is no CIRIS is no word about a CIRIS. */
    @Test
    fun f5_notACiris() {
        barn.answers[Declares.ROUTE] = 200 to """{"error":"Unexpected endpoint or method. (GET /v1/federation/conformance)"}"""
        val client = here.client()
        val connection = connection(client)
        PageThread.run { connection.type(barn.elsewhere); connection.connect() }
        val until = System.nanoTime() + 10_000_000_000L
        while (System.nanoTime() < until && (connection.state.value.press != null || connection.state.value.let { it.trouble == null && it.address != barn.elsewhere })) Thread.sleep(20)
        println("RV F5: ${connection.state.value}")
        assertTrue("TooOld" !in connection.state.value.trouble.toString(), "it says ${connection.state.value.trouble}")
    }

    private companion object {
        const val HEALTH = "GET /v1/system/health"
        const val PAGE = "screen_node_too_old_for_app"
        const val SENTENCE = "txt_node_too_old_for_app"
    }
}
