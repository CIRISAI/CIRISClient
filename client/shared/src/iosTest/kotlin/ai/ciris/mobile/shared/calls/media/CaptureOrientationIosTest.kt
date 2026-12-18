package ai.ciris.mobile.shared.calls.media

import platform.AVFoundation.AVCaptureVideoOrientationLandscapeLeft
import platform.AVFoundation.AVCaptureVideoOrientationLandscapeRight
import platform.AVFoundation.AVCaptureVideoOrientationPortrait
import platform.AVFoundation.AVCaptureVideoOrientationPortraitUpsideDown
import platform.UIKit.UIDeviceOrientation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The camera's picture follows the way the phone is held, and stays as it was when the phone says nothing. */
class CaptureOrientationIosTest {
    @Test fun eachWayOfHoldingThePhoneHasItsCaptureOrientation() {
        assertEquals(AVCaptureVideoOrientationPortrait, captureOrientationFor(UIDeviceOrientation.UIDeviceOrientationPortrait))
        assertEquals(AVCaptureVideoOrientationPortraitUpsideDown, captureOrientationFor(UIDeviceOrientation.UIDeviceOrientationPortraitUpsideDown))
        // The two landscapes cross: the device's name says where its top went, the capture's where the picture's top is.
        assertEquals(AVCaptureVideoOrientationLandscapeRight, captureOrientationFor(UIDeviceOrientation.UIDeviceOrientationLandscapeLeft))
        assertEquals(AVCaptureVideoOrientationLandscapeLeft, captureOrientationFor(UIDeviceOrientation.UIDeviceOrientationLandscapeRight))
    }

    @Test fun flatOnATableChangesNothing() {
        assertNull(captureOrientationFor(UIDeviceOrientation.UIDeviceOrientationFaceUp))
        assertNull(captureOrientationFor(UIDeviceOrientation.UIDeviceOrientationFaceDown))
        assertNull(captureOrientationFor(UIDeviceOrientation.UIDeviceOrientationUnknown))
    }
}
