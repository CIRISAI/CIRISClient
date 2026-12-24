package ai.ciris.mobile.shared.platform

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which AI the settings file says is in use, by one rule on Android, on an iPhone and on a computer (CSD-010 section 3). */
class CirisHostedAiTest {
    private val hosted = "https://llm01.ciris-services-1.ai/v1"

    @Test
    fun hosted_ai_is_in_use_at_its_own_address_until_it_is_turned_off() {
        assertTrue(usesCirisHostedAi(emptyMap(), hosted))
        for (on in listOf("false", "0", "no", "")) assertTrue(usesCirisHostedAi(mapOf("CIRIS_SERVICES_DISABLED" to on), hosted), "'$on'")
        // What the AI assistant itself takes for "off" (os.environ, lower-cased, one of these three).
        for (off in listOf("true", "True", "1", "yes")) assertFalse(usesCirisHostedAi(mapOf("CIRIS_SERVICES_DISABLED" to off), hosted), "'$off'")
    }

    @Test
    fun an_address_of_the_persons_own_or_none_is_not_ciriss() {
        assertFalse(usesCirisHostedAi(emptyMap(), null))
        assertFalse(usesCirisHostedAi(mapOf("CIRIS_SERVICES_DISABLED" to "false"), "https://api.openai.com/v1"))
    }
}
