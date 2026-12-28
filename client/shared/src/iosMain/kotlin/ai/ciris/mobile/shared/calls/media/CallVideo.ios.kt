@file:OptIn(ExperimentalForeignApi::class)

package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.calls.media.camera.ciris_frame_receiver
import kotlinx.cinterop.*
// Wildcards on purpose, as in QrScanner.ios.kt: some AVCaptureDevice class
// methods come from Objective-C categories.
import platform.AVFoundation.*
import platform.CoreFoundation.CFRetain
import platform.CoreMedia.*
import platform.CoreVideo.CVPixelBufferGetHeight
import platform.CoreVideo.CVPixelBufferGetWidth
import platform.CoreVideo.kCVPixelBufferPixelFormatTypeKey
import platform.Foundation.CFBridgingRelease
import platform.Foundation.NSLock
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIDevice
import platform.UIKit.UIDeviceOrientation
import platform.UIKit.UIDeviceOrientationDidChangeNotification
import platform.ReplayKit.*
import platform.darwin.*

/**
 * The front camera as a call [VideoSource]: AVCaptureSession at 640×480, NV12,
 * upright for the way the device is held (and held again when it is turned
 * mid-call: [captureOrientationFor]), throttled to [fps], each frame converted
 * to I420. Requires
 * NSCameraUsageDescription and granted camera access (CallMediaPlatform asks).
 * Frames arrive on a private capture queue.
 */
fun iosFrontCameraSource(fps: Int = 15): VideoSource = IosCameraSource(fps)

/**
 * This app's screen as a call [VideoSource] ([VideoKind.SCREEN]), through
 * ReplayKit's in-app capture (`RPScreenRecorder.startCapture`): only this app's
 * own windows, never other apps, and iOS shows its own consent prompt. Made
 * smaller by a whole-number step so neither side exceeds [maxDimension] (the
 * share's box; it was 960, smaller than every other platform's share), throttled
 * to [fps]. The step is whole so that a phone does not resample three megapixels
 * five times a second; the picture is then inside the call's box and up to one
 * step smaller than the largest that would fit (1170x2532 is sent 584x1266).
 */
fun iosScreenShareSource(fps: Int = 5, maxDimension: Int = VideoBox.SHARE.longSide): VideoSource = IosScreenShareSource(fps, maxDimension)

/**
 * The capture orientation that makes the camera's picture upright for a device
 * held [device] way up, or null when that says nothing (flat on a table, not
 * known yet): the picture then stays as it was.
 *
 * The two landscapes cross over: the device's are named for where its top went,
 * the capture's for where the picture's top is. (AVFoundation's own table.)
 */
internal fun captureOrientationFor(device: UIDeviceOrientation): AVCaptureVideoOrientation? = when (device) {
    UIDeviceOrientation.UIDeviceOrientationPortrait -> AVCaptureVideoOrientationPortrait
    UIDeviceOrientation.UIDeviceOrientationPortraitUpsideDown -> AVCaptureVideoOrientationPortraitUpsideDown
    UIDeviceOrientation.UIDeviceOrientationLandscapeLeft -> AVCaptureVideoOrientationLandscapeRight
    UIDeviceOrientation.UIDeviceOrientationLandscapeRight -> AVCaptureVideoOrientationLandscapeLeft
    else -> null
}

/** Drops frames that come sooner than 1/fps after the last one kept. */
private class FrameThrottle(fps: Int) {
    @kotlin.concurrent.Volatile
    var fps: Int = fps
    private val intervalUs get() = 1_000_000L / fps.coerceAtLeast(1)
    private var lastUs = Long.MIN_VALUE

    fun take(nowUs: Long): Boolean {
        // A little slack so a 15 fps camera at a 15 fps target is not halved by jitter.
        if (lastUs != Long.MIN_VALUE && nowUs - lastUs < intervalUs * 9 / 10) return false
        lastUs = nowUs
        return true
    }
}

