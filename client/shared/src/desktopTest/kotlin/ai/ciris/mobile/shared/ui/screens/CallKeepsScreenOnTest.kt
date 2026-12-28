package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.calls.CallState
import ai.ciris.mobile.shared.calls.media.VideoFrame
import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.keepsScreenOn
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

/** A phone's screen does not turn itself off in a call, and is let go with it (CSD-134 §2). */
class CallKeepsScreenOnTest {
    @BeforeTest fun arm() = ai.ciris.mobile.shared.ui.primitives.FirstRunKit.arm()
    @AfterTest fun disarm() = ai.ciris.mobile.shared.ui.primitives.FirstRunKit.disarm()

    @Test fun noCallKeepsNothingOn() {
        for (on in Platform.entries) for (state in listOf(null, CallState.Idle, CallState.NotConnected)) assertFalse(keepsScreenOn(on, state, pictures = true, leavesAway = true), "$on $state")
    }

    /** On Android the screen that turns off ends the call: voice keeps it on, from the join on, and no longer than the page or the call. */
    @Test fun anAndroidPhoneKeepsItOnWithVoiceAloneWhileThePageIsInFront() = rig(Platform.ANDROID) {
        assertEquals(0, screenKept, "before the call")
        talk("sam")
        assertEquals(1, screenKept)
        onCall = false; frames()
        assertEquals(0, screenKept, "another page is in front")
        onCall = true; frames()
        assertEquals(1, screenKept, "back on the call's page")
        say(PretendNode.ended("lost", "call.end.start_a_new_call"))
        assertEquals(0, screenKept, "the call is over and its page still stands")
    }

    @Test fun leavingGivesItBack() = rig(Platform.ANDROID) {
        talk("sam")
        press("btn_call_leave")
        assertEquals(0, screenKept)
    }

    /** An iPhone's call goes on with its sound, so voice alone lets the phone sleep. */
    @Test fun anIPhoneKeepsItOnOnlyWhileAPictureIsThere() = rig(Platform.IOS, endsAway = false) {
        talk("sam", video = true)
        assertEquals(0, screenKept, "no picture yet")
        assertNotNull(devices.sees, "the camera is on")(PICTURE); frames()
        assertEquals(1, screenKept)
        press("btn_call_camera")
        assertEquals(0, screenKept, "the camera is off, and nobody else sends a picture")
        press("btn_call_camera")
        assertNotNull(devices.sees)(PICTURE); frames()
        assertEquals(1, screenKept)
        onCall = false; frames()
        assertEquals(0, screenKept)
    }

    /** An iPhone app that iOS stops in the background: a screen that turns off would end the call, so voice keeps it on as on Android. */
    @Test fun anIPhoneAppWhoseCallEndsAwayKeepsItOnWithVoiceAlone() = rig(Platform.IOS, endsAway = true) {
        assertEquals(0, screenKept, "before the call")
        talk("sam")
        assertEquals(1, screenKept)
        press("btn_call_leave")
        assertEquals(0, screenKept)
    }

    @Test fun aComputerAndABrowserKeepNothingOn() {
        for (on in listOf(Platform.DESKTOP, Platform.WEB)) rig(on) {
            talk("sam", video = true)
            assertNotNull(devices.sees)(PICTURE); frames()
            assertEquals(0, screenKept, "$on")
        }
    }

    private fun rig(on: Platform, endsAway: Boolean = true, does: CallPageRig.() -> Unit) = CallPageRig(CallWindow.PHONE, endsAway = endsAway, runsOn = on).use { it.does() }

    private companion object {
        val PICTURE = VideoFrame(320, 240, ByteArray(320 * 240) { 90 }, ByteArray(160 * 120) { 100 }, ByteArray(160 * 120) { 120 }, 0L)
    }
}
