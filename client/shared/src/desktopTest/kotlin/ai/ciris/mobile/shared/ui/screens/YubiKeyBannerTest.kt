package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.models.federation.YubiKeyProbe
import ai.ciris.mobile.shared.models.federation.YubiKeyStatus
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import androidx.compose.runtime.mutableStateOf
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** **The token banner says what it says in the person's language** (CSD-068, and CSD-069 and CSD-090, which draw it too). */
class YubiKeyBannerTest {
    @BeforeTest fun arm() = FirstRunKit.arm()

    @AfterTest fun disarm() = FirstRunKit.disarm()

    private val ready = YubiKeyStatus(
        detected = true, ready = true, fipsApproved = true, slot9cKey = true, slot9cCert = true,
        slot9cKeyType = "ED25519", pinTriesRemaining = "3/3", pukTriesRemaining = "2/3",
    )
    private fun of(status: YubiKeyStatus) = YubiKeyProbe.Loaded(status)
    private fun words(key: String) = FirstRunKit.english.getString(key).also { assertNotEquals(key, it, "no such sentence") }

    @Test
    fun everyStateAndEveryCauseHasItsSentence() {
        assertEquals("mobile.yubikey_checking", yubiKeyStateKey(YubiKeyProbe.Loading))
        assertEquals("mobile.yubikey_none", yubiKeyStateKey(of(YubiKeyStatus(hint = "no YubiKey PIV detected"))))
        assertEquals("mobile.yubikey_ready", yubiKeyStateKey(of(ready)))
        assertEquals("mobile.yubikey_probe_failed", yubiKeyStateKey(YubiKeyProbe.Failed(ReadFailure.Failed("timeout"))))
        assertEquals("mobile.yubikey_probe_not_on_this_node", yubiKeyStateKey(YubiKeyProbe.Failed(ReadFailure.NotOnThisNode(null))))

        // The order the device looks in: a slot that is fine on a computer whose library is too old, then the key, then its certificate.
        val missing = ready.copy(ready = false)
        val causes = mapOf(
            missing.copy(pkcs11Ed25519Ok = false) to "mobile.yubikey_library_old",
            missing.copy(slot9cKey = false, slot9cCert = false, slot9cKeyType = null) to "mobile.yubikey_no_key",
            missing.copy(slot9cCert = false) to "mobile.yubikey_no_certificate",
            missing.copy(fipsApproved = false) to "mobile.yubikey_not_fips",
            missing to null,
            ready to null,
            YubiKeyStatus() to null,
        )
        for ((status, key) in causes) assertEquals(key, yubiKeyCauseKey(status), "$status")
        for ((status, _) in causes.filterValues { it != null }) assertEquals("mobile.yubikey_not_ready", yubiKeyStateKey(of(status)))

        assertEquals(listOf("mobile.yubikey_pin_tries" to "3/3", "mobile.yubikey_puk_tries" to "2/3", "mobile.yubikey_key_type" to "ED25519"), yubiKeyFacts(ready))
        assertEquals(emptyList(), yubiKeyFacts(YubiKeyStatus(detected = true)), "a count the device didn't send has no line")

        val used = listOf("checking", "none", "ready", "not_ready", "library_old", "no_key", "no_certificate", "not_fips", "pin_tries", "puk_tries", "key_type")
        for (key in used) words("mobile.yubikey_$key")
        assertEquals("PIN tries left: 3/3", FirstRunKit.english.getString("mobile.yubikey_pin_tries", mapOf("value" to "3/3")))
    }

    // csd-case: CSD-068 yubikey=ok
    @Test
    fun theDevicesOwnWordsAreDrawnOnlyWhereTheAppHasNone() {
        val probe = mutableStateOf<YubiKeyProbe>(YubiKeyProbe.Loading)
        var asked = 0
        FirstRunKit.Scene(420, 400, 1f) { FirstRunKit.Themed { YubiKeyStatusBanner(probe.value) { asked += 1 } } }.use { scene ->
            fun shows(status: YubiKeyStatus): String? {
                probe.value = of(status)
                scene.frames(4)
                return FirstRunKit.registered["txt_yubikey_probe_reason"]?.text
            }
            scene.frames(3)
            assertEquals("loading", FirstRunKit.registered.getValue("yubikey_status_state").text)
            val hint = "slot 9C has no key — provision an Ed25519 key in slot 9C"
            assertEquals(null, shows(ready.copy(ready = false, slot9cKey = false, hint = hint)), "said in the person's language instead")
            assertEquals("could not run `ykman`", shows(YubiKeyStatus(hint = "could not run `ykman`")), "why none was seen, as the device put it")
            assertEquals("something new", shows(ready.copy(ready = false, hint = "something new")))
            assertEquals(null, shows(ready.copy(hint = "nothing to say")))
            assertTrue(TestAutomation.triggerClick("btn_yubikey_recheck"))
            assertEquals(1, asked)
        }
    }

    @Test
    fun noWordOfTheBannerIsWrittenInTheCode() {
        val source = File("src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AccordCeremonyScreen.kt").readText()
        val banner = source.substringAfter("internal fun YubiKeyStatusBanner(").substringBefore("\n}\n")
        assertFalse(Regex("""Text\(\s*"|append\(|text = "|"[A-Z]{2,}""").containsMatchIn(banner), "a literal in the banner")
    }
}