private class IosCameraSource(private val fps: Int) : VideoSource {
    override val kind = VideoKind.CAMERA
    private val lock = NSLock()
    private var session: AVCaptureSession? = null
    private var frames: CameraFrames? = null

    /** iOS holds this weakly, so it is kept here; it holds [frames], and [stop] lets both go. */
    private var receiver: AVCaptureVideoDataOutputSampleBufferDelegateProtocol? = null
    private var output: AVCaptureVideoDataOutput? = null
    private var turned: Any? = null
    private val queue = dispatch_queue_create("ai.ciris.call.camera", null)
    private val throttle = FrameThrottle(fps)

    /** 1080 lines and no more until 2160 has been seen on a real phone (CSD-134 §2.9): the front camera of every iPhone here gives them. */
    override val largest: VideoSize? get() = if (largeVideoCodecs().isEmpty()) null else VideoSize(1920, 1080)

    /** Another size of the same camera, while it runs: what the call can't use is not taken, for the battery's sake. */
    override fun wish(box: VideoBox) {
        if (largest == null) return
        val lines = minOf(box.longSide, box.shortSide)
        val preset = when {
            lines >= 1080 -> AVCaptureSessionPreset1920x1080
            lines >= 720 -> AVCaptureSessionPreset1280x720
            else -> AVCaptureSessionPreset640x480
        }
        lock.lock()
        val s = session
        lock.unlock()
        if (s == null) return
        // Off the capture queue's own callback, where this is called from.
        dispatch_async(queue) {
            if (s.sessionPreset != preset && s.canSetSessionPreset(preset)) {
                s.beginConfiguration()
                s.sessionPreset = preset
                s.commitConfiguration()
            }
            throttle.fps = if (lines >= 720) 30 else fps
        }
    }

    override fun start(onFrame: (VideoFrame) -> Unit) {
        lock.lock()
        try {
            if (session != null) return
            val device = AVCaptureDevice.defaultDeviceWithDeviceType(
                AVCaptureDeviceTypeBuiltInWideAngleCamera,
                AVMediaTypeVideo,
                AVCaptureDevicePositionFront,
            ) ?: AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo) ?: return
            val input = AVCaptureDeviceInput.deviceInputWithDevice(device, null) ?: return
            val s = AVCaptureSession()
            s.beginConfiguration()
            if (s.canSetSessionPreset(AVCaptureSessionPreset640x480)) s.sessionPreset = AVCaptureSessionPreset640x480
            if (!s.canAddInput(input)) { s.commitConfiguration(); return }
            s.addInput(input)
            val output = AVCaptureVideoDataOutput()
            // CFString key bridged to NSString: retained first, so the bridge's release balances it.
            val formatKey = CFBridgingRelease(CFRetain(kCVPixelBufferPixelFormatTypeKey))
            output.videoSettings = mapOf(formatKey to NSNumber(unsignedInt = PIXEL_NV12_VIDEO))
            output.alwaysDiscardsLateVideoFrames = true
            val f = CameraFrames(throttle, onFrame)
            val rx = ciris_frame_receiver { f.take(it) }
            output.setSampleBufferDelegate(rx, queue)
            if (!s.canAddOutput(output)) { s.commitConfiguration(); return }
            s.addOutput(output)
            val connection = output.connectionWithMediaType(AVMediaTypeVideo)
            // Upright for a phone held in portrait until it says otherwise; the far end shows it as sent.
            @Suppress("DEPRECATION")
            connection?.videoOrientation = AVCaptureVideoOrientationPortrait
            s.commitConfiguration()
            session = s
            frames = f
            receiver = rx
            this.output = output
            // The device is turned mid-call: the capture turns with it, so the picture
            // sent stays upright (it used to stay portrait, sideways in landscape). The
            // frames then change shape, which the call answers with a keyframe.
            if (connection != null) {
                fun follow() {
                    @Suppress("DEPRECATION")
                    captureOrientationFor(UIDevice.currentDevice.orientation)?.let { o ->
                        if (connection.isVideoOrientationSupported() && connection.videoOrientation != o) connection.videoOrientation = o
                    }
                }
                dispatch_async(dispatch_get_main_queue()) {
                    UIDevice.currentDevice.beginGeneratingDeviceOrientationNotifications()
                    follow()
                }
                turned = NSNotificationCenter.defaultCenter.addObserverForName(
                    UIDeviceOrientationDidChangeNotification, null, NSOperationQueue.mainQueue,
                ) { _ -> follow() }
            }
            // startRunning blocks while the camera spins up; keep it off the caller's thread.
            dispatch_async(queue) { s.startRunning() }
        } finally {
            lock.unlock()
        }
    }

    override fun stop() {
        lock.lock()
        try {
            val s = session ?: return
            session = null
            frames?.stopped = true
            frames = null
            val out = output
            val rx = receiver
            output = null
            receiver = null
            turned?.let {
                NSNotificationCenter.defaultCenter.removeObserver(it)
                dispatch_async(dispatch_get_main_queue()) { UIDevice.currentDevice.endGeneratingDeviceOrientationNotifications() }
            }
            turned = null
            // On the pictures' own queue, so none is on its way when the receiver is taken off, and it lives until then.
            dispatch_async(queue) {
                s.stopRunning()
                if (rx != null) out?.setSampleBufferDelegate(null, null)
            }
        } finally {
            lock.unlock()
        }
    }
}

