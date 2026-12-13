package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.testing.TestAutomationHandler
import ai.ciris.mobile.shared.viewmodels.LOCAL_ON_DEVICE_PROVIDER_ID
import ai.ciris.mobile.shared.viewmodels.onDeviceModelOffered
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * CSD-083 `provider: {values: [none, on_device, local, openai, other_provider]}`: a tag names the card's member,
 * the provider id stays the app's. The model on this device (`on_device`) and a server the person runs (`local`)
 * are two answers; which one a device draws is its own fact (`device.on_device`), never both.
 */
class ProviderMemberTest {
    private fun chipTags(platform: Platform) = topProviders(platform).map { "${SetupTags.LLM_PROVIDER}.${providerMember(it)}" }

    // csd-case: CSD-083 device=ok
    @Test
    fun aPhoneDrawsOnThisDeviceAndNoServer() {
        for (phone in listOf(Platform.ANDROID, Platform.IOS)) {
            assertTrue(onDeviceModelOffered(phone), "$phone runs a model itself")
            val top = topProviders(phone)
            assertEquals(LOCAL_ON_DEVICE_PROVIDER_ID, top.first(), "$phone: the first answer is the on-device provider")
            assertEquals("opt_setup_agent_provider.on_device", chipTags(phone).first(), "$phone: its tag names the card's `on_device`")
            assertFalse("opt_setup_agent_provider.local" in chipTags(phone), "$phone: a server the person runs is not an answer here")
            assertEquals(LOCAL_ON_DEVICE_PROVIDER_ID, providerForMember("on_device", top), "$phone: picking `on_device` sets the on-device provider")
        }
    }

    // csd-case: CSD-083 device=ok
    @Test
    fun aDesktopDrawsAServerAndNoOnDeviceModel() {
        assertFalse(onDeviceModelOffered(Platform.DESKTOP))
        val top = topProviders(Platform.DESKTOP)
        assertEquals("opt_setup_agent_provider.local", chipTags(Platform.DESKTOP).first())
        assertFalse("opt_setup_agent_provider.on_device" in chipTags(Platform.DESKTOP))
        assertEquals("local", providerForMember("local", top))
    }

    @Test
    fun otherProvidersAreTheirOwnKey() {
        val top = topProviders(Platform.ANDROID)
        for (id in listOf("openai", "anthropic", "google", "openrouter")) {
            assertEquals(id, providerMember(id))
            assertEquals(id, providerForMember(id, top))
        }
    }

    /** The app's own account of the device's fact, for a run planned before the provider question is drawn. */
    @Test
    fun stateReportsWhetherThisDeviceRunsAModel() {
        assertEquals(onDeviceModelOffered(), TestAutomationHandler.handleState().onDeviceModel)
        assertFalse(TestAutomationHandler.handleState().onDeviceModel, "this test runs on a desktop")
    }
}
