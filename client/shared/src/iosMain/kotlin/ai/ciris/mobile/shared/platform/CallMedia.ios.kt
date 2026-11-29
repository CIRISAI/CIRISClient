package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
// Wildcards on purpose, as in QrScanner.ios.kt: some AVCaptureDevice class
// methods come from Objective-C categories.
import platform.AVFoundation.*
import platform.darwin.*

/**
 * iOS: AVCaptureDevice authorisation for audio and video. Without
 * NSMicrophoneUsageDescription and NSCameraUsageDescription in the host's
 * Info.plist, iOS kills the app on first use.
 */
@Composable
actual fun rememberCallMediaPlatform(): CallMediaPlatform = remember { IosCallMediaPlatform }

private object IosCallMediaPlatform : CallMediaPlatform {
    private fun mediaType(source: MediaSource) = when (source) {
        MediaSource.MICROPHONE -> AVMediaTypeAudio
        MediaSource.CAMERA -> AVMediaTypeVideo
    }

    /**
     * In test mode the camera is the moving test pattern (TestModeDevices), so a missing
     * camera is not a reason to join audio only. The simulator has no camera: without
     * this, its calls joined voice and the node carried no video for it either way
     * (five-platform run 46229885831). Desktop does the same (OpenToAskMediaPlatform).
     */
    private fun testPattern(source: MediaSource) = source == MediaSource.CAMERA && TestAutomation.isEnabled()

    override fun access(source: MediaSource): MediaAccess {
        // The simulator has no camera; a device without one has no video device.
        if (AVCaptureDevice.defaultDeviceWithMediaType(mediaType(source)) == null) {
            if (testPattern(source)) return MediaAccess.Granted
            return MediaAccess.Unavailable(MediaUnavailable.NO_DEVICE)
        }
        return when (AVCaptureDevice.authorizationStatusForMediaType(mediaType(source))) {
            AVAuthorizationStatusAuthorized -> MediaAccess.Granted
            AVAuthorizationStatusNotDetermined -> MediaAccess.Askable
            // Denied or Restricted: iOS asks once, ever. Settings is the way back.
            else -> MediaAccess.Denied
        }
    }

    override fun requestAccess(source: MediaSource, onResult: (granted: Boolean) -> Unit) {
        if (testPattern(source) && AVCaptureDevice.defaultDeviceWithMediaType(mediaType(source)) == null) {
            return onResult(true)
        }
        AVCaptureDevice.requestAccessForMediaType(mediaType(source)) { granted ->
            dispatch_async(dispatch_get_main_queue()) { onResult(granted) }
        }
    }
}
