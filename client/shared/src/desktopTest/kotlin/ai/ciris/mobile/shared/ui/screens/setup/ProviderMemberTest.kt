package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.viewmodels.LOCAL_ON_DEVICE_PROVIDER_ID
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * CSD-083 `provider: {values: [none, local, openai, other_provider]}`: a tag names the card's member, the
 * provider id stays the app's. The phone's on-device chip is `opt_setup_agent_provider.local` (the runner's
 * `pick agent_provider.local`), and picking it still sets the on-device provider.
 */
class ProviderMemberTest {
    private fun chipTags(platform: Platform) = topProviders(platform).map { "${SetupTags.LLM_PROVIDER}.${providerMember(it)}" }

    @Test
    fun phoneOnDeviceChipCarriesTheCardMember() {
        for (phone in listOf(Platform.ANDROID, Platform.IOS)) {
            val top = topProviders(phone)
            assertEquals(LOCAL_ON_DEVICE_PROVIDER_ID, top.first(), "$phone: the first answer is the on-device provider")
            assertEquals("opt_setup_agent_provider.local", chipTags(phone).first(), "$phone: its tag names the card's `local`")
            assertEquals(LOCAL_ON_DEVICE_PROVIDER_ID, providerForMember("local", top), "$phone: picking `local` sets the on-device provider")
        }
    }

    @Test
    fun desktopKeepsLocal() {
        val top = topProviders(Platform.DESKTOP)
        assertEquals("opt_setup_agent_provider.local", chipTags(Platform.DESKTOP).first())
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
}
