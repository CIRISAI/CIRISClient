package ai.ciris.mobile.shared.platform

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.sun.jna.Callback
import com.sun.jna.NativeLibrary
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import com.sun.jna.Structure
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections

/** `ASAuthorizationAppleIDButton` (macOS 10.15 and on), drawn once into a picture on the system's main thread. */
actual suspend fun appleButtonPicture(width: Int, height: Int, corner: Int, white: Boolean): ImageBitmap? {
    if (SystemFileDialog.os() != SystemFileDialog.Os.MAC || width <= 0 || height <= 0) return null
    val drawn = CompletableDeferred<ByteArray?>()
    val work = MainThreadWork {
        drawn.complete(
            try { AppleButtonDrawing.draw(width.toDouble(), height.toDouble(), corner.toDouble(), white) } catch (t: Throwable) { PlatformLogger.w("AppleButton", "not drawn: ${errorForLog(t)}"); null },
        )
    }
    // Held for good: the system may call it after the wait below is over, and it must still be there then.
    handedOver += work
    return try {
        val system = NativeLibrary.getInstance("System")
        system.getFunction("dispatch_async_f").invokeVoid(arrayOf(system.getGlobalVariableAddress("_dispatch_main_q"), null, work))
        withTimeoutOrNull(3_000) { drawn.await() }?.let { org.jetbrains.skia.Image.makeFromEncoded(it).toComposeImageBitmap() }
    } catch (e: LinkageError) {
        null
    }
}

private val handedOver: MutableList<Callback> = Collections.synchronizedList(mutableListOf())

internal fun interface MainThreadWork : Callback { fun invoke(context: Pointer?) }

private object AppleButtonDrawing {
    @Structure.FieldOrder("x", "y", "width", "height")
    class Rect(@JvmField var width: Double = 0.0, @JvmField var height: Double = 0.0) : Structure(), Structure.ByValue {
        @JvmField var x: Double = 0.0
        @JvmField var y: Double = 0.0
    }

    private const val SIGN_IN = 0L
    private const val WHITE = 0L
    private const val BLACK = 2L
    private const val PNG = 4L

    private val objc by lazy { NativeLibrary.getInstance("objc") }
    private fun type(name: String): Pointer? = objc.getFunction("objc_getClass").invokePointer(arrayOf(name))
    private fun words(to: Pointer?, what: String, a: Array<out Any?>): Array<Any?> = arrayOf(to, objc.getFunction("sel_registerName").invokePointer(arrayOf(what)), *a)
    private fun ask(to: Pointer?, what: String, vararg a: Any?): Pointer? = objc.getFunction("objc_msgSend").invokePointer(words(to, what, a))
    private fun tell(to: Pointer?, what: String, vararg a: Any?) = objc.getFunction("objc_msgSend").invokeVoid(words(to, what, a))

    fun draw(width: Double, height: Double, corner: Double, white: Boolean): ByteArray? {
        NativeLibrary.getInstance("/System/Library/Frameworks/AuthenticationServices.framework/AuthenticationServices")
        val pool = ask(ask(type("NSAutoreleasePool"), "alloc"), "init")
        try {
            val kind = type("ASAuthorizationAppleIDButton") ?: return null
            val button = ask(ask(kind, "alloc"), "initWithAuthorizationButtonType:authorizationButtonStyle:", NativeLong(SIGN_IN), NativeLong(if (white) WHITE else BLACK)) ?: return null
            val whole = Rect(width, height)
            tell(button, "setFrame:", whole)
            tell(button, "setCornerRadius:", corner)
            tell(button, "layoutSubtreeIfNeeded")
            val picture = ask(button, "bitmapImageRepForCachingDisplayInRect:", whole)
            tell(button, "cacheDisplayInRect:toBitmapImageRep:", whole, picture)
            val png = ask(picture, "representationUsingType:properties:", NativeLong(PNG), ask(type("NSDictionary"), "dictionary"))
            val size = objc.getFunction("objc_msgSend").invokeLong(words(png, "length", emptyArray())).toInt()
            val bytes = ask(png, "bytes")?.takeIf { size > 0 }?.getByteArray(0, size)
            tell(button, "release")
            return bytes
        } finally {
            tell(pool, "release")
        }
    }
}
