package ai.ciris.mobile.shared.notifications

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WakeNoticeTest {
    /** As a gateway sends it to an app that gave no key to seal to. */
    private val wake = mapOf("ciris" to "wake")

    @Test fun aWakeSaysSoAndAnythingElseIsNone() {
        assertTrue(WakeNotice.isWake(wake), "a wake has no sealed body unless the app gave a key")
        assertTrue(WakeNotice.isWake(wake + ("sealed" to "an-invented-sealed-body")))
        assertFalse(WakeNotice.isWake(emptyMap()))
        assertFalse(WakeNotice.isWake(mapOf("ciris" to "something else")))
        assertFalse(WakeNotice.isWake(mapOf("title" to "Something else", "body" to "sent to the app's address by somebody")))
    }

    @Test fun theNoticeIsShownForAWakeUnlessCirisIsInFront() {
        assertTrue(WakeNotice.shows(wake, inFront = false))
        assertFalse(WakeNotice.shows(wake, inFront = true), "in front, the app tells by itself")
        assertFalse(WakeNotice.shows(emptyMap(), inFront = false), "what is not a wake shows nothing: no text of a stranger's is ever shown")
    }
}
