package ai.ciris.mobile.shared.models

import kotlin.test.Test
import kotlin.test.assertEquals

/** CSD-020: the last step before an adapter is added draws no secret, whatever the adapter calls it. */
class CollectedSummaryTest {
    @Test
    fun everySecretIsMaskedByItsName() {
        val secret = listOf("password", "db_password", "passphrase", "api_key", "apiKey", "openai_key", "bot_token", "client_secret", "credentials", "pin")
        val plain = listOf("host", "port", "database", "user", "keyboard_layout", "path", "shipping", "compass")
        val drawn = collectedSummary((secret + plain).associateWith { "hunter2" }, passwordFields = emptySet()).toMap()
        assertEquals(secret.toSet(), drawn.filterValues { it == "****" }.keys)
        assertEquals(plain.toSet(), drawn.filterValues { it == "hunter2" }.keys)
    }

    @Test
    fun whatWasTypedInAPasswordFieldIsMaskedWhateverItIsCalled() {
        val config = mapOf("host" to "db.local", "gate_code" to "4711")
        assertEquals(listOf("host" to "db.local", "gate_code" to "****"), collectedSummary(config, passwordFields = setOf("gate_code")))
    }
}
