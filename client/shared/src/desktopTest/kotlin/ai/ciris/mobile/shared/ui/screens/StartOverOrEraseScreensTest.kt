package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.LensIdentifierData
import ai.ciris.mobile.shared.api.ResetAccountResult
import ai.ciris.mobile.shared.api.WipeSigningKeyResult
import ai.ciris.mobile.shared.auth.LoginOutcome
import ai.ciris.mobile.shared.auth.NO_LOCAL_IDENTITY
import ai.ciris.mobile.shared.localization.Words
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.testing.TestAutomationState
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.DataManagementViewModel
import ai.ciris.mobile.shared.viewmodels.ResetCheck
import ai.ciris.mobile.shared.viewmodels.ResetCheckStore
import ai.ciris.mobile.shared.viewmodels.SettingsViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * START OVER, OR ERASE EVERYTHING, AS DRAWN (CSD-039 section 1.1, CSD-081, CSD-022; CIRISClient#643).
 *
 * The owner: "There are 2 options, reset and wipe. Both should be presented", and "change the names to be un-ambiguous".
 * They read "Reset Account" and "DANGER: Wipe Signing Key", under two headings, and the sign-in screen offered the
 * second as "Reset this device". Drawn whole, on the real screens, at a phone's width and a desktop's.
 *
 * Nothing here erases: no reset or wipe is called, and every home is a temporary directory.
 */
class StartOverOrEraseScreensTest {
    private val made = mutableListOf<androidx.lifecycle.ViewModel>()
    private val home = Files.createTempDirectory("ciris-start-over").toFile()

    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()); FirstRunKit.arm() }
    @AfterTest fun tearDown() {
        stopViewModels(made); Dispatchers.resetMain(); FirstRunKit.disarm(); home.deleteRecursively()
    }

    private class MemoryStore : ResetCheckStore {
        var value: String? = null
        override suspend fun load() = value
        override suspend fun save(value: String?) { this.value = value }
    }

    private var acts = 0

    private fun dataVm() = DataManagementViewModel(
        noNode("sess:test"), SecureStorage(), EnvFileUpdater(home),
        readLensIdentifier = { LensIdentifierData("abcdef0123456789", "a", false, null, null, 0, null) },
        readAccordSettings = { throw RuntimeException("no accord") },
        readNodeKeyId = { "k-1" },
        deleteStoredToken = { Result.success(Unit) },
        callWipeSigningKey = { acts++; WipeSigningKeyResult(false, "not run", false) },
        callResetAccount = { acts++; ResetAccountResult(false, "not run", false) },
        readSetupRequired = { true },
        resetCheckOverride = ResetCheck(MemoryStore()) { null },
    ).also { made += it }

    private fun box(tag: String) = assertNotNull(FirstRunKit.registered[tag], "$tag is not drawn: ${FirstRunKit.registered.keys}")
    private fun text(tag: String) = box(tag).text.orEmpty()

    private fun onScreen(tag: String, w: Int, h: Int): Boolean {
        val b = FirstRunKit.registered[tag] ?: return false
        return b.w > 0 && b.h > 0 && b.x >= 0 && b.y >= 0 && b.x + b.w <= w && b.y + b.h <= h
    }

    private fun <T> dataScreen(w: Int, h: Int, hasAgent: Boolean = true, clears: Boolean = true, fontScale: Float = 1f, check: (FirstRunKit.Scene) -> T): T {
        val vm = dataVm()
        return FirstRunKit.Scene(w, h, 1f, fontScale) {
            FirstRunKit.Themed {
                DataManagementScreen(vm, onNavigateBack = {}, onResetSetup = {}, hasAgent = hasAgent, resetClearsAssistantFiles = clears)
            }
        }.use { s -> loaded(s); check(s) }
    }

    private fun toTheEnd(s: FirstRunKit.Scene) {
        TestAutomationState.requestScroll(testTag = "", direction = "down", amount = 20_000, container = null)
        s.frames(120)
    }

    // ── Both choices, together ───────────────────────────────────────────────

    @Test
    fun bothChoicesAreReachedByScrollingOnEverySize() {
        for ((w, h) in listOf(360 to 640, 411 to 891, 820 to 1180, 1280 to 800)) {
            dataScreen(w, h) { s ->
                toTheEnd(s)
                assertTrue(onScreen("btn_wipe_signing_key", w, h), "Erase everything is out of reach at ${w}x$h: ${FirstRunKit.registered["btn_wipe_signing_key"]}")
                if (h > 700) {
                    assertTrue(onScreen("btn_reset_account", w, h), "the two are not on one screenful at ${w}x$h: ${FirstRunKit.registered["btn_reset_account"]}")
                }
                assertTrue(text("txt_data_over_helper").contains("Start over") && text("txt_data_over_helper").contains("Erase everything"))
            }
        }
    }

    @Test
    fun sideBySideWhereThereIsRoomAndStackedOnAPhone() {
        dataScreen(1280, 800) { s ->
            toTheEnd(s)
            val a = box("btn_reset_account"); val b = box("btn_wipe_signing_key")
            assertTrue(a.x + a.w <= b.x, "beside each other: $a $b")
        }
        dataScreen(360, 640) { s ->
            toTheEnd(s)
            val a = box("btn_reset_account"); val b = box("btn_wipe_signing_key")
            assertTrue(b.w > 250, "a full-width button on a phone: $b")
            assertTrue(a.h == 0 || a.y + a.h <= b.y, "stacked: $a $b")
        }
    }

    @Test
    fun eachIsNamedByWhatItDoes() = dataScreen(1280, 800) { s ->
        toTheEnd(s)
        assertEquals("Start over", text("btn_reset_account"))
        assertEquals("Erase everything", text("btn_wipe_signing_key"))
    }

    // ── What stays is said beside the name ───────────────────────────────────

    @Test
    fun importedSkillsThatStayAreSaidUnderEraseEverythingAndInItsConfirm() = dataScreen(1280, 900) { s ->
        toTheEnd(s)
        assertTrue(text("txt_data_erase_all_stays").contains("Skills you imported stay on this device."))
        assertTrue(box("txt_data_erase_all_stays").y < box("btn_wipe_signing_key").y)
        assertTrue(TestAutomation.triggerClick("btn_wipe_signing_key"))
        s.frames(120)
        assertTrue(text("wipe_key_note").contains("Skills you imported stay on this device."))
    }

    @Test
    fun withNothingLeftBehindNothingIsSaidToStay() = dataScreen(1280, 900, hasAgent = false) { s ->
        toTheEnd(s)
        assertFalse("txt_data_erase_all_stays" in FirstRunKit.registered)
        assertFalse("txt_data_start_over_stays" in FirstRunKit.registered)
        assertEquals("Erase everything", text("btn_wipe_signing_key"))
    }

    @Test
    fun aNodeThatMayLeaveTheDataSaysSoUnderBothNames() = dataScreen(1280, 900, clears = false) { s ->
        toTheEnd(s)
        listOf("txt_data_start_over_stays", "txt_data_erase_all_stays").forEach {
            assertTrue(text(it).contains("may not remove its data") || text(it).contains("will not remove its data"), text(it))
            assertTrue(text(it).contains("The AI provider key and the logs stay"), text(it))
        }
        assertTrue(text("txt_data_erase_all_stays").contains("The key is removed even where the data stays."))
    }

    // ── Each confirm: what goes, what stays, what comes next ─────────────────

    @Test
    fun theConfirmOfStartOverSaysWhatGoesWhatStaysAndWhatIsNext() = dataScreen(1280, 900) { s ->
        assertTrue(TestAutomation.triggerClick("btn_reset_account"))
        s.frames(120)
        assertEquals("Start over on this device?", text("sheet_reset"))
        val changes = text("reset_fact_2")
        listOf("Erases your CIRIS data on this device", "first-time setup", "Your key is kept", "Your chats, groups and contacts are gone from this device too", "aren't told", "ask them to leave the old chat first, then add each other again", "Don't do that if you also use CIRIS on another device: your chats still work there.", "Your other apps and files are not affected").forEach {
            assertTrue(changes.contains(it), "missing '$it': $changes")
        }
        assertTrue(text("reset_fact_3").contains("cannot be undone") || text("reset_fact_3").contains("can't be undone"))
        assertTrue(TestAutomation.triggerClick("btn_reset_cancel"))
        assertEquals(0, acts, "opening and cancelling erases nothing")
    }

    @Test
    fun theConfirmOfEraseEverythingNamesTheKey() = dataScreen(1280, 900) { s ->
        assertTrue(TestAutomation.triggerClick("btn_wipe_signing_key"))
        s.frames(120)
        assertEquals("Erase everything on this device?", text("sheet_wipe_key"))
        val changes = text("wipe_key_fact_2")
        listOf("all CIRIS data", "including your key", "gone for good", "Your chats, groups and contacts are gone from this device too", "aren't told", "First-time setup", "a new key", "Your other apps and files are not affected").forEach {
            assertTrue(changes.contains(it), "missing '$it': $changes")
        }
        assertFalse(changes.contains("Your key is kept"))
        assertFalse(changes.contains("add each other again"), "the device may go to someone else")
        assertTrue(TestAutomation.triggerClick("btn_wipe_key_cancel"))
        assertEquals(0, acts)
    }

    @Test
    fun bothConfirmsAreReadToTheEndOnASmallPhoneAtTheLargestText() {
        val (w, h) = 360 to 640
        for ((button, prefix) in listOf("btn_reset_account" to "reset", "btn_wipe_signing_key" to "wipe_key")) {
            dataScreen(w, h, fontScale = 2f) { s ->
                assertTrue(TestAutomation.triggerClick(button))
                s.frames(120)
                for (b in listOf("btn_${prefix}_cancel", "btn_${prefix}_confirm")) assertTrue(onScreen(b, w, h), "$b is out of reach: ${FirstRunKit.registered[b]}")
                val last = if ("${prefix}_note" in FirstRunKit.registered) "${prefix}_note" else "${prefix}_fact_3"
                val top = box("btn_${prefix}_cancel").y
                val before = box(last)
                TestAutomationState.requestScroll(testTag = "", direction = "down", amount = 20_000, container = "sheet_$prefix")
                s.frames(120)
                val end = box(last)
                // A line clipped away by the scroll is registered with no size.
                assertTrue(before.h == 0 || end.y < before.y, "the facts are longer than the phone, so they scroll: $before $end")
                assertTrue(end.h > 0 && end.y + end.h <= top, "the last line is not readable above the buttons at $top: $end")
                for (b in listOf("btn_${prefix}_cancel", "btn_${prefix}_confirm")) assertTrue(onScreen(b, w, h), "$b after the scroll")
            }
        }
        assertEquals(0, acts)
    }

    // ── The sign-in screen: Erase everything, and never Start over ───────────

    private fun <T> login(w: Int, h: Int, blocked: Boolean = false, onErase: () -> Unit = {}, check: (FirstRunKit.Scene) -> T): T =
        FirstRunKit.Scene(w, h, 1f) {
            FirstRunKit.Themed {
                LoginScreen(
                    onGoogleSignIn = {}, onLocalLogin = {}, onResetSetup = onErase, isFirstRun = false,
                    outcome = if (blocked) LoginOutcome.Refused(Words(NO_LOCAL_IDENTITY), NO_LOCAL_IDENTITY) else null,
                )
            }
        }.use { s -> s.frames(30); check(s) }

    @Test
    fun signInOffersEraseEverythingWithTheKeyNamedAndSaysWhereStartOverIs() {
        for ((w, h) in listOf(360 to 640, 1280 to 800)) {
            var erased = 0
            login(w, h, onErase = { erased++ }) { s ->
                assertEquals("To keep your key, sign in and choose Start over under Data.", text("txt_login_start_over_hint"))
                assertTrue(TestAutomation.triggerClick("btn_login_reset_device"))
                s.frames(60)
                assertEquals("Erase everything on this device?", text("txt_erase_dialog_title"))
                val said = text("txt_erase_dialog_body")
                listOf("including the key", "first-time setup", "Other devices are not affected", "other apps and files", "can't be undone").forEach {
                    assertTrue(said.contains(it), "missing '$it': $said")
                }
                assertTrue(said.startsWith("Skills you imported stay on this device."), "a computer keeps them, and says so first: $said")
                assertEquals(0, erased, "nothing before the confirm")
                assertTrue(TestAutomation.triggerClick("btn_reset_device_cancel"))
                assertEquals(0, erased)
            }
        }
    }

    @Test
    fun theRecoveryCardAsksFirstToo() {
        var erased = 0
        login(411, 1200, blocked = true, onErase = { erased++ }) { s ->
            assertTrue(TestAutomation.triggerClick("btn_reset_setup"))
            s.frames(60)
            assertEquals(0, erased, "the card's button erased with no confirm")
            assertTrue(TestAutomation.triggerClick("btn_reset_device_confirm"))
            assertEquals(1, erased)
        }
    }

    // ── Settings: neither of the two ─────────────────────────────────────────

    /** This device's own page, where setup opens at the next start. */
    private fun <T> settings(hasAgent: Boolean, check: (FirstRunKit.Scene) -> T): T {
        val api = noNode("tok").also { it.updateBaseUrl("http://127.0.0.1:1") }
        val storage = SecureStorage()
        val vm = SettingsViewModel(storage, api, EnvFileUpdater(home)).also { made += it }
        return FirstRunKit.Scene(411, 3000, 1f) {
            FirstRunKit.Themed {
                SettingsScreen(vm, api, storage, onNavigateBack = {}, onLogout = {}, onResetSetup = {}, hasAgent = hasAgent, setupOpensAtStart = true)
            }
        }.use { s -> s.frames(30); check(s) }
    }

    @Test
    fun setUpTheAssistantAgainIsOfferedOnlyWhereThereIsOne() {
        settings(hasAgent = true) { assertTrue("btn_rerun_setup" in FirstRunKit.registered) }
        FirstRunKit.registered.clear()
        settings(hasAgent = false) { assertFalse("btn_rerun_setup" in FirstRunKit.registered, "no AI assistant to set up again") }
    }

    // ── The words, over the whole English bundle ─────────────────────────────

    private fun leaves(o: JsonObject, at: String = ""): List<Pair<String, String>> = o.flatMap { (k, v) ->
        when (v) {
            is JsonObject -> leaves(v, "$at$k.")
            is JsonPrimitive -> listOf("$at$k" to v.content)
            else -> emptyList()
        }
    }

    /**
     * The sentences that may say reset, each about something other than this device's data. A new one fails until it is
     * read and added here; one that is gone fails too.
     */
    private val elsewhere = setOf(
        // An AI service's circuit breakers.
        "mobile.services_circuit_hint", "mobile.services_reset", "mobile.services_reset_all", "mobile.services_reset_title",
        "mobile.services_reset_type",
        // Counters and routing tables of a running process, on the operator's screens.
        "network.paths.no_static_table_note", "operator.volatility.process_local",
        // How the picture behind the chat moves and looks, on the interface page.
        "mobile.viz_settings_reset", "mobile.viz_settings_reset_title",
    )

    @Test
    fun noSentenceCallsAnythingAResetOrAWipe() {
        val en = javaClass.classLoader.getResource("localization/en.json")!!.readText()
        val all = leaves(Json.parseToJsonElement(en) as JsonObject)
        assertTrue(all.size > 3000, "the bundle was read: ${all.size}")
        val word = Regex("\\b(factory[- ])?(reset\\w*|wip(e|es|ed|ing)|re-?run(ning)? (the )?(setup|set-up)?\\s*wizard)\\b", RegexOption.IGNORE_CASE)
        val said = all.filter { word.containsMatchIn(it.second) }.map { it.first }.toSet()
        assertEquals(elsewhere, said, "a person reads Start over and Erase everything, never reset or wipe")
        val erasesTheDevice = all.filter { Regex("eras(e|es|ed|ing) this (device|phone)\\b(?!'s)", RegexOption.IGNORE_CASE).containsMatchIn(it.second) }
        assertEquals(emptyList(), erasesTheDevice, "on a phone that is the phone")
    }
}

