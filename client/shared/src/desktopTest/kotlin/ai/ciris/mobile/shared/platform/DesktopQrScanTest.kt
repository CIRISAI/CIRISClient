package ai.ciris.mobile.shared.platform

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * **Scanning with a laptop's webcam** (CIRISClient#376): the new device reads the QR code the phone shows
 * under Add a device, so nobody retypes ~330 characters. The camera itself is not here (no device on the
 * runner); a frame is drawn the way the capture hands it over (the I420 luminance plane), with the code
 * small, off-centre and noisy, as a phone held up to a webcam is.
 */
class DesktopQrScanTest {

    /** The QR form of a person's contact code: `CIRISV4` and ungrouped base32, as long as a real one. */
    private val payload = "CIRISV4" + buildString {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val r = Random(376)
        repeat(262) { append(alphabet[r.nextInt(alphabet.length)]) }
    }

    /** A 640x480 luminance frame with the code drawn at [scale] pixels a module, its top-left at ([x], [y]). */
    private fun frame(text: String, scale: Int = 3, x: Int = 150, y: Int = 60, noise: Int = 24, invert: Boolean = false): ByteArray {
        val w = 640
        val h = 480
        val m = QRCodeWriter().encode(
            text, BarcodeFormat.QR_CODE, 0, 0,
            mapOf(EncodeHintType.MARGIN to 4, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M),
        )
        val r = Random(7)
        val luma = ByteArray(w * h) { (110 + r.nextInt(noise)).toByte() } // a dim room
        for (my in 0 until m.height) for (mx in 0 until m.width) {
            val dark = m.get(mx, my) != invert
            val v = if (dark) 30 else 220
            for (dy in 0 until scale) for (dx in 0 until scale) {
                val px = x + mx * scale + dx
                val py = y + my * scale + dy
                if (px in 0 until w && py in 0 until h) luma[py * w + px] = (v + r.nextInt(noise) - noise / 2).coerceIn(0, 255).toByte()
            }
        }
        return luma
    }

    private fun mirrored(luma: ByteArray, w: Int = 640, h: Int = 480) = ByteArray(luma.size).also { out ->
        for (row in 0 until h) for (col in 0 until w) out[row * w + col] = luma[row * w + w - 1 - col]
    }

    @Test
    fun aContactCodeOnAPhoneHeldToTheWebcamReads() {
        assertEquals(payload, QrFrameReader().read(frame(payload), 640, 480))
    }

    @Test
    fun aMirroredFrameStillReads() {
        // Some capture devices deliver the picture mirrored; the reader tries the mirror too.
        assertEquals(payload, QrFrameReader().read(mirrored(frame(payload)), 640, 480))
    }

    @Test
    fun aDarkModeCodeReads() {
        assertEquals(payload, QrFrameReader().read(frame(payload, invert = true), 640, 480))
    }

    @Test
    fun aFrameWithNoCodeReadsNothing() {
        val empty = ByteArray(640 * 480) { (100 + (it % 7)).toByte() }
        val reader = QrFrameReader()
        assertNull(reader.read(empty, 640, 480))
        assertNull(reader.read(empty, 640, 480))
    }

    @Test
    fun accessIsGrantedOnlyWithTheCaptureLibraryAndACamera() {
        assertEquals(QrCameraAccess.Granted, desktopQrAccess(libraryLoaded = true, hasCamera = true))
        // No FFmpeg natives (ciris-holon missing): the paste sentence, no button.
        assertEquals(QrCameraAccess.Unavailable(QrScanUnavailable.PLATFORM), desktopQrAccess(libraryLoaded = false, hasCamera = true))
        assertEquals(QrCameraAccess.Unavailable(QrScanUnavailable.PLATFORM), desktopQrAccess(libraryLoaded = false, hasCamera = false))
        assertEquals(QrCameraAccess.Unavailable(QrScanUnavailable.NO_CAMERA), desktopQrAccess(libraryLoaded = true, hasCamera = false))
    }
}
