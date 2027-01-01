package ai.ciris.mobile.shared.notifications

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ApnsAddressTest {
    @Test fun theTokenIsLowerCaseHexTwoDigitsAByte() {
        assertEquals("000a7fff80", ApnsAddress.hex(byteArrayOf(0, 10, 127, -1, -128)))
        assertNull(ApnsAddress.hex(ByteArray(0)), "no bytes are no address")
    }

    @Test fun theSandboxFollowsTheProfileTheAppWasSignedWith() {
        fun profile(env: String) = "…<key>application-identifier</key><string>TEAM.an.app</string>\n\t<key>aps-environment</key>\n\t<string>$env</string>…"
        assertTrue(ApnsAddress.sandbox(profile("development")))
        assertFalse(ApnsAddress.sandbox(profile("production")))
        assertFalse(ApnsAddress.sandbox(null), "an app from the store carries no profile")
        assertFalse(ApnsAddress.sandbox("<key>get-task-allow</key><true/>"), "a profile without push says nothing of it")
    }

    @Test fun theAddressNamesAppleAndSaysWhichOfItsTwoHosts() {
        val address = ApnsAddress.of(byteArrayOf(1, 2, 3), "<key>aps-environment</key><string>development</string>")
        assertEquals("""{"platform":"apns","token":"010203","sandbox":true}""", address?.body().toString())
        assertEquals("""{"platform":"apns","token":"010203","sandbox":false}""", ApnsAddress.of(byteArrayOf(1, 2, 3), null)?.body().toString())
        assertNull(ApnsAddress.of(ByteArray(0), null))
    }
}