/** The page's own reads end off this thread, and a scene is not told of a write made there: tell it, and draw frames until the two buttons are drawn, thirty seconds at most. */
internal fun loaded(s: FirstRunKit.Scene) {
    repeat(1500) {
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        s.frames(4)
        if ("btn_wipe_signing_key" in FirstRunKit.registered) { s.frames(8); return }
        Thread.sleep(20)
    }
    error("the page did not load: ${FirstRunKit.registered.keys}")
}

/**
 * A client whose every request fails in this process, on the thread that asked: a CIRIS running on the machine is never
 * asked anything, and no answer is written into a scene from another thread (an ImageComposeScene is not thread-safe).
 */
internal fun noNode(token: String) = CIRISApiClient(
    "http://no-node.test:1", token,
    object : io.ktor.client.engine.HttpClientEngineBase("no-node") {
        override val config = io.ktor.client.engine.HttpClientEngineConfig()
        override val dispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Unconfined
        override val supportedCapabilities: Set<io.ktor.client.engine.HttpClientEngineCapability<*>> =
            setOf(io.ktor.client.plugins.HttpTimeoutCapability)

        @OptIn(io.ktor.utils.io.InternalAPI::class)
        override suspend fun execute(data: io.ktor.client.request.HttpRequestData): io.ktor.client.request.HttpResponseData =
            throw java.net.ConnectException("no node in this test")
    },
)
