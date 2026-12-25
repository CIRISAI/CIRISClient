package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.ColorTheme
import ai.ciris.mobile.shared.ui.theme.Ground
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.File

/** What the first-run part tests and the preview share: English, the theme, automation, a scene. */
internal object FirstRunKit {

    /** English, loaded the way the app loads it (classpath bundle), once. */
    val english: LocalizationManager by lazy {
        LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader())
            .also { runBlocking { it.initialize() } }
    }

    data class Box(val x: Int, val y: Int, val w: Int, val h: Int, val text: String?)

    val registered = mutableMapOf<String, Box>()

    fun arm() = TestAutomation.configure(
        onRegister = { tag, x, y, w, h, text -> registered[tag] = Box(x, y, w, h, text) },
        onUnregister = { registered.remove(it) },
        onSetScreen = {},
        onClear = { registered.clear() },
        isEnabled = { true },
    )

    fun disarm() {
        registered.clear()
        TestAutomation.configure(
            onRegister = { _, _, _, _, _, _ -> },
            onUnregister = {},
            onSetScreen = {},
            onClear = {},
            isEnabled = { false },
        )
    }

    @Composable
    fun Themed(ground: Ground = Ground.PAPER, reduced: Boolean = false, content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalLocalization provides english, LocalReducedMotion provides reduced) {
            CirisTheme(ground = ground, accent = ColorTheme.SCARLET, content = content)
        }
    }

    /**
     * A scene with its own clock: [frames] advances it ~16 ms a frame.
     *
     * Every `render` is a new Skia [Image] whose pixels are NATIVE memory (a 1280x800
     * window at 1.5x is 9 MB a frame). The JVM sees a few bytes of wrapper, so heap
     * pressure never comes and the Cleaner never runs: on the 16 GB Linux runner the
     * preview tests grew the test JVM by ~15 GB in 40 s and took the runner down
     * (CI run 48854810361). So each frame is closed when the next replaces it, and the
     * last one when the scene closes. The [Image] [frames] returns is valid until the
     * next [frames] call or [close].
     *
     * A page that asks a device takes [main]: what the device answers is taken up before each frame.
     */
    class Scene(
        widthDp: Int, heightDp: Int, density: Float, fontScale: Float = 1f, private val main: OneThread? = null, content: @Composable () -> Unit,
    ) : AutoCloseable {
        val widthPx = (widthDp * density).toInt()
        val heightPx = (heightDp * density).toInt()
        private val scene = ImageComposeScene(widthPx, heightPx, Density(density, fontScale), main ?: Dispatchers.Unconfined, content)
        private var t = 0L
        var last: Image? = null; private set

        fun frames(n: Int = 1): Image {
            repeat(n) {
                main?.turn()
                val next = scene.render(t)
                last?.close()
                last = next
                t += 16_000_000L
            }
            return last!!
        }

        override fun close() {
            last?.close()
            last = null
            scene.close()
        }
    }

    fun writePng(image: Image, file: File) {
        file.parentFile.mkdirs()
        image.encodeToData(EncodedImageFormat.PNG)!!.use { file.writeBytes(it.bytes) }
    }
}
