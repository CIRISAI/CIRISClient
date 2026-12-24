package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ScriptedAssistant
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.CLOUD_PROVIDERS
import ai.ciris.mobile.shared.viewmodels.LLMSettingsViewModel
import ai.ciris.mobile.shared.viewmodels.SettingsViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.File
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * **Every word of the AI model settings is the bundle's** (CSD-021; CIRISClient#706): the page as it opens, in every state its
 * parts have and in each of its questions, drawn with a bundle in which no sentence has a Latin letter and over an AI
 * assistant whose own words have none either. A Latin word left on the page is written in code.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LlmSettingsWordsTest {
    private val prefs = Preferences.userRoot().node("ai/ciris/test-llm-words-${UUID.randomUUID()}")
    private val home = File(System.getProperty("java.io.tmpdir"), "ciris-llm-words-${UUID.randomUUID()}")
    private val made = mutableListOf<ViewModel>()
    private val agent = ScriptedAssistant()
    private lateinit var bundle: NoLatinBundle

    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); home.mkdirs(); FirstRunKit.arm(); bundle = NoLatinBundle() }
    @AfterTest fun disarm() {
        FirstRunKit.disarm(); bundle.close(); stopViewModels(made); Dispatchers.resetMain(); agent.close()
        runCatching { prefs.removeNode(); prefs.flush() }
        home.deleteRecursively()
    }

    private val config = "GET /v1/setup/config"
    private val hosted = "GET /v1/system/llm/ciris-services/status"
    private val owner = "GET /v1/auth/owner-hint"
    private val adapters = "GET /v1/system/adapters"
    private val bus = "GET /v1/system/llm/status"
    private val providers = "GET /v1/system/llm/providers"
    private val models = "POST /v1/setup/list-models"
    private val search = "POST /v1/setup/discover-local-llm"
    private val reset = "POST /v1/system/llm/providers/2/circuit-breaker/reset"

    private fun data(json: String) = """{"data":$json,"metadata":{"timestamp":"2026-12-24T08:00:00Z","request_id":"r","duration_ms":1}}"""
    private fun provider(name: String, priority: String, breaker: String = "closed", limited: Boolean = false, enabled: Boolean = true, healthy: Boolean = breaker == "closed") =
        """{"name":"$name","healthy":$healthy,"enabled":$enabled,"priority":"$priority",
            "metrics":{"total_requests":3,"average_latency_ms":120.0,"is_rate_limited":$limited},"circuit_breaker":{"state":"$breaker"}}"""
    private fun ownerIs(how: String) = agent.answer(owner, """{"owner_hint":$how}""")

    /** What the page asks as it opens, answered by [held] at the earliest. */
    private fun answered(hostedOff: Boolean = false, proxy: Boolean = false, held: CountDownLatch? = null) {
        val at = if (proxy) "https://proxy1.ciris-services-1.ai/v1" else "http://10.0.0.1/1"
        agent.answer(config, """{"data":{"llm_provider":"openai","llm_model":"30","llm_base_url":"$at","llm_api_key_set":true}}""", held = held)
        agent.answer(hosted, data("""{"disabled":$hostedOff,"message":"31"}"""), held = held)
        agent.answer(adapters, data("""{"adapters":[{"adapter_id":"32","adapter_type":"33","is_running":true,"loaded_at":"2026-12-24T08:00:00Z","services_registered":["LLM"]},
            {"adapter_id":"34","adapter_type":"35","is_running":false,"loaded_at":"2026-12-24T08:00:00Z","services_registered":["LLM"]}],"total_count":2,"running_count":1}"""), held = held)
        agent.answer(bus, data("""{"distribution_strategy":"latency_based","total_requests":10,"average_latency_ms":120.0,"error_rate":0.1,
            "providers_total":6,"providers_available":1,"circuit_breakers_closed":4,"circuit_breakers_open":1,"circuit_breakers_half_open":1,"uptime_seconds":3700}"""), held = held)
        val rows = listOf(
            provider("1", "high"), provider("2", "normal", breaker = "open"), provider("3", "low", breaker = "half_open"),
            provider("4", "critical", limited = true), provider("5", "fallback", enabled = false), provider("local_primary", "fallback", healthy = false),
            provider("openai_primary", "normal"),
        )
        agent.answer(providers, data("""{"providers":[${rows.joinToString()}],"total_count":${rows.size}}"""), held = held)
    }

    /** Everything the page asks, answered with a no or a failure. */
    private fun notAnswered(status: Int, body: String) = listOf(config, hosted, owner, adapters, bus, providers).forEach { agent.answer(it, body, status = status) }

    private val drawn = linkedMapOf<String, List<String>>()

    private inner class Page(val scene: SkillsScene) {
        operator fun get(tag: String): String? = FirstRunKit.registered[tag]?.text
        operator fun contains(tag: String) = tag in FirstRunKit.registered
        fun until(what: String, holds: () -> Boolean) {
            val end = System.currentTimeMillis() + 15_000
            while (!holds()) {
                assertTrue(System.currentTimeMillis() < end, "$what did not come: ${FirstRunKit.registered.mapValues { it.value.text }}\nasked: ${agent.asked.map { it.what }}")
                scene.frames(2)
                Thread.sleep(8)
            }
            scene.frames(3)
        }
        fun untilText(tag: String, text: String) = until("$tag = $text") { this[tag] == text }
        fun press(tag: String) {
            until(tag) { tag in this }
            assertTrue(TestAutomation.triggerClick(tag), "$tag can't be pressed")
            scene.frames(12)
        }
        fun note(what: String) {
            scene.frames(30)
            drawn[what] = scene.words()
        }
        fun openAll() {
            listOf("adapters", "providers", "add", "advanced").forEach { press("btn_llm_settings_toggle_$it") }
            // The last section's header has no name of its own: a finger opens it.
            scene.frames(40)
            scene.tapOn(get("card_llm_settings_auth")!!)
        }
        fun checkKey(key: String, answer: String, status: Int = 200) {
            agent.answer(models, answer, status = status)
            TestAutomation.requestTextInput("input_llm_settings_cloud_key", key, clearFirst = true)
            until("the key typed") { TestAutomation.textInputRequests.value == null }
            press("btn_llm_settings_check")
        }
    }

    private fun page(token: String? = null, steps: Page.() -> Unit) {
        FirstRunKit.registered.clear()
        val api = CIRISApiClient(agent.url, "1")
        val storage = SecureStorage(home, home) { prefs }
        if (token != null) runBlocking { storage.saveAccessToken(token).getOrThrow() }
        val settings = SettingsViewModel(storage, api, EnvFileUpdater(home)).also { made += it }
        val llm = LLMSettingsViewModel(api).also { made += it }
        SkillsScene(520, 9000) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalLocalization provides bundle.manager) { LLMSettingsScreen(settings, llm, api, storage, onNavigateBack = {}) }
            }
        }.use { Page(it).steps() }
    }

    private fun listed(source: String, vararg ids: String, error: String? = null) =
        """{"data":{"provider":"p","models":[${ids.joinToString { """{"id":"$it","display_name":"$it","ciris_compatible":true,"ciris_recommended":${it == ids.first()}}""" }}],
            "total_count":${ids.size},"source":"$source","error":${error?.let { "\"$it\"" } ?: "null"}}}"""

    /** A session whose token says that it ends in [seconds]. */
    private fun sessionFor(seconds: Long): String {
        val ends = System.currentTimeMillis() / 1000 + seconds
        return "1." + Base64.getUrlEncoder().withoutPadding().encodeToString("""{"exp":$ends,"iss":"40"}""".toByteArray()) + ".2"
    }

    /** Names, addresses, the sign of a unit, what a key looks like; and what Material says itself, in the device's language. */
    private val content = CLOUD_PROVIDERS.map { it.name } + listOf("local_primary", "openai_primary", "http://", " ms", "sk-...", "CIRIS", "Close sheet")
    private val shownToken = Regex("""^\S{20}\.\.\.\S{10}$""")

    private fun everyWordIsTheBundles() {
        assertEquals(emptySet(), bundle.notDrawn(drawn), "a page nobody drew")
        assertEquals(emptyMap(), bundle.writtenInCode(drawn.mapValues { (_, said) -> said.filterNot(shownToken::matches) }, content), "English written in code")
    }

    @Test
    fun noWordOfThePageOrOfItsQuestionsIsWrittenInCode() {
        val held = CountDownLatch(1)
        answered(held = held)
        ownerIs("""{"auth_type":"password"}""")
        page {
            openAll()
            untilText("state_llm_settings_providers_state", "loading")
            note("as it opens")
            held.countDown()
            untilText("state_llm_settings_config_state", "populated"); untilText("state_llm_settings_status", "populated"); untilText("state_llm_settings_providers_state", "populated")
            until("the switch") { "btn_llm_settings_switch_off" in this }
            note("answered")

            for (name in listOf("1", "local_primary", "openai_primary")) {
                press("btn_llm_settings_remove_provider.$name")
                until("the question") { "sheet_llm_settings_remove_provider_sheet" in this }
                note("the removal of $name")
                press("btn_llm_settings_remove_provider_sheet_cancel")
            }
            press("btn_llm_settings_remove_adapter.32")
            until("the question") { "sheet_llm_settings_remove_adapter_sheet" in this }
            note("an adapter's removal")
            press("btn_llm_settings_remove_adapter_sheet_cancel")
            press("btn_llm_settings_switch_off")
            until("the question") { "btn_confirm_disable_ciris" in this }
            note("hosted AI off, asked about")
            press("btn_cancel_disable_ciris")
            press("btn_llm_settings_priority_menu.1")
            until("the places") { "mi_llm_settings_set_priority.low" in this }
            note("the places in the order")
            press("btn_llm_settings_priority_menu.1")

            // A no with no reason, and no answer.
            agent.answer(reset, """{"detail":[]}""", status = 422)
            press("btn_llm_settings_reset.2")
            until("the no") { "txt_llm_settings_adv_said_line" in this }
            note("a no with no reason")
            until("the list asked again") { agent.asked.count { it.what == providers } >= 2 }
            untilText("state_llm_settings_providers_state", "populated")
            agent.answer(reset, """{"detail":"x"}""", status = 500)
            val no = this["txt_llm_settings_adv_said_line"]
            press("btn_llm_settings_reset.2")
            until("the other line") { this["txt_llm_settings_adv_said_line"] !in listOf(null, no) }
            note("no answer")
        }
        everyWordIsTheBundles()
    }

    @Test
    fun noWordOfASearchIsWrittenInCode() {
        answered()
        page {
            press("btn_llm_settings_toggle_add")
            val searching = CountDownLatch(1)
            agent.answer(search, """{"data":{"servers":[{"id":"50","label":"51","url":"http://10.0.0.2:1/1","server_type":"52","model_count":2,"models":["53","54"]},
                {"id":"55","label":"56","url":"http://10.0.0.2:2/1","server_type":"52","model_count":0,"models":[]}],"total_count":2,"discovery_methods":[],"error":null}}""", held = searching)
            press("btn_llm_settings_discover")
            untilText("state_llm_settings_discovery_state", "loading")
            note("the search")
            searching.countDown()
            untilText("state_llm_settings_discovery_state", "populated")
            press("btn_llm_settings_select_server.50")
            note("servers")
            press("btn_llm_settings_add_server_pick.50")
            until("the picker") { "btn_llm_settings_picker_cancel" in this }
            note("a server's models")
            press("btn_llm_settings_picker_cancel")
            for ((what, answer) in listOf("empty" to """{"data":{"servers":[],"total_count":0,"discovery_methods":[],"error":null}}""", "error" to """{"data":{"servers":[],"total_count":0,"discovery_methods":[],"error":"x"}}""")) {
                agent.answer(search, answer)
                press("btn_llm_settings_discover")
                untilText("state_llm_settings_discovery_state", what)
                note("a search: $what")
            }
        }
        everyWordIsTheBundles()
    }

    @Test
    fun noWordOfTheCloudFormIsWrittenInCode() {
        answered()
        page {
            press("btn_llm_settings_toggle_add")
            press("btn_llm_settings_cloud_toggle")
            press("opt_llm_settings_cloud_type")
            until("the providers") { "opt_llm_settings_cloud_type.mistral" in this }
            note("the providers there are")
            press("opt_llm_settings_cloud_type.mistral")
            checkKey("60", listed("live", "61", "62"))
            untilText("txt_llm_settings_check_result", "live")
            press("opt_llm_settings_cloud_model")
            note("the models of a key")
            press("opt_llm_settings_cloud_model")
            checkKey("63", listed("static", "61", error = "Live query failed: AuthenticationError: 401"))
            untilText("txt_llm_settings_check_result", "cached")
            note("saved models")
            checkKey("64", listed("live"))
            untilText("txt_llm_settings_check_result", "none")
            note("no models")
            checkKey("65", """{"detail":"x"}""", status = 500)
            until("no answer") { "txt_llm_settings_check_failed" in this }
            note("a check with no answer")
        }
        everyWordIsTheBundles()
    }

    @Test
    fun noWordOnHostedAiOrOnTheSessionIsWrittenInCode() {
        answered(proxy = true)
        ownerIs("""{"auth_type":"oauth","oauth_provider":"google"}""")
        page(token = "123456789012345678901234567890") {
            openAll()
            until("the hosted card") { "btn_llm_settings_hosted_off_card" in this }
            note("on hosted AI")
            press("btn_llm_settings_switch_off")
            until("the question") { "btn_confirm_disable_ciris" in this }
            note("hosted AI off, asked of an owner who can turn it on again")
        }
        answered(hostedOff = true)
        page(token = sessionFor(4 * 3600 + 30)) {
            openAll()
            until("the switch") { "btn_llm_settings_switch_on" in this }
            note("hosted AI off, and it can be turned on")
        }
        ownerIs("""{"auth_type":"password"}""")
        page(token = sessionFor(-600)) {
            openAll()
            until("the reason") { "btn_llm_settings_switch_on__reason" in this }
            until("the session that ended") { scene.words().any(shownToken::matches) }
            note("hosted AI off, and it can't")
        }
        everyWordIsTheBundles()
    }

    @Test
    fun noWordIsWrittenInCodeWhereNothingCame() {
        answered()
        agent.answer(adapters, data("""{"adapters":[],"total_count":0,"running_count":0}"""))
        agent.answer(providers, data("""{"providers":[],"total_count":0}"""))
        page(token = sessionFor(3 * 86_400 + 30)) {
            openAll()
            untilText("state_llm_settings_providers_state", "empty"); untilText("state_llm_settings_adapters_state", "empty")
            until("how long the session still goes on") { "3ж" in scene.words() }
            note("nothing there")
        }
        for ((what, status, body) in listOf(Triple("nothing answered", 503, """{"detail":"x"}"""), Triple("stopped by its owner", 423, """{"detail":{"kind":"stopped_by_owner","message":"x"}}"""))) {
            notAnswered(status, body)
            page {
                openAll()
                for (part in listOf("status", "providers_state", "adapters_state", "config_state")) until(part) { this["state_llm_settings_$part"] !in listOf(null, "idle", "loading") }
                note(what)
            }
        }
        everyWordIsTheBundles()
    }
}
