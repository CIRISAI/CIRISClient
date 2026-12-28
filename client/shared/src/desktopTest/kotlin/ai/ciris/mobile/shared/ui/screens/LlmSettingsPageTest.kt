package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ScriptedAssistant
import ai.ciris.mobile.shared.platform.DebugLogBuffer
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.LLMSettingsViewModel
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
 * **The AI model settings page over the AI assistant's answers** (CSD-021; CIRISClient#690, #706, #629, #80): the real
 * page, its two view models and the real client, against an assistant that answers by a script. It is read and pressed
 * through the tags a driver sees.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LlmSettingsPageTest {
    private val prefs = Preferences.userRoot().node("ai/ciris/test-llm-settings-${UUID.randomUUID()}")
    private val home = File(System.getProperty("java.io.tmpdir"), "ciris-llm-settings-${UUID.randomUUID()}")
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
    private val owner = "GET /v1/auth/owner-hint"
    private val adapters = "GET /v1/system/adapters"
    private val bus = "GET /v1/system/llm/status"
    private val providers = "GET /v1/system/llm/providers"
    private val hostedOff = "POST /v1/system/llm/ciris-services/disable"
    private val hostedOn = "POST /v1/system/llm/ciris-services/enable"
    private val add = "POST /v1/system/llm/providers"
    private val models = "POST /v1/setup/list-models"
    private val search = "POST /v1/setup/discover-local-llm"

    private val meta = """"metadata":{"timestamp":"2026-12-24T08:00:00Z","request_id":"r","duration_ms":1}"""
    private fun data(json: String) = """{"data":$json,$meta}"""
    private fun disabled(yes: Boolean) = data("""{"disabled":$yes,"message":"CIRIS hosted services"}""")
    private fun provider(name: String, breaker: String = "closed", requests: Int = 0) =
        """{"name":"$name","healthy":${breaker == "closed"},"enabled":true,"priority":"normal",
            "metrics":{"total_requests":$requests,"average_latency_ms":120.0},"circuit_breaker":{"state":"$breaker"}}"""
    private fun providerList(vararg rows: String) = data("""{"providers":[${rows.joinToString()}],"total_count":${rows.size}}""")
    private fun adapter(id: String, services: String) =
        """{"adapter_id":"$id","adapter_type":"mobile_local_llm","is_running":true,"loaded_at":"2026-12-24T08:00:00Z",
            "services_registered":[$services]}"""

    /** The person's own server answers, hosted AI is allowed, and the owner signs in with a password. */
    private fun healthy() {
        agent.answer(config, """{"data":{"llm_provider":"openai","llm_model":"gpt-4o","llm_base_url":"https://api.openai.com/v1","llm_api_key_set":true}}""")
        agent.answer(hosted, disabled(false))
        agent.answer(owner, """{"owner_hint":{"auth_type":"password"}}""")
        agent.answer(adapters, data("""{"adapters":[${adapter("phone_llm", "\"LLM\"")},${adapter("weather", "\"TOOL\"")}],"total_count":2,"running_count":2}"""))
        agent.answer(bus, data("""{"distribution_strategy":"round_robin","total_requests":10,"average_latency_ms":120.0,"error_rate":0.1,
            "providers_total":2,"providers_available":1,"circuit_breakers_closed":1,"circuit_breakers_open":1,"uptime_seconds":3700}"""))
        agent.answer(providers, providerList(provider("local_primary", requests = 3), provider("groq_byok", breaker = "open")))
    }

    private fun googleOwner() = agent.answer(owner, """{"owner_hint":{"auth_type":"oauth","oauth_provider":"google"}}""")
    private fun onTheProxy() = agent.answer(
        config, """{"data":{"llm_provider":"openai","llm_model":"m","llm_base_url":"https://proxy1.ciris-services-1.ai/v1","llm_api_key_set":true}}""",
    )

    private inner class Page(val scene: SkillsScene, val storage: SecureStorage) {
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
        fun open(section: String) {
            press("btn_llm_settings_toggle_$section")
            scene.frames(40)
        }
        fun settled() = until("every read") {
            this["state_llm_settings_config_state"] !in listOf(null, "idle", "loading") && this["state_llm_settings_status"] !in listOf(null, "idle", "loading")
        }
    }

    private fun page(check: Page.() -> Unit) {
        val api = CIRISApiClient(agent.url, "tok")
        val storage = SecureStorage(home, home) { prefs }
        val settings = SettingsViewModel(storage, api, EnvFileUpdater(home)).also { made += it }
        val llm = LLMSettingsViewModel(api).also { made += it }
        SkillsScene(520, 6000) {
            FirstRunKit.Themed { LLMSettingsScreen(settings, llm, api, storage, onNavigateBack = {}) }
        }.use { Page(it, storage).check() }
    }

    // ── What the bus says of itself ──────────────────────────────────────────

    /** What stands under [label] in the overview. */
    private fun Page.under(label: String): String = scene.words().let { it[it.indexOf(FirstRunKit.english.getString(label)) + 1] }

    /** "0 of 0 healthy", an uptime of 0 seconds and "Healthy" were drawn of an answer that said none of it. */
    @Test
    fun aNumberTheAnswerLeftOutIsNotDrawnAsZero() {
        val figures = listOf("mobile.llm_settings_providers", "mobile.llm_average_time", "mobile.llm_error_rate", "mobile.system_uptime")
        page {
            untilText("state_llm_settings_status", "populated")
            assertEquals(listOf("120 ms", "10.0%"), figures.subList(1, 3).map { under(it) })
            assertTrue(figures.none { under(it) == NOT_READ }, "every number came: ${scene.words()}")
            assertTrue("1 paused" in scene.words(), "one breaker is open, whatever the answer says of the others: ${scene.words()}")
        }
        agent.answer(bus, data("""{"distribution_strategy":"round_robin","providers_total":2,"circuit_breakers_open":0}"""))
        FirstRunKit.registered.clear()
        page {
            untilText("state_llm_settings_status", "populated")
            assertEquals(List(4) { NOT_READ }, figures.map { under(it) }, "${scene.words()}")
            assertFalse(FirstRunKit.english.getString("mobile.llm_circuit_closed") in scene.words(), "whether one is being tried again was not said")
        }
    }

    // ── Removing, and hosted AI off (#690) ───────────────────────────────────

    // csd-case: CSD-021 remove_provider=done
    @Test
    fun aProviderIsAskedAboutBeforeItIsRemovedWhateverItsName() = page {
        agent.answer("DELETE /v1/system/llm/providers/groq_byok", data("""{"success":true,"provider_name":"groq_byok","message":"gone"}"""))
        open("providers")
        untilText("state_llm_settings_providers_state", "populated")
        press("btn_llm_settings_remove_provider.groq_byok")
        until("the question") { "sheet_llm_settings_remove_provider_sheet" in this }
        assertEquals(emptyList(), agent.writes(), "one press removed it")
        assertTrue("groq_byok" in this["llm_settings_remove_provider_sheet_fact_1"].orEmpty(), "the sheet says which: ${this["llm_settings_remove_provider_sheet_fact_1"]}")

        press("btn_llm_settings_remove_provider_sheet_cancel")
        until("no question") { "sheet_llm_settings_remove_provider_sheet" !in this }
        assertEquals(emptyList(), agent.writes())

        press("btn_llm_settings_remove_provider.groq_byok")
        press("btn_llm_settings_remove_provider_sheet_confirm")
        until("the removal") { agent.writes().isNotEmpty() }
        until("the list read again") { agent.asked.count { it.what == providers } >= 2 }
        assertEquals(listOf("DELETE /v1/system/llm/providers/groq_byok"), agent.writes(), "sent once")
    }

    // The AI assistant keeps the settings and the key of a provider that setup made, and has it again after its next start;
    // `local_primary` alone loses what it was made from, and not a key a person typed (persistence/llm_providers.py).
    // csd-case: CSD-021 providers=ok
    @Test
    fun theSheetSaysWhatStaysOfAProviderThatSetupMade() {
        val names = listOf("local_primary", "openai_primary", "ciris_primary", "groq_byok")
        agent.answer(providers, providerList(*names.map { provider(it) }.toTypedArray()))
        page {
            open("providers")
            val said = names.associateWith { name ->
                press("btn_llm_settings_remove_provider.$name")
                until("the question") { "llm_settings_remove_provider_sheet_fact_2" in this }
                val effect = this["llm_settings_remove_provider_sheet_fact_2"].orEmpty()
                press("btn_llm_settings_remove_provider_sheet_cancel")
                until("no question") { "sheet_llm_settings_remove_provider_sheet" !in this }
                effect
            }
            for (name in listOf("openai_primary", "ciris_primary")) {
                val effect = said.getValue(name)
                assertTrue("stay saved" in effect && "comes back when the AI assistant restarts" in effect && "deleted" !in effect, "$name: $effect")
            }
            val local = said.getValue("local_primary")
            assertTrue("If it has a key, that key stays saved" in local && "comes back only if you set up" in local && "deleted" !in local, local)
            assertTrue("its key are deleted" in said.getValue("groq_byok"), "one that was added is deleted: ${said["groq_byok"]}")
            assertTrue("comes back" !in said.getValue("groq_byok"), "and nothing is said of a return: ${said["groq_byok"]}")
            assertEquals(emptyList(), agent.writes())
        }
    }

    // csd-case: CSD-021 hosted=ok
    // csd-case: CSD-021 hosted_off=done
    @Test
    fun turningHostedAiOffLeavesThePersonsOwnProviderAlone() = page {
        agent.answer(hostedOff, disabled(true))
        open("advanced")
        press("btn_llm_settings_switch_off")
        until("the question") { "btn_confirm_disable_ciris" in this }
        assertEquals(emptyList(), agent.writes())
        agent.answer(hosted, disabled(true))
        press("btn_confirm_disable_ciris")
        untilText("txt_llm_settings_switch_state", "Disabled")
        assertEquals(listOf(hostedOff), agent.writes(), "the one route, and no provider removed by name")
    }

    // The configuration is read when the page opens, and turning hosted AI off doesn't ask it again.
    // csd-case: CSD-021 hosted_off_card=done
    // csd-case: CSD-021 hosted_on_card=done
    @Test
    fun nothingSaysThatRequestsGoThroughCirisOnceHostedAiIsOff() {
        googleOwner()
        onTheProxy()
        agent.answer(providers, providerList(provider("ciris_primary", requests = 3)))
        agent.answer(hostedOff, disabled(true))
        agent.answer(hostedOn, disabled(false))
        page {
            open("providers")
            untilText("txt_llm_settings_hosted_card_state", "Using CIRIS AI Proxy")
            untilText("txt_llm_settings_mode_line", "CIRIS Proxy")
            assertEquals("Your AI requests are routed through CIRIS proxy services.", this["txt_llm_settings_proxy_line"])

            agent.answer(hosted, disabled(true))
            agent.answer(providers, providerList())
            press("btn_llm_settings_hosted_off_card")
            untilText("txt_llm_settings_hosted_card_state", "Disabled")
            untilText("state_llm_settings_providers_state", "empty")
            assertEquals("BYOK", this["txt_llm_settings_mode_line"])
            assertFalse("txt_llm_settings_proxy_line" in this)
            assertEquals(1, agent.asked.count { it.what == config }, "this test can see the fault")

            // Allowed again, and registered at the AI assistant's next start: until then CIRIS serves nothing.
            agent.answer(hosted, disabled(false))
            press("btn_llm_settings_hosted_on_card")
            untilText("txt_llm_settings_hosted_card_state", "Enabled")
            untilText("state_llm_settings_providers_state", "empty")
            assertFalse("txt_llm_settings_proxy_line" in this)
        }
    }

    // csd-case: CSD-021 hosted_off_card=done
    @Test
    fun theHostedCardsDisableSendsTheSameOneRoute() = page {
        onTheProxy()
        agent.answer(hostedOff, disabled(true))
        open("providers")
        press("btn_llm_settings_hosted_off_card")
        until("the write") { agent.writes().isNotEmpty() }
        until("read again") { agent.asked.count { it.what == providers } >= 2 }
        assertEquals(listOf(hostedOff), agent.writes())
    }

    // ── Hosted AI, on again (#629 point 7) and what is said of it ────────────

    // csd-case: CSD-021 hosted_on=done
    @Test
    fun turnedBackOnIsTakenAsDoneAndReadAgain() = page {
        googleOwner()
        agent.answer(hosted, disabled(true))
        agent.answer(hostedOn, disabled(false))
        open("advanced")
        until("the switch") { "btn_llm_settings_switch_on" in this }
        assertTrue("txt_llm_settings_restart_line" in this, "it says when it applies")
        agent.answer(hosted, disabled(false))
        press("btn_llm_settings_switch_on")
        until("on again") { "btn_llm_settings_switch_off" in this }
        assertEquals(listOf(hostedOn), agent.writes())
        assertFalse("txt_llm_settings_adv_said_line" in this, "an applied one is no failure: ${this["txt_llm_settings_adv_said_line"]}")
    }

    // Beside a person's own provider the AI assistant registers hosted AI too, and picks among both.
    // csd-case: CSD-021 hosted=ok
    // csd-case: CSD-021 providers=ok
    // csd-case: CSD-021 providers=failed
    @Test
    fun hostedAiIsCalledUnusedOnlyWhereTheListHoldsNoneOfIt() {
        val own = provider("openai_compatible_primary", requests = 1)
        for ((what, listed, line) in listOf(
            Triple("hosted AI beside the person's own", providerList(own, provider("ciris_proxy_fallback", requests = 9)), "Enabled"),
            Triple("only their own", providerList(own), "CIRIS hosted AI is allowed, but not in use: your own provider answers."),
            Triple("none", providerList(), "Enabled"),
            Triple("not answered", null, "Enabled"),
        )) {
            FirstRunKit.registered.clear()
            if (listed == null) agent.answer(providers, """{"detail":"LLM bus not available"}""", status = 503) else agent.answer(providers, listed)
            page {
                settled()
                open("providers"); open("advanced")
                until("the list, $what") { this["state_llm_settings_providers_state"] !in listOf(null, "idle", "loading") }
                until("the switch, $what") { "txt_llm_settings_switch_state" in this }
                assertEquals(line, this["txt_llm_settings_switch_state"], what)
            }
        }
    }

    // csd-case: CSD-021 providers=ok
    @Test
    fun requestsAreSaidToGoThroughCirisOnlyWhileNoOtherProviderIsThere() {
        onTheProxy()
        agent.answer(providers, providerList(provider("ciris_primary"), provider("groq_byok")))
        page {
            open("providers")
            untilText("txt_llm_settings_hosted_card_state", "Using CIRIS AI Proxy")
            until("the list") { "row_llm_settings_provider.groq_byok" in this }
            assertFalse("txt_llm_settings_proxy_line" in this, "some of them go to the other one")
        }
    }

    // The bus looks a priority up by another name than it keeps it under, so any provider can be picked (CIRISClient#706).
    // csd-case: CSD-021 providers=ok
    @Test
    fun aPriorityIsSaidToBeKeptAndNotFollowedAndNoRowCarriesOne() = page {
        open("providers")
        until("the list") { "row_llm_settings_provider.groq_byok" in this }
        assertFalse("Standard" in scene.words(), "a row says where its provider stands: ${scene.words()}")
        open("advanced")
        until("the menus") { "btn_llm_settings_priority_menu.groq_byok" in this }
        assertEquals(
            "Your AI assistant saves the priority you set here, but doesn't follow it yet: any of these providers can get your messages.",
            this["txt_llm_settings_order_line"],
        )
        assertEquals(2, scene.words().count { it == "Standard" }, "each menu names what is kept")
    }

    // csd-case: CSD-021 hosted=failed
    @Test
    fun theSwitchIsDrawnFromAnAnswerOnly() {
        // The status was not answered: no switch, no word for it, no button.
        agent.answer(hosted, """{"detail":"AI service unavailable."}""", status = 503)
        onTheProxy()
        page {
            settled()
            open("advanced"); open("providers")
            until("the failure") { agent.asked.any { it.what == hosted } }
            scene.frames(20)
            for (tag in listOf("btn_llm_settings_switch_off", "btn_llm_settings_switch_on", "txt_llm_settings_switch_state", "btn_llm_settings_hosted_off_card")) {
                assertFalse(tag in this, "$tag is drawn from no answer")
            }
        }
    }

    // csd-case: CSD-021 owner=ok
    // csd-case: CSD-021 owner=failed
    @Test
    fun anOwnerWhoSignsInWithAPasswordIsToldWhyItCantBeTurnedOn() {
        agent.answer(hosted, disabled(true))
        page {
            open("advanced")
            until("the reason") { "btn_llm_settings_switch_on__reason" in this }
            assertFalse(TestAutomation.triggerClick("btn_llm_settings_switch_on"), "off, for the driver too")
            assertFalse("txt_llm_settings_restart_line" in this)
        }
        // Not known how they sign in: no switch that is greyed with nothing said.
        FirstRunKit.registered.clear()
        agent.answer(owner, """{"detail":"x"}""", status = 503)
        page {
            open("advanced")
            untilText("txt_llm_settings_switch_state", "Disabled")
            assertFalse("btn_llm_settings_switch_on" in this)
        }
    }

    // ── The reads ────────────────────────────────────────────────────────────

    // csd-case: CSD-021 config=ok
    @Test
    fun everySectionIsDrawnWhileTheConfigurationIsStillAsked() {
        val held = CountDownLatch(1)
        agent.answer(config, """{"data":{"llm_provider":"openai","llm_model":"gpt-4o","llm_api_key_set":true}}""", held = held)
        page {
            untilText("state_llm_settings_status", "populated")
            assertEquals("loading", this["state_llm_settings_config_state"])
            assertTrue("state_llm_settings_config_state__loading" in this)
            for (card in listOf("overview", "adapters_section", "providers_section", "add_section", "advanced_section", "auth")) {
                assertTrue("card_llm_settings_$card" in this, "$card waits for the configuration")
            }
            assertFalse("txt_llm_settings_mode_line" in this, "which of the two it is isn't known yet")
            held.countDown()
            untilText("txt_llm_settings_mode_line", "BYOK")
        }
    }

    // csd-case: CSD-021 config=failed
    @Test
    fun aConfigurationThatWasNotAnsweredIsNotTakenFromTheEnvFile() {
        File(home, ".env").writeText("OPENAI_API_KEY=\"sk-here\"\nOPENAI_API_BASE=\"https://proxy1.ciris-services-1.ai/v1\"\nLLM_PROVIDER=\"openai\"")
        agent.answer(config, """{"detail":"AI service unavailable."}""", status = 502)
        page {
            untilText("state_llm_settings_config_state", "error")
            assertTrue("state_llm_settings_config_state__error" in this)
            open("providers")
            untilText("state_llm_settings_providers_state", "populated")
            for (tag in listOf("txt_llm_settings_mode_line", "txt_llm_settings_proxy_line", "card_llm_settings_hosted_card")) {
                assertFalse(tag in this, "$tag follows a configuration nobody sent")
            }
        }
    }

    // The assistant settings page says where the AI runs from the same read (CSD-022, #703).
    // csd-case: CSD-022 config=failed
    @Test
    fun theAssistantSettingsPageTakesNoRouteFromTheEnvFileEither() {
        File(home, ".env").writeText("OPENAI_API_KEY=\"sk-here\"\nOPENAI_API_BASE=\"https://proxy1.ciris-services-1.ai/v1\"\nLLM_PROVIDER=\"openai\"")
        agent.answer(config, """{"detail":"AI service unavailable."}""", status = 502)
        val api = CIRISApiClient(agent.url, "tok")
        val storage = SecureStorage(home, home) { prefs }
        val settings = SettingsViewModel(storage, api, EnvFileUpdater(home)).also { made += it }
        SkillsScene(520, 4000) {
            FirstRunKit.Themed { SettingsScreen(settings, api, storage, onNavigateBack = {}, onLogout = {}, onResetSetup = {}) }
        }.use { scene ->
            Page(scene, storage).run {
                until("the failure in its own section") { "state_agent_settings_ai_config__error" in this }
                assertTrue("btn_llm_settings" in this, "the way to the AI model settings stays")
                assertFalse("txt_agent_settings_ai_route" in this, "a route nobody sent: ${this["txt_agent_settings_ai_route"]}")
            }
        }
    }

    // csd-case: CSD-021 bus=failed
    @Test
    fun aBusThatWasNotAnsweredHasNoFiguresAndNoStrategy() {
        agent.answer(bus, """{"detail":"LLM bus not available"}""", status = 503)
        page {
            untilText("state_llm_settings_status", "error")
            assertTrue("state_llm_settings_status__error" in this)
            open("advanced")
            until("the breakers") { "txt_llm_settings_breaker.groq_byok" in this }
            assertFalse("txt_llm_settings_strategy_now" in this, "no strategy is marked")
            assertFalse("btn_llm_settings_pick_strategy.round_robin" in this)
        }
    }

    // csd-case: CSD-021 bus=ok
    // csd-case: CSD-021 set_strategy=done
    @Test
    fun theStrategyIsTheOneTheBusAnswered() = page {
        agent.answer("PUT /v1/system/llm/distribution", data("""{"success":true,"previous_strategy":"round_robin","new_strategy":"random","message":"m"}"""))
        open("advanced")
        until("the strategy") { "txt_llm_settings_strategy_now" in this }
        assertEquals("Round Robin", this["txt_llm_settings_strategy_now"])
        press("btn_llm_settings_pick_strategy.random")
        until("the write") { agent.writes().isNotEmpty() }
        assertEquals(listOf("PUT /v1/system/llm/distribution"), agent.writes())
        assertTrue("random" in agent.bodies("PUT /v1/system/llm/distribution").single())
    }

    @Test
    fun noneIsSaidOnlyOfAnAnswerWithNone() {
        val held = CountDownLatch(1)
        agent.answer(providers, providerList(), held = held)
        agent.answer(adapters, data("""{"adapters":[${adapter("weather", "\"TOOL\"")}],"total_count":1,"running_count":1}"""), held = held)
        page {
            open("adapters"); open("providers")
            untilText("state_llm_settings_providers_state", "loading")
            assertEquals("loading", this["state_llm_settings_adapters_state"])
            assertFalse("state_llm_settings_providers_state__empty" in this || "state_llm_settings_adapters_state__empty" in this, "none is said before an answer")
            held.countDown()
            untilText("state_llm_settings_providers_state", "empty")
            untilText("state_llm_settings_adapters_state", "empty")
            assertTrue("state_llm_settings_providers_state__empty" in this && "state_llm_settings_adapters_state__empty" in this)
        }
    }

    // csd-case: CSD-021 providers=failed
    @Test
    fun aListThatWasNotAnsweredIsNoEmptyList() {
        agent.answer(providers, """{"detail":"LLM bus not available"}""", status = 503)
        page {
            open("providers")
            untilText("state_llm_settings_providers_state", "error")
            assertTrue("state_llm_settings_providers_state__error" in this)
            assertFalse("state_llm_settings_providers_state__empty" in this)
        }
    }

    // ── Adapters: the list was always empty, because what each registers was dropped on the way ──

    // csd-case: CSD-021 adapters=ok
    // csd-case: CSD-021 remove_adapter=refused
    @Test
    fun anAdapterThatBringsAModelIsListedAndAskedAboutBeforeItIsRemoved() = page {
        agent.answer("DELETE /v1/system/adapters/phone_llm", data("""{"success":false,"adapter_id":"phone_llm","adapter_type":"mobile_local_llm","error":"Still answering."}"""))
        open("adapters")
        until("the adapter") { "row_llm_settings_adapter.phone_llm" in this }
        assertFalse("row_llm_settings_adapter.weather" in this, "only those that bring a model")
        press("btn_llm_settings_remove_adapter.phone_llm")
        until("the question") { "sheet_llm_settings_remove_adapter_sheet" in this }
        assertEquals(emptyList(), agent.writes(), "one press removed it")
        press("btn_llm_settings_remove_adapter_sheet_confirm")
        until("the answer's no") { "txt_llm_settings_said_line" in this }
        assertEquals(listOf("DELETE /v1/system/adapters/phone_llm"), agent.writes())
        assertTrue(this["txt_llm_settings_said_line"].orEmpty().startsWith("The AI assistant didn't do this"), "${this["txt_llm_settings_said_line"]}")
        until("the list read again") { agent.asked.count { it.what == adapters } >= 2 }
    }

    // ── What a write came to ─────────────────────────────────────────────────

    // csd-case: CSD-021 reset_breaker=refused
    // csd-case: CSD-021 reset_breaker=failed
    @Test
    fun aNoAndNoAnswerAreSaidApartAndTheListIsReadAgain() = page {
        val reset = "POST /v1/system/llm/providers/groq_byok/circuit-breaker/reset"
        agent.answer(reset, """{"detail":"Provider 'groq_byok' has no circuit breaker yet"}""", status = 404)
        open("advanced")
        press("btn_llm_settings_reset.groq_byok")
        until("the no") { "txt_llm_settings_adv_said_line" in this }
        val no = this["txt_llm_settings_adv_said_line"].orEmpty()
        assertTrue(no.startsWith("The AI assistant didn't do this") && "404" !in no && "HTTP" !in no, no)
        until("the list read again") { agent.asked.count { it.what == providers } >= 2 }

        agent.answer(reset, """{"detail":"Internal Server Error"}""", status = 500)
        until("the row again") { "btn_llm_settings_reset.groq_byok" in this }
        press("btn_llm_settings_reset.groq_byok")
        untilText("txt_llm_settings_adv_said_line", "No answer: it isn't known whether this was done.")
        until("the list read again") { agent.asked.count { it.what == providers } >= 3 }
        assertEquals(listOf(reset, reset), agent.writes(), "one press, one request")
    }

    // ── A server on the network ──────────────────────────────────────────────

    private fun servers(vararg rows: String, error: String? = null) =
        """{"data":{"servers":[${rows.joinToString()}],"total_count":${rows.size},"discovery_methods":["localhost"],"error":${error?.let { "\"$it\"" } ?: "null"}}}"""
    private fun server(id: String, vararg names: String) =
        """{"id":"$id","label":"Ollama $id","url":"http://10.0.0.2:11434/v1","server_type":"ollama","model_count":${names.size},"models":[${names.joinToString { "\"$it\"" }}]}"""

    // csd-case: CSD-021 discovery=failed
    @Test
    fun noServersIsSaidOnlyAfterASearchThatAnsweredWithNone() = page {
        open("add")
        untilText("state_llm_settings_discovery_state", "idle")
        assertFalse("state_llm_settings_discovery_state__empty" in this, "nothing was searched yet")

        // The assistant answers a scan that broke with 200 and the reason in `error`.
        agent.answer(search, servers(error = "[Errno 101] Network is unreachable"))
        press("btn_llm_settings_discover")
        untilText("state_llm_settings_discovery_state", "error")
        assertTrue("state_llm_settings_discovery_state__error" in this)
        assertFalse("Errno" in this["state_llm_settings_discovery_state__error"].orEmpty(), "in words, not the scan's own")

        agent.answer(search, """{"detail":"x"}""", status = 500)
        press("btn_llm_settings_discover")
        until("the second search") { agent.bodies(search).size == 2 && this["state_llm_settings_discovery_state"] == "error" }

        agent.answer(search, servers())
        press("btn_llm_settings_discover")
        untilText("state_llm_settings_discovery_state", "empty")
        assertTrue("state_llm_settings_discovery_state__empty" in this)
    }

    // csd-case: CSD-021 discovery=ok
    // csd-case: CSD-021 add_server=done
    @Test
    fun aServerThatWasFoundIsAddedWithTheModelPickedAndGetsNoKey() {
        File(home, ".env").writeText("OPENAI_API_KEY=\"sk-of-this-computer\"")
        agent.answer(search, servers(server("a", "llama3:8b", "qwen/2.5")))
        agent.answer(add, data("""{"success":true,"provider_name":"Ollama_a","provider_id":"local","base_url":"u","priority":"fallback","message":"m"}"""))
        page {
            open("add")
            press("btn_llm_settings_discover")
            until("the server") { "row_llm_settings_server.a" in this }
            press("btn_llm_settings_select_server.a")
            press("btn_llm_settings_add_server_pick.a")
            press("opt_llm_settings_server_model.qwen_2.5")
            press("btn_llm_settings_picker_add")
            until("the write") { add in agent.writes() }
            assertEquals(listOf(search, add), agent.writes(), "nothing is asked of a server, or sent to it, by finding it or pressing it")
            assertTrue("qwen/2.5" in agent.bodies(add).single(), agent.bodies(add).single())
            assertTrue(agent.asked.none { "sk-of-this-computer" in it.body }, "a key the person gave another provider went out")
        }
    }

    // ── A cloud provider ─────────────────────────────────────────────────────

    private fun listed(source: String, vararg ids: String, error: String? = null) =
        """{"data":{"provider":"p","models":[${ids.joinToString { """{"id":"$it","display_name":"$it","ciris_compatible":true,"ciris_recommended":false}""" }}],
            "total_count":${ids.size},"source":"$source","error":${error?.let { "\"$it\"" } ?: "null"}}}"""

    // csd-case: CSD-021 check=ok
    // csd-case: CSD-021 add_cloud=done
    @Test
    fun aProviderIsAddedWithAModelAndAtItsOwnAddress() = page {
        val key = "sk-typed-${UUID.randomUUID()}"
        agent.answer(add, data("""{"success":true,"provider_name":"mistral_byok","provider_id":"mistral","base_url":"u","priority":"fallback","message":"m"}"""))
        agent.answer(models, listed("live", "mistral-large"))
        open("add")
        press("btn_llm_settings_cloud_toggle")
        type("opt_llm_settings_cloud_type", "mistral")
        assertFalse("btn_llm_settings_add_cloud" in this || "btn_llm_settings_check" in this, "nothing to check or to add without a key")
        type("input_llm_settings_cloud_key", key)
        until("Add's reason") { "btn_llm_settings_add_cloud__reason" in this }
        assertFalse(TestAutomation.triggerClick("btn_llm_settings_add_cloud"), "the assistant refuses a provider without a model")
        press("btn_llm_settings_check")
        untilText("txt_llm_settings_check_result", "live")
        assertTrue("https://api.mistral.ai/v1" in agent.bodies(models).single(), "the key goes to the provider it is for: ${agent.bodies(models).single().replace(key, "KEY")}")
        until("no reason left") { "btn_llm_settings_add_cloud__reason" !in this }
        press("btn_llm_settings_add_cloud")
        until("the write") { add in agent.writes() }
        val sent = agent.bodies(add).single()
        assertTrue("mistral-large" in sent && "https://api.mistral.ai/v1" in sent && key in sent, sent.replace(key, "KEY"))
        until("the form is closed") { "input_llm_settings_cloud_key" !in this }
        assertTrue(DebugLogBuffer.entries.value.none { key in it.message }, "the key is in the app's log")
        assertTrue(FirstRunKit.registered.values.none { key in it.text.orEmpty() }, "the key is in the page's text")
    }

    @Test
    fun aVerdictGoesWithTheKeyItWasAbout() = page {
        agent.answer(models, listed("static", "gpt-4o", error = "Live query failed: AuthenticationError: Incorrect API key provided: sk-wr***ng. Showing cached model data."))
        open("add")
        press("btn_llm_settings_cloud_toggle")
        type("input_llm_settings_cloud_key", "sk-wrong")
        press("btn_llm_settings_check")
        untilText("txt_llm_settings_check_result", "cached")
        assertTrue("opt_llm_settings_cloud_model" in this)
        type("input_llm_settings_cloud_key", "sk-another")
        until("no verdict on a key that was not checked") { "txt_llm_settings_check_result" !in this }
        assertFalse("opt_llm_settings_cloud_model" in this)
        assertTrue("btn_llm_settings_check" in this, "and it can be checked")
        agent.answer(models, listed("static", "gpt-4o", error = "Incorrect API key provided: sk-an***er"))
        press("btn_llm_settings_check")
        untilText("txt_llm_settings_check_result", "cached")
        for (said in listOf("sk-wr***ng", "sk-an***er")) {
            assertTrue(DebugLogBuffer.entries.value.none { said in it.message }, "what the provider said of the key is in the app's log: $said")
        }
    }

    // csd-case: CSD-021 check=failed
    @Test
    fun aProviderThatListsNothingDidAnswer() = page {
        agent.answer(models, listed("live"))
        open("add")
        press("btn_llm_settings_cloud_toggle")
        type("input_llm_settings_cloud_key", "sk-x")
        press("btn_llm_settings_check")
        untilText("txt_llm_settings_check_result", "none")
        assertFalse("txt_llm_settings_check_failed" in this)
        agent.answer(models, """{"detail":"x"}""", status = 500)
        press("btn_llm_settings_check")
        until("the failure") { "txt_llm_settings_check_failed" in this }
        assertFalse("txt_llm_settings_check_result" in this)
    }
}
