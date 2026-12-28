package ai.ciris.mobile.shared.calls.media

import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter

actual fun VideoFrame.toPainter(): Painter = BitmapPainter(toImageBitmap())

/** Not built here yet (CSD-134 §2.9): today's sizes. */
actual fun largeVideoCodecs(): List<String> = emptyList()

actual fun deviceShows(): List<Shows>? = null

/** Not asked: nothing large is sent from here. */
actual fun devicePower() = DevicePower()

actual fun createLargeVideoEncoder(codec: String, width: Int, height: Int, fps: Int, bitrate: Int): VideoEncoder? = null
