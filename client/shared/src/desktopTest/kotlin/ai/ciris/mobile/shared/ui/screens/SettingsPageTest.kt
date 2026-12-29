package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ScriptedAssistant
import ai.ciris.mobile.shared.models.CLIENT_VERSION
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.SettingsViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **The settings page over the AI assistant's answers** (CSD-022; CIRISClient#701, #702, #703): the real page, its view
 * model and the real client, against an assistant that answers by a script. It is read and pressed through the tags a
 * driver sees.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsPageTest {
    private val prefs = Preferences.userRoot().node("ai/ciris/test-settings-page-${UUID.randomUUID()}")
    private val home = File(System.getProperty("java.io.tmpdir"), "ciris-settings-page-${UUID.randomUUID()}")
    private val made = mutableListOf<ViewModel>()
    private val agent = ScriptedAssistant()

    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); home.mkdirs(); FirstRunKit.arm(); healthy() }
    @AfterTest fun disarm() {
        FirstRunKit.disarm(); stopViewModels(made); Dispatchers.resetMain(); agent.close()
        runCatching { prefs.removeNode(); prefs.flush() }
        home.deleteRecursively()
    }

    private val config = "GET /v1/setup/config"
    private val hosted = "GET /v1/system/llm/ciris-services/status"
    private val mode = "GET /v1/system/agent-mode"
    private val setMode = "PUT /v1/system/agent-mode"
    private val place = "GET /v1/setup/location"
    private val setPlace = "POST /v1/setup/location"
    private val search = "GET /v1/setup/location-search"

    private val meta = """"metadata":{"timestamp":"2026-12-24T08:00:00Z","request_id":"r","duration_ms":1}"""
    private fun data(json: String) = """{"data":$json,$meta}"""
    private val gib = 1024L * 1024 * 1024

    /** `AgentModeStatus` of the AI assistant 3.1.1 (`routes/system/agent_mode.py`). */
    private fun status(current: String, freeGiB: Long = 100) =
        """{"mode":"$current","available_disk_bytes":${freeGiB * gib},"server_minimum_disk_bytes":${256 * gib},"server_eligible":${freeGiB >= 256},"data_dir":"/tmp/x"}"""
    private fun stored(current: String) = """{"data":${status(current)},"requires_restart":true}"""

    private val paris = """{"city":"Paris","region":"Île-de-France","country":"France","country_code":"FR","latitude":48.85341,"longitude":2.3488,
        "population":2138551,"timezone":"Europe/Paris","display_name":"Paris, Île-de-France, France"}"""
    private val parisItem = "mi_agent_settings_pick_place.48.85341_2.3488"
    private fun held(name: String) =
        """{"configured":true,"city":"$name","region":null,"country":"France","latitude":48.85341,"longitude":2.3488,"timezone":"Europe/Paris","display_name":"$name, France"}"""
    private val noPlace = """{"configured":false,"city":null,"region":null,"country":null,"latitude":null,"longitude":null,"timezone":null,"display_name":null}"""
    private fun found(vararg rows: String) = """{"results":[${rows.joinToString()}],"query":"par","count":${rows.size}}"""

    /** The person's own provider answers, the mode is Proxy with too little room for Server, and the person is in Lyon. */
    private fun healthy() {
        agent.answer(config, """{"data":{"llm_provider":"openai","llm_model":"gpt-4o","llm_base_url":"https://api.openai.com/v1","llm_api_key_set":true}}""")
        agent.answer(hosted, data("""{"disabled":false,"message":"CIRIS hosted services"}"""))
        agent.answer(mode, data(status("proxy")))
        agent.answer(place, held("Lyon"))
        agent.answer(search, found(paris))
    }

    private inner class Page(val scene: FirstRunKit.Scene) {
        fun until(what: String, holds: () -> Boolean) {
            val end = System.currentTimeMillis() + 15_000
            while (!holds()) {
                assertTrue(System.currentTimeMillis() < end, "$what did not come: ${FirstRunKit.registered.mapValues { it.value.text }}\nasked: ${agent.asked}")
                scene.frames(2)
                Thread.sleep(8)
            }
            scene.frames(3)
        }
        fun untilText(tag: String, text: String) = until("$tag = $text") { this[tag] == text }
        fun untilAsked(what: String, times: Int) = until("$what asked $times times") { agent.asked.count { it.what == what } >= times }
        operator fun get(tag: String): String? = FirstRunKit.registered[tag]?.text
        operator fun contains(tag: String) = tag in FirstRunKit.registered
        fun press(tag: String) {
            until(tag) { tag in this }
            assertTrue(TestAutomation.triggerClick(tag), "$tag can't be pressed")
            scene.frames(4)
        }
        fun type(tag: String, text: String) {
            until(tag) { tag in this }
            TestAutomation.requestTextInput(tag, text, clearFirst = true)
            scene.frames(10)
        }
        fun settled() = until("every read") {
            listOf("state_agent_settings_ai_config", "state_agent_settings_mode_state", "state_agent_settings_place_state").all { this[it] !in listOf(null, "idle", "loading") }
        }
    }

    private val api by lazy { CIRISApiClient(agent.url, "tok") }
    private val storage by lazy { SecureStorage(home, home) { prefs } }
    private val settings by lazy { SettingsViewModel(storage, api, EnvFileUpdater(home)).also { made += it } }

    /** One visit of the page; the view model stays, as it is the app's. */
    private fun visit(hasAgent: Boolean = true, signedIn: Boolean = true, onResetSetup: () -> Unit = {}, check: Page.() -> Unit) {
        FirstRunKit.registered.clear()
        FirstRunKit.Scene(520, 4200, 1f) {
            FirstRunKit.Themed {
                SettingsScreen(
                    settings, api, storage, onNavigateBack = {}, onLogout = {}, onResetSetup = onResetSetup, hasAgent = hasAgent,
                    signedIn = signedIn,
                )
            }
        }.use { Page(it).check() }
    }

    // ── The page and the AI configuration ────────────────────────────────────

    // csd-case: CSD-022 config=ok
    @Test
    fun everySectionIsDrawnWhileTheConfigurationIsStillAsked() {
        val out = CountDownLatch(1)
        agent.answer(config, """{"data":{"llm_provider":"openai","llm_model":"gpt-4o","llm_api_key_set":true}}""", held = out)
        visit {
            untilText("state_agent_settings_ai_config", "loading")
            until("the reading line") { "settings_loading" in this }
            for (tag in listOf("settings_loaded", "dropdown_language", "btn_logout", "btn_data_management", "btn_consent", "btn_llm_settings",
                "input_agent_settings_search", "chip_brightness_system", "card_agent_settings_app_info")) {
                assertTrue(tag in this, "$tag waits for the configuration")
            }
            assertEquals(CLIENT_VERSION, this["txt_agent_settings_app_version"])
            assertFalse("txt_agent_settings_app_mode" in this, "a mode before it was answered: ${this["txt_agent_settings_app_mode"]}")
            assertFalse("txt_agent_settings_ai_route" in this)
            assertFalse(TestAutomation.triggerClick("btn_refresh"), "the read is out already")
            until("why Refresh is off") { "btn_refresh__reason" in this }

            out.countDown()
            untilText("state_agent_settings_ai_config", "populated")
            assertFalse("settings_loading" in this)
            assertEquals("Openai / gpt-4o", this["txt_agent_settings_ai_route"])
            assertEquals("BYOK", this["txt_agent_settings_app_mode"])

            press("btn_refresh")
            untilAsked(config, 2)
            assertEquals(1, agent.asked.count { it.what == mode }, "Refresh reads the AI configuration and nothing else")
        }
    }

    /** Assistant 3.1.3 after a removal: there is no provider, or only CIRIS's hosted AI is left. Neither word is a name. */
    @Test
    fun aRemovedProviderIsSaidInWords() {
        for ((provider, line) in listOf("none" to "Not set", "ciris" to "Using CIRIS AI Proxy")) {
            agent.answer(config, """{"data":{"llm_provider":"$provider","llm_model":null,"llm_base_url":null,"llm_api_key_set":false}}""")
            visit {
                untilText("state_agent_settings_ai_config", "populated")
                assertEquals(line, this["txt_agent_settings_ai_route"], provider)
            }
        }
    }

    // csd-case: CSD-022 config=failed
    @Test
    fun aConfigurationThatWasNotAnsweredNamesNoMode() {
        agent.answer(config, """{"detail":"AI service unavailable."}""", status = 503)
        visit {
            untilText("state_agent_settings_ai_config", "error")
            assertTrue("state_agent_settings_ai_config__error" in this)
            assertFalse("txt_agent_settings_app_mode" in this, "nobody said ${this["txt_agent_settings_app_mode"]}")
            assertFalse("txt_agent_settings_ai_route" in this)
            assertTrue("btn_logout" in this)
        }
    }

    @Test
    fun withNoAssistantNothingIsAskedOfOneOrDrawnFromIt() = visit(hasAgent = false) {
        until("why the city can't be searched") { "txt_settings_location_needs_agent" in this }
        assertTrue("input_agent_settings_place_here" in this, "what the person typed at setup can be read and changed")
        scene.frames(30); Thread.sleep(300); scene.frames(10)
        assertEquals(emptyList(), agent.asked.map { it.what })
        for (tag in listOf("btn_refresh", "state_agent_settings_ai_config", "state_agent_settings_mode_state", "state_agent_settings_place_state",
            "input_agent_settings_search", "txt_agent_settings_app_mode", "btn_rerun_setup", "btn_viz_settings")) {
            assertFalse(tag in this, "$tag is the AI assistant's")
        }
        for (tag in listOf("dropdown_language", "btn_logout", "txt_agent_settings_app_version")) assertTrue(tag in this, "$tag is this device's own")
    }

    // ── The AI assistant's network mode ──────────────────────────────────────

    // csd-case: CSD-022 agent_mode=ok
    @Test
    fun theModeIsALineAndEachOtherModeAButton() {
        val out = CountDownLatch(1)
        agent.answer(mode, data(status("proxy")), held = out)
        visit {
            untilText("state_agent_settings_mode_state", "loading")
            assertTrue("state_agent_settings_mode_state__loading" in this)
            for (tag in listOf("txt_agent_settings_mode_now", "btn_mode_client", "btn_mode_proxy", "btn_mode_server", "tooltip_mode_disk_gate")) {
                assertFalse(tag in this, "$tag before an answer")
            }
            out.countDown()
            untilText("txt_agent_settings_mode_now", "The AI assistant is set to: Proxy")
            assertEquals("populated", this["state_agent_settings_mode_state"])
            assertTrue("btn_mode_client" in this)
            assertFalse("btn_mode_proxy" in this, "the mode it is set to is no button")
            assertFalse(TestAutomation.triggerClick("btn_mode_server"), "too little room")
            val gate = this["tooltip_mode_disk_gate"].orEmpty()
            assertTrue("100 GB" in gate && "256 GB" in gate, gate)
        }
    }

    /** The sentence had the smallest disk typed by hand, beside the one that was answered. */
    @Test
    fun theSmallestDiskIsTheOneTheAssistantAnswered() {
        agent.answer(mode, data(status("proxy").replace("${256 * gib}", "${128 * gib}")))
        visit {
            until("the line") { "tooltip_mode_disk_gate" in this }
            assertEquals("Needs 128 GB of free disk space. 100 GB is free.", this["tooltip_mode_disk_gate"])
        }
    }

    @Test
    fun withRoomForItServerCanBePressed() {
        agent.answer(mode, data(status("client", freeGiB = 300)))
        visit {
            untilText("txt_agent_settings_mode_now", "The AI assistant is set to: Client")
            assertFalse("tooltip_mode_disk_gate" in this)
            press("btn_mode_server")
            until("the question") { "dialog_mode_confirm" in this }
        }
    }

    // csd-case: CSD-022 agent_mode=failed
    @Test
    fun aModeThatWasNotAnsweredIsNoModeAndCanBeAskedAgain() {
        agent.answer(mode, """{"detail":"AI service unavailable."}""", status = 503)
        visit {
            untilText("state_agent_settings_mode_state", "error")
            assertTrue("Couldn't read the AI assistant's network mode." in this["state_agent_settings_mode_state__error"].orEmpty(), "${this["state_agent_settings_mode_state__error"]}")
            for (tag in listOf("txt_agent_settings_mode_now", "btn_mode_client", "btn_mode_server")) assertFalse(tag in this, "$tag from no answer")

            // An answer that names none of the three modes is no reading either.
            agent.answer(mode, data(status("relay")))
            press("btn_agent_settings_mode_retry")
            untilAsked(mode, 2)
            untilText("state_agent_settings_mode_state", "error")
            assertFalse("txt_agent_settings_mode_now" in this)

            agent.answer(mode, data(status("server")))
            press("btn_agent_settings_mode_retry")
            untilText("txt_agent_settings_mode_now", "The AI assistant is set to: Server")
            assertFalse("btn_agent_settings_mode_retry" in this)
        }
    }

    // csd-case: CSD-022 set_mode=done
    // csd-case: CSD-022 mode_result=restart
    @Test
    fun aSwitchIsAskedAboutSentOnceAndSaidToWaitForTheNextStart() = visit {
        agent.answer(setMode, stored("client"))
        press("btn_mode_client")
        until("the question") { "dialog_mode_confirm" in this }
        press("btn_mode_cancel")
        until("no question") { "dialog_mode_confirm" !in this }
        assertEquals(emptyList(), agent.writes(), "sent without a yes")

        press("btn_mode_client")
        agent.answer(mode, data(status("client")))
        press("btn_mode_confirm")
        untilText("txt_agent_settings_mode_restart", "Client is saved. It takes effect after the AI assistant restarts.")
        untilText("txt_agent_settings_mode_now", "The AI assistant is set to: Client")
        assertEquals(listOf(setMode), agent.writes())
        assertEquals("""{"mode":"client"}""", agent.bodies(setMode).single().filterNot { it.isWhitespace() })
        assertEquals(2, agent.asked.count { it.what == mode }, "what it is set to is read again")
        assertTrue("btn_mode_proxy" in this)

        // The next switch takes the line away while it is out, and the others wait for it.
        val out = CountDownLatch(1)
        agent.answer(setMode, stored("proxy"), held = out)
        press("btn_mode_proxy")
        press("btn_mode_confirm")
        until("the switch is out") { agent.writes().size == 2 }
        assertFalse("txt_agent_settings_mode_restart" in this, "the last outcome beside a new switch")
        assertFalse(TestAutomation.triggerClick("btn_mode_proxy"), "one at a time")
        until("why it is off") { "btn_mode_proxy__reason" in this }
        out.countDown()
        until("the outcome") { "txt_agent_settings_mode_restart" in this }
        assertEquals(2, agent.writes().size)
    }

    // csd-case: CSD-022 set_mode=refused
    // csd-case: CSD-022 mode_result=declined
    @Test
    fun aNoToASwitchIsSaidInThePersonsLanguageAndStands() = visit {
        // The room was there when the mode was read, and is not any more.
        agent.answer(setMode, """{"error":"INSUFFICIENT_DISK","available_bytes":${40 * gib},"required_bytes":${256 * gib}}""", status = 400)
        press("btn_mode_client"); press("btn_mode_confirm")
        until("the no") { "txt_agent_settings_mode_declined" in this }
        val room = this["txt_agent_settings_mode_declined"].orEmpty()
        assertTrue("40.0 GB" in room && "256 GB" in room, room)
        untilAsked(mode, 2)

        agent.answer(setMode, """{"detail":"Insufficient permissions. Requires SYSTEM_ADMIN role or higher."}""", status = 403)
        press("btn_mode_client"); press("btn_mode_confirm")
        until("the other no") { "didn't do this" in this["txt_agent_settings_mode_declined"].orEmpty() }
        untilAsked(mode, 3)
        untilText("txt_agent_settings_mode_now", "The AI assistant is set to: Proxy")
        assertFalse("txt_agent_settings_mode_unknown" in this)
        assertEquals(2, agent.writes().size, "each press once")
    }

    // csd-case: CSD-022 set_mode=failed
    // csd-case: CSD-022 mode_result=unknown
    @Test
    fun noAnswerToASwitchIsNotANo() = visit {
        // It says 500 when it couldn't finish: the mode may be stored.
        agent.answer(setMode, """{"detail":"Failed to set agent mode: disk"}""", status = 500)
        press("btn_mode_client"); press("btn_mode_confirm")
        untilText("txt_agent_settings_mode_unknown", "No answer: it isn't known whether this was done.")
        assertFalse("txt_agent_settings_mode_declined" in this)
        untilAsked(mode, 2)
        assertEquals(1, agent.writes().size)
    }

    // ── Where the person is ──────────────────────────────────────────────────

    // csd-case: CSD-022 place=ok
    @Test
    fun aReadThatIsOutAndAPlaceNeverSetAreTwoThingsToSee() {
        val out = CountDownLatch(1)
        agent.answer(place, noPlace, held = out)
        visit {
            untilText("state_agent_settings_place_state", "loading")
            assertTrue("state_agent_settings_place_state__loading" in this)
            assertFalse("state_agent_settings_place_state__empty" in this)
            out.countDown()
            untilText("state_agent_settings_place_state", "empty")
            assertEquals("Where you are isn't set yet. Search for your city below.", this["state_agent_settings_place_state__empty"])
        }
        agent.answer(place, held("Lyon"))
        visit {
            untilText("state_agent_settings_place_state", "populated")
            assertEquals("Lyon, France", this["state_agent_settings_place_state__populated"])
        }
    }

    // csd-case: CSD-022 place=failed
    @Test
    fun aPlaceThatWasNotAnsweredIsNotAPlaceNeverSet() {
        agent.answer(place, """{"detail":"AI service unavailable."}""", status = 503)
        visit {
            untilText("state_agent_settings_place_state", "error")
            assertTrue("Couldn't read where you are." in this["state_agent_settings_place_state__error"].orEmpty())
            assertFalse("state_agent_settings_place_state__empty" in this)
            agent.answer(place, held("Lyon"))
            press("btn_agent_settings_place_retry")
            untilText("state_agent_settings_place_state__populated", "Lyon, France")
        }
    }

    // csd-case: CSD-022 places=ok
    // csd-case: CSD-022 set_place=done
    @Test
    fun aFoundPlaceIsPickedOnceAndWhereYouAreIsReadAgain() = visit {
        settled()
        val out = CountDownLatch(1)
        agent.answer(search, found(paris), held = out)
        type("input_agent_settings_search", "Par")
        untilText("state_agent_settings_places_state", "loading")
        out.countDown()
        until("the place found") { parisItem in this }
        assertEquals("populated", this["state_agent_settings_places_state"])

        agent.answer(setPlace, """{"success":true,"message":"Location updated successfully","location_display":"Paris, Île-de-France, France"}""")
        // Its yes is no reading: what it holds is what it answers when it is asked.
        agent.answer(place, held("Paris"))
        press(parisItem)
        untilText("state_agent_settings_place_state__populated", "Paris, France")
        assertEquals(listOf(setPlace), agent.writes())
        assertTrue("\"Paris\"" in agent.bodies(setPlace).single())
        assertEquals(2, agent.asked.count { it.what == place })
        for (tag in listOf("state_agent_settings_places_state", parisItem, "txt_agent_settings_place_not_saved", "txt_agent_settings_place_unknown")) {
            assertFalse(tag in this, "$tag after a pick that was saved")
        }
    }

    // csd-case: CSD-022 places=failed
    @Test
    fun aSearchThatFailedAndOneThatFoundNothingAreTwoThingsToSee() = visit {
        settled()
        agent.answer(search, found())
        type("input_agent_settings_search", "zzzz")
        untilText("state_agent_settings_places_state", "empty")
        assertEquals("No city matches what you typed.", this["state_agent_settings_places_state__empty"])

        agent.answer(search, """{"detail":"boom"}""", status = 500)
        type("input_agent_settings_search", "zzz")
        untilText("state_agent_settings_places_state", "error")
        assertTrue("The search didn't work." in this["state_agent_settings_places_state__error"].orEmpty(), "${this["state_agent_settings_places_state__error"]}")
        assertFalse("state_agent_settings_places_state__empty" in this)

        press("btn_agent_settings_clear_search")
        until("no search") { "state_agent_settings_places_state" !in this }
        assertEquals("", this["input_agent_settings_search"])
    }

    // csd-case: CSD-022 set_place=refused
    // csd-case: CSD-022 place_result=not_saved
    // csd-case: CSD-022 set_place=failed
    // csd-case: CSD-022 place_result=unknown
    @Test
    fun aPickThatWasNotSavedIsSaidUntilTheNextAndNoAnswerIsNotANo() = visit {
        settled()
        agent.answer(setPlace, """{"success":false,"message":"Failed to update location: [Errno 13] Permission denied","location_display":""}""")
        type("input_agent_settings_search", "Par")
        press(parisItem)
        untilText("txt_agent_settings_place_not_saved", "The AI assistant didn't save Paris, Île-de-France, France.")
        assertFalse("txt_agent_settings_place_unknown" in this)
        untilAsked(place, 2)
        untilText("state_agent_settings_place_state__populated", "Lyon, France")

        agent.answer(setPlace, """{"detail":"Internal Server Error"}""", status = 500)
        type("input_agent_settings_search", "Pari")
        press(parisItem)
        untilText("txt_agent_settings_place_unknown", "No answer came back, so it isn't known whether Paris, Île-de-France, France was saved.")
        assertFalse("txt_agent_settings_place_not_saved" in this)
        untilAsked(place, 3)
        assertEquals(2, agent.writes().size)
    }

    // ── One visit and the next ───────────────────────────────────────────────

    @Test
    fun theNextVisitOpensWithNothingOfTheLast() {
        visit {
            settled()
            agent.answer(setMode, """{"detail":"x"}""", status = 500)
            press("btn_mode_client"); press("btn_mode_confirm")
            until("an outcome") { "txt_agent_settings_mode_unknown" in this }
            agent.answer(setPlace, """{"success":false,"message":"no","location_display":""}""")
            type("input_agent_settings_search", "Par")
            press(parisItem)
            until("another outcome") { "txt_agent_settings_place_not_saved" in this }
            type("input_agent_settings_search", "Pari")
            until("the places") { parisItem in this }
        }
        val modes = agent.asked.count { it.what == mode }
        agent.answer(mode, data(status("client")))
        agent.answer(place, held("Nice"))
        visit {
            untilText("txt_agent_settings_mode_now", "The AI assistant is set to: Client")
            untilText("state_agent_settings_place_state__populated", "Nice, France")
            for (tag in listOf("txt_agent_settings_mode_unknown", "txt_agent_settings_place_not_saved", "state_agent_settings_places_state", parisItem)) {
                assertFalse(tag in this, "$tag of the last visit")
            }
            assertEquals("", this["input_agent_settings_search"])
            assertEquals(modes + 1, agent.asked.count { it.what == mode })
        }
    }

    // ── Set up the AI assistant again ────────────────────────────────────────

    // csd-case: CSD-022 rerun_setup=failed
    @Test
    fun settingsThatCouldNotBeClearedAreSaidUnderTheButton() {
        // A directory that holds something can't be deleted as a file.
        File(home, ".env/kept").apply { parentFile.mkdirs(); writeText("x") }
        var opened = 0
        visit(onResetSetup = { opened++ }) {
            press("btn_rerun_setup")
            until("the question") { "sheet_agent_settings_rerun_confirm" in this }
            // This is a computer: the app ends itself and nothing starts it again, so the question says so. That setup opens
            // then is so because the button is drawn only where it does (the next test).
            assertEquals("The app closes first. Setup opens when you start CIRIS again.", this["sheet_agent_settings_rerun_confirm__note"])
            press("btn_reset_confirm")
            untilText("txt_agent_settings_reset_not_done", "The AI assistant's settings couldn't be cleared, so setup didn't open. Try again.")
            assertEquals(0, opened, "setup opened over settings that are still there")
            assertTrue(File(home, ".env/kept").exists())

            press("btn_rerun_setup")
            until("the question again") { "sheet_agent_settings_rerun_confirm" in this }
            assertFalse("txt_agent_settings_reset_not_done" in this, "the last outcome beside a new press")
            press("btn_reset_cancel")
            until("no question") { "sheet_agent_settings_rerun_confirm" !in this }
            assertEquals(0, opened)
        }
    }

    /**
     * It clears a file on this device and starts the app again, and the assistant's steps then open for its signed-in owner:
     * with another device's CIRIS open it would be the wrong assistant's.
     */
    @Test
    fun itIsNotOfferedWithoutASessionNorForAnotherDevicesAssistant() {
        fun notOffered(why: String, signedIn: Boolean) = visit(signedIn = signedIn) {
            settled()
            assertTrue("btn_llm_settings" in this, "the AI assistant's part of the page is drawn")
            assertFalse("btn_rerun_setup" in this, why)
        }
        notOffered("nobody's session is open", signedIn = false)
        api.updateBaseUrl(agent.url.replace("127.0.0.1", "127.1"))
        notOffered("the assistant shown is another device's", signedIn = true)
    }

    /** CIRISApp can't be drawn here, so what it does is read in its source: the mark opens the owner's steps, and both ways out drop it. */
    @Test
    fun theAppOpensTheStepsThatWereAskedForAndForgetsThatWhenTheyEnd() {
        val app = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin")
            .map { File(it, "ai/ciris/mobile/shared/CIRISApp.kt") }.first { it.exists() }.readText()
        val page = app.substringAfter("            Screen.Settings -> {\n                SettingsScreen(\n").substringBefore("\n                )")
        assertTrue("signedIn = currentAccessToken != null," in page && "setupViewModel.beginForOwner()" in page, page)
        val opening = app.substringAfter("if (!assistantSetupDue.isDue()) return@LaunchedEffect").substringBefore("\n    }")
        assertTrue("setupViewModel.beginForOwner()" in opening && "currentScreen = Screen.Setup" in opening, opening)
        for (end in listOf("onLeave = {", "onSetupComplete = { session ->")) {
            // A call has an `onLeave` too.
            assertTrue(app.split(end).drop(1).any { "assistantSetupDue.done()" in it.lineSequence().take(3).joinToString("\n") }, end)
        }
    }
}
