package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.configKeyLooksSensitive
import ai.ciris.mobile.shared.api.configMasked
import ai.ciris.mobile.shared.api.parseConfigListBody
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A SECRET IS NOT DRAWN IN CLEAR BECAUSE THE SERVER DID NOT SAY IT WAS ONE (CSD-023).
 *
 * The Config screen masked a value only when the answer said `is_sensitive: true`. The node's `ConfigEntry` sends no
 * such member (pending (CIRISServer)), so every value on this device's Config screen was drawn in clear. The flag
 * decides when it is sent; when it is absent the key's name does, generously. A masked value has a Show press, so the
 * owner can still read it on purpose.
 */
class ConfigMaskingTest {

    @BeforeTest fun arm() = FirstRunKit.arm()
    @AfterTest fun disarm() = FirstRunKit.disarm()

    private val nodeAnswer = """{
        "auth.admin_key_ids": {"key":"auth.admin_key_ids","value":["k1","k2"],"version":1,"updated_by":"owner","scope":"self"},
        "net.radio.region": {"key":"net.radio.region","value":"US","version":1,"updated_by":"owner","scope":"self"},
        "llm.api_key": {"key":"llm.api_key","value":"sk-planted","version":1,"updated_by":"owner","scope":"self"},
        "sync.pin": {"key":"sync.pin","value":"1234","version":1,"updated_by":"owner","scope":"self"}
    }"""

    @Test
    fun theFlagDecidesWhenItIsSent() {
        assertTrue(configMasked("net.radio.region", true), "flagged: masked whatever its name")
        assertFalse(configMasked("auth.admin_key_ids", false), "the server said plain: its word stands")
    }

    @Test
    fun withNoFlagTheKeysNameDecides() {
        val items = parseConfigListBody(nodeAnswer).configs.associateBy { it.key }
        items.values.forEach { assertNull(it.isSensitive, "${it.key}: the node sends no flag, and absent is not false") }
        assertTrue(configMasked("auth.admin_key_ids", items.getValue("auth.admin_key_ids").isSensitive))
        assertTrue(configMasked("llm.api_key", null))
        assertTrue(configMasked("sync.pin", null), "a short word matched as a whole part")
        assertFalse(configMasked("net.radio.region", items.getValue("net.radio.region").isSensitive), "plain stays plain")
        listOf("db.password", "x.client_secret", "a.refresh_token", "wallet.seed_phrase", "tls.private_pem", "x.credentials")
            .forEach { assertTrue(configKeyLooksSensitive(it), it) }
        listOf("net.radio.frequency_hz", "ui.spinner_style", "limits.max_rooms", "telemetry.interval_s")
            .forEach { assertFalse(configKeyLooksSensitive(it), it) }
    }

    private fun item(key: String, value: String, masked: Boolean) =
        ConfigItem(key = key, displayValue = value, updatedAt = "now", updatedBy = "owner", isSensitive = masked)

    @Test
    fun aMaskedValueIsDrawnAsDotsAndShowRevealsIt() {
        val secret = item("auth.admin_key_ids", "k1, k2", masked = configMasked("auth.admin_key_ids", null))
        FirstRunKit.Scene(600, 400, 1f) {
            FirstRunKit.Themed { ConfigItemRow(item = secret, onEdit = {}, onDelete = {}) }
        }.use { scene ->
            scene.frames(5)
            assertEquals("********", FirstRunKit.registered["txt_config_value_auth.admin_key_ids"]?.text)
            assertTrue("btn_config_reveal_auth.admin_key_ids" in FirstRunKit.registered, "a masked value has Show: ${FirstRunKit.registered.keys}")
            assertTrue(TestAutomation.triggerClick("btn_config_reveal_auth.admin_key_ids"), "Show accepts a press")
            scene.frames(5)
            assertEquals("k1, k2", FirstRunKit.registered["txt_config_value_auth.admin_key_ids"]?.text, "revealed on purpose")
            assertTrue(TestAutomation.triggerClick("btn_config_reveal_auth.admin_key_ids"))
            scene.frames(5)
            assertEquals("********", FirstRunKit.registered["txt_config_value_auth.admin_key_ids"]?.text, "Hide masks it again")
        }
    }

    @Test
    fun aPlainValueIsDrawnWithNoShow() {
        val plain = item("net.radio.region", "US", masked = configMasked("net.radio.region", null))
        FirstRunKit.Scene(600, 400, 1f) {
            FirstRunKit.Themed { ConfigItemRow(item = plain, onEdit = {}, onDelete = {}) }
        }.use { scene ->
            scene.frames(5)
            assertEquals("US", FirstRunKit.registered["txt_config_value_net.radio.region"]?.text)
            assertFalse("btn_config_reveal_net.radio.region" in FirstRunKit.registered)
        }
    }
}
