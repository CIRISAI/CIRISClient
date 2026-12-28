package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.api.AgentRateGovernor
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.LocalInferenceCapability
import ai.ciris.mobile.shared.platform.LocalInferenceTier
import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.components.LLM_ON_DEVICE_NOT_YET_TAG
import ai.ciris.mobile.shared.ui.components.OnDeviceNotYetNote
import ai.ciris.mobile.shared.ui.components.llmProviderRows
import ai.ciris.mobile.shared.ui.components.showsOnDeviceNote
import ai.ciris.mobile.shared.ui.primitives.Choice
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.FakeRateLimitedAgent
import ai.ciris.mobile.shared.viewmodels.LOCAL_ON_DEVICE_PROVIDER_ID
import ai.ciris.mobile.shared.viewmodels.LlmAnswers
import ai.ciris.mobile.shared.viewmodels.ON_DEVICE_INFERENCE_ENABLED
import ai.ciris.mobile.shared.viewmodels.ON_DEVICE_NOT_YET
import ai.ciris.mobile.shared.viewmodels.SETUP_LLM_PROVIDERS
import ai.ciris.mobile.shared.viewmodels.SettingsViewModel
import ai.ciris.mobile.shared.viewmodels.onDeviceModelOffered
import ai.ciris.mobile.shared.viewmodels.onDeviceNotYet
import ai.ciris.mobile.shared.viewmodels.refusesOnDevicePick
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The owner's ruling of 2026-12-13: "Disable on device LLM inference as an option behind 'needs more testing, coming
 * soon or use BYOK'". The on-device choice stays drawn, disabled, with its reason beside it (L5), on every device,
 * a capable one included; nobody can newly pick it; an install already on it keeps it. The switch is one constant,
 * [ON_DEVICE_INFERENCE_ENABLED]; every function here takes it as a parameter, so the open path is shown too.
 * CSD-083 §2.3.1, CSD-021 §4.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OnDeviceNotYetTest {
    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    /** Every view model a test builds, stopped AND joined before Main is reset (client/tools/check_test_vm_stop.py). */
    private val made = mutableListOf<androidx.lifecycle.ViewModel>()
    @AfterTest fun disarm() {
        FirstRunKit.disarm()
        stopViewModels(made)
        // Told of a limit, the app holds back what it asks of any server on this computer, in later tests too.
        runBlocking { AgentRateGovernor.resetForTests() }
        Dispatchers.resetMain()
    }

    private val seen get() = FirstRunKit.registered
    private val names = SETUP_LLM_PROVIDERS.toMap()
    private val capable = LocalInferenceCapability(LocalInferenceTier.CAPABLE_E4B, 12.0, "12 GB, arm64")

    @Test
    fun theRulingIsInForce() {
        assertFalse(ON_DEVICE_INFERENCE_ENABLED, "the owner's ruling of 2026-12-13 closes the model on this device")
        assertEquals(ON_DEVICE_NOT_YET, onDeviceNotYet())
    }

    // ── first run (CSD-083) ─────────────────────────────────────────────────

    @Test
    fun onAPhoneOnThisDeviceIsDrawnDisabledWithItsReasonAndCannotBePicked() {
        for (phone in listOf(Platform.ANDROID, Platform.IOS)) {
            assertTrue(capable.isReady, "a capable device: the ruling holds whatever the capability check says")
            assertTrue(onDeviceModelOffered(phone), "$phone still draws the answer")
            val top = topProviders(phone)
            var picked by mutableStateOf<String?>(null)
            FirstRunKit.Scene(390, 844, 2f) {
                FirstRunKit.Themed {
                    Choice(
                        tag = SetupTags.LLM_PROVIDER, question = "Q",
                        options = providerOptions(top, names, text = { it }),
                        selected = picked,
                        onSelect = { k -> if (pickProvider(LlmAnswers(), k, top) != null) picked = k },
                    )
                }
            }.use { s ->
                s.frames(5)
                assertNotNull(seen["${SetupTags.LLM_PROVIDER}.on_device"], "$phone: the answer stays on screen")
                assertEquals(ON_DEVICE_NOT_YET, seen[SetupTags.ON_DEVICE_NOT_YET]?.text, "$phone: its reason is drawn beside it")
                // The last one, under "Another provider", with nothing that praises it (Eric, on a real iPhone, 2026-12-26).
                val here = seen.getValue("${SetupTags.LLM_PROVIDER}.on_device").y
                for (other in listOf("openai", "anthropic", "google", "openrouter", "other_provider")) assertTrue(seen.getValue("${SetupTags.LLM_PROVIDER}.$other").y < here, "$phone: $other stands above it")
                assertNull(seen["${SetupTags.LLM_PROVIDER}__cost.on_device"], "$phone: no word of what it would give")
                assertFalse(TestAutomation.triggerClick("${SetupTags.LLM_PROVIDER}.on_device"), "$phone: a disabled answer refuses a press")
                s.frames(3)
                assertNull(picked, "$phone: nothing was picked")
                assertTrue(TestAutomation.triggerClick("${SetupTags.LLM_PROVIDER}.openai"), "$phone: a provider with a key can be picked")
                s.frames(3)
                assertEquals("openai", picked)
            }
        }
    }

    @Test
    fun theOnDevicePickIsRefusedAndAKeyedOneIsNot() {
        val top = topProviders(Platform.ANDROID)
        assertNull(pickProvider(LlmAnswers(), "on_device", top), "the model on this device is never picked")
        assertEquals("openai", pickProvider(LlmAnswers(), "openai", top)?.provider)
    }

    @Test
    fun aDesktopIsUnchanged() {
        val options = providerOptions(topProviders(Platform.DESKTOP), names, text = { it })
        assertEquals("local", options.first().key, "a server the person runs is a desktop's first answer")
        assertTrue(options.all { it.unavailable == null }, "nothing is closed on a desktop: ${options.map { it.key to it.unavailable }}")
    }

    @Test
    fun flippingTheOneSwitchOpensItAgain() {
        val top = topProviders(Platform.ANDROID)
        val open = providerOptions(top, names, text = { it }, onDeviceEnabled = true).first { it.key == "on_device" }
        assertNull(open.unavailable, "open: no reason, a normal answer")
        assertEquals("mobile.setup_agent_on_device_cost", open.cost, "and its line is back")
        assertEquals("on_device", providerOptions(top, names, text = { it }, onDeviceEnabled = true).last().key, "still the last")
        assertEquals(LOCAL_ON_DEVICE_PROVIDER_ID, pickProvider(LlmAnswers(), "on_device", top, onDeviceEnabled = true)?.provider)
        assertNull(onDeviceNotYet(enabled = true))
        assertFalse(refusesOnDevicePick(LOCAL_ON_DEVICE_PROVIDER_ID, running = null, enabled = true))
        assertTrue(llmProviderRows(listOf(LOCAL_ON_DEVICE_PROVIDER_ID to "On-Device"), running = null, enabled = true).single().enabled)
        assertFalse(showsOnDeviceNote(LOCAL_ON_DEVICE_PROVIDER_ID, enabled = true))
    }

    // ── LLM settings (CSD-021) ──────────────────────────────────────────────

    @Test
    fun settingsListsOnDeviceDisabledWithItsReason() {
        val rows = llmProviderRows(listOf(LOCAL_ON_DEVICE_PROVIDER_ID to "On-Device (Local Gemma 4)", "openai" to "OpenAI"), running = "openai")
        val od = rows.first { it.id == LOCAL_ON_DEVICE_PROVIDER_ID }
        assertFalse(od.enabled, "nobody can newly pick it")
        assertEquals(ON_DEVICE_NOT_YET, od.reason)
        assertTrue(rows.first { it.id == "openai" }.enabled)
        assertNull(rows.first { it.id == "openai" }.reason)
        assertTrue(refusesOnDevicePick(LOCAL_ON_DEVICE_PROVIDER_ID, running = "openai"))
        assertTrue(refusesOnDevicePick(LOCAL_ON_DEVICE_PROVIDER_ID, running = null))
    }

    /** The model on this device comes last there too: in the list of providers, and among the cards of Add provider. */
    @Test
    fun settingsKeepTheSameOrder() {
        val vm = SettingsViewModel(SecureStorage(), CIRISApiClient("http://127.0.0.1:9", "tok"), EnvFileUpdater()).also { made += it }
        assertEquals(LOCAL_ON_DEVICE_PROVIDER_ID, vm.availableProviders.last().first)
        val page = java.io.File("src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/LLMSettingsScreen.kt").readText().substringAfter("private fun AddProviderContent(").substringBefore("\n}\n")
        val cards = listOf("AddProviderCardServer(", "AddProviderCardCloud(", "AddProviderCardLocal(").map { page.indexOf(it) }
        assertTrue(cards.all { it >= 0 } && cards == cards.sorted(), "$cards")
    }

    @Test
    fun theNoteIsTheEnglishReason() {
        FirstRunKit.Scene(390, 400, 2f) { FirstRunKit.Themed { OnDeviceNotYetNote() } }.use { s ->
            s.frames(3)
            assertEquals(
                "Needs more testing. Coming soon. For now, use your own API key with a provider (BYOK).",
                seen[LLM_ON_DEVICE_NOT_YET_TAG]?.text,
            )
        }
    }

    /** An install already on the model on this device: its configuration loads, the note shows, and it can move off. */
    @Test
    fun anExistingOnDeviceConfigurationStillLoadsAndShowsTheNote() = runBlocking {
        val agent = FakeRateLimitedAgent(Dispatchers.Default, { System.currentTimeMillis() }, initialTokens = 600.0, rate = 600)
        agent.override = { _, path ->
            if (path == "/v1/setup/config") FakeRateLimitedAgent.Reply(
                200, """{"data":{"llm_provider":"mobile_local","llm_model":"gemma-4-e2b","llm_base_url":"http://127.0.0.1:8091/v1","llm_api_key_set":false}}""",
            ) else null
        }
        val vm = SettingsViewModel(SecureStorage(), CIRISApiClient(agent.url, "tok", agent.engine), EnvFileUpdater()).also { made += it }
        try {
            vm.refresh()
            withTimeout(10_000) { while (vm.llmConfig.value == null) delay(20) }
            assertEquals(LOCAL_ON_DEVICE_PROVIDER_ID, vm.llmConfig.value?.provider, "the agent keeps the provider it runs")
            assertEquals(LOCAL_ON_DEVICE_PROVIDER_ID, vm.llmProvider.value)
            assertEquals("On-Device (Local Gemma 4)", vm.getProviderDisplayName(vm.llmProvider.value))
            assertTrue(showsOnDeviceNote(vm.llmProvider.value), "the screen says why it is closed")
            assertTrue(llmProviderRows(vm.availableProviders, running = vm.llmConfig.value?.provider)
                .first { it.id == LOCAL_ON_DEVICE_PROVIDER_ID }.enabled, "choosing what one has is never refused")

            vm.onProviderChanged("openai")
            assertEquals("openai", vm.llmProvider.value, "they can switch to a provider with a key")
            vm.onProviderChanged(LOCAL_ON_DEVICE_PROVIDER_ID)
            assertEquals(LOCAL_ON_DEVICE_PROVIDER_ID, vm.llmProvider.value, "and back to the one their agent runs")
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun aFreshInstallCannotPickOnDeviceInSettings() = runBlocking {
        val agent = FakeRateLimitedAgent(Dispatchers.Default, { System.currentTimeMillis() }, initialTokens = 600.0, rate = 600)
        val vm = SettingsViewModel(SecureStorage(), CIRISApiClient(agent.url, "tok", agent.engine), EnvFileUpdater()).also { made += it }
        try {
            vm.refresh()
            withTimeout(10_000) { while (vm.llmConfig.value == null) delay(20) }
            assertEquals("anthropic", vm.llmProvider.value)
            vm.onProviderChanged(LOCAL_ON_DEVICE_PROVIDER_ID)
            assertEquals("anthropic", vm.llmProvider.value, "the on-device provider is refused")
            assertFalse(showsOnDeviceNote(vm.llmProvider.value))
        } finally {
            vm.viewModelScope.cancel()
        }
    }
}