/** What becomes of each camera picture. iOS never holds or asks this Kotlin object, only what [ciris_frame_receiver] makes: camera.def says why. */
private class CameraFrames(
    private val throttle: FrameThrottle,
    private val onFrame: (VideoFrame) -> Unit,
) {
    @kotlin.concurrent.Volatile
    var stopped = false

    fun take(sampleBuffer: CMSampleBufferRef?) {
        if (stopped) return
        val sb = sampleBuffer ?: return
        val now = nowUs()
        if (!throttle.take(now)) return
        val image = CMSampleBufferGetImageBuffer(sb) ?: return
        // Large pictures go to the encoder in the camera's own form; read pixel by pixel they would take longer than they have.
        val large = CVPixelBufferGetWidth(image).toInt() * CVPixelBufferGetHeight(image).toInt() > 640 * 480
        val frame = (if (large) pixelBufferToPairs(image, timestampUs = now) else null) ?: pixelBufferToI420(image, timestampUs = now) ?: return
        // Asked again: the camera may have been closed while the picture was read.
        if (!stopped) onFrame(frame)
    }
}

private class IosScreenShareSource(private val fps: Int, private val maxDimension: Int) : VideoSource {
    override val kind = VideoKind.SCREEN
    private val lock = NSLock()
    private var running = false

    override fun start(onFrame: (VideoFrame) -> Unit) {
        lock.lock()
        try {
            if (running) return
            val recorder = RPScreenRecorder.sharedRecorder()
            if (!recorder.available) return
            running = true
            val throttle = FrameThrottle(fps)
            recorder.startCaptureWithHandler(
                { sampleBuffer, type, error ->
                    if (error != null || type != RPSampleBufferTypeVideo || sampleBuffer == null) return@startCaptureWithHandler
                    val now = nowUs()
                    if (!throttle.take(now)) return@startCaptureWithHandler
                    val image = CMSampleBufferGetImageBuffer(sampleBuffer) ?: return@startCaptureWithHandler
                    pixelBufferToI420(image, maxDimension, now)?.let(onFrame)
                },
                { error ->
                    // Refused (the person said no, or another capture holds the recorder).
                    if (error != null) {
                        lock.lock()
                        running = false
                        lock.unlock()
                    }
                },
            )
        } finally {
            lock.unlock()
        }
    }

    override fun stop() {
        lock.lock()
        try {
            if (!running) return
            running = false
            RPScreenRecorder.sharedRecorder().stopCaptureWithHandler { _ -> }
        } finally {
            lock.unlock()
        }
    }
}
