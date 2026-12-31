package ai.ciris.mobile.shared.notifications

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WakeNoticeTest {
    private val wake = mapOf(WakeNotice.SEALED to "an-invented-sealed-body")

    @Test fun aSealedBodyIsAWakeAndAnythingElseIsNot() {
        assertTrue(WakeNotice.isWake(wake))
        assertFalse(WakeNotice.isWake(emptyMap()))
        assertFalse(WakeNotice.isWake(mapOf(WakeNotice.SEALED to " ")))
        assertFalse(WakeNotice.isWake(mapOf("title" to "Something else", "body" to "sent to the app's address by somebody")))
    }

    @Test fun theNoticeIsShownForAWakeUnlessCirisIsInFront() {
        assertTrue(WakeNotice.shows(wake, inFront = false))
        assertFalse(WakeNotice.shows(wake, inFront = true), "in front, the app tells by itself")
        assertFalse(WakeNotice.shows(emptyMap(), inFront = false), "what is not a wake shows nothing: no text of a stranger's is ever shown")
    }
}
