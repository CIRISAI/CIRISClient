package ai.ciris.mobile.shared.platform

import com.sun.jna.NativeLibrary
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import com.sun.jna.ptr.DoubleByReference
import com.sun.jna.ptr.IntByReference
import kotlin.math.sqrt

/**
 * macOS's own reader of photos (ImageIO), for what the JVM can't read: the HEIC an iPhone takes. All in memory: the
 * photo is never written down for it. Only for a photo the person picked here (CC 5.3.2.12).
 */
internal object MacPhotos {
    val here: Boolean by lazy { SystemFileDialog.os() == SystemFileDialog.Os.MAC && runCatching { cf; io }.isSuccess }

    private val cf: NativeLibrary by lazy { NativeLibrary.getInstance("CoreFoundation") }
    private val io: NativeLibrary by lazy { NativeLibrary.getInstance("ImageIO") }

    private const val UTF8 = 0x08000100
    private const val INT = 9
    private const val DOUBLE = 13

    private fun NativeLibrary.of(name: String): Pointer = getGlobalVariableAddress(name).getPointer(0)
    private fun NativeLibrary.ask(name: String, vararg a: Any?): Pointer? = getFunction(name).invokePointer(arrayOf(*a))
    private fun NativeLibrary.tell(name: String, vararg a: Any?) = getFunction(name).invokeVoid(arrayOf(*a))

    /** What Core Foundation makes here is let go of at the end, the last first. */
    private class Held(private val release: (Pointer) -> Unit) : AutoCloseable {
        private val all = ArrayDeque<Pointer>()
        fun hold(p: Pointer?): Pointer? = p?.also { all.addFirst(it) }
        override fun close() = all.forEach(release)
    }

    private fun number(of: Pointer, key: Pointer): Double? {
        val n = cf.ask("CFDictionaryGetValue", of, key) ?: return null
        val read = DoubleByReference()
        cf.getFunction("CFNumberGetValue").invokeInt(arrayOf(n, DOUBLE, read))
        return read.value
    }

    /** [photo] as a JPEG of no more than [pixels] with what it says of itself, its way up too; null where macOS can't read it. */
    fun jpeg(photo: ByteArray, pixels: Long, quality: Int): ByteArray? =
        if (photo.isEmpty() || !here) null else Held { cf.tell("CFRelease", it) }.use { made(it, photo, pixels, quality) }

    private fun made(h: Held, photo: ByteArray, pixels: Long, quality: Int): ByteArray? {
        val data = h.hold(cf.ask("CFDataCreate", null, photo, NativeLong(photo.size.toLong()))) ?: return null
        val source = h.hold(io.ask("CGImageSourceCreateWithData", data, null)) ?: return null
        val said = h.hold(io.ask("CGImageSourceCopyPropertiesAtIndex", source, NativeLong(0), null)) ?: return null
        val wide = number(said, io.of("kCGImagePropertyPixelWidth")) ?: return null
        val high = number(said, io.of("kCGImagePropertyPixelHeight")) ?: return null
        // What it says is handed over by name: of a photo that is made smaller too, ImageIO drops place, time and camera without a word.
        val how = h.hold(cf.ask("CFDictionaryCreateMutableCopy", null, NativeLong(0), said)) ?: return null
        fun set(key: String, kind: Int, value: Any) {
            val n = h.hold(cf.ask("CFNumberCreate", null, kind, value)) ?: return
            cf.tell("CFDictionarySetValue", how, io.of(key), n)
        }
        set("kCGImageDestinationLossyCompressionQuality", DOUBLE, DoubleByReference(quality / 100.0))
        if (wide * high > pixels) set("kCGImageDestinationImageMaxPixelSize", INT, IntByReference((maxOf(wide, high) * sqrt(pixels / (wide * high))).toInt()))
        val out = h.hold(cf.ask("CFDataCreateMutable", null, NativeLong(0))) ?: return null
        val kind = h.hold(cf.ask("CFStringCreateWithCString", null, "public.jpeg", UTF8)) ?: return null
        val writer = h.hold(io.ask("CGImageDestinationCreateWithData", out, kind, NativeLong(1), null)) ?: return null
        io.tell("CGImageDestinationAddImageFromSource", writer, source, NativeLong(0), how)
        if (io.getFunction("CGImageDestinationFinalize").invokeInt(arrayOf(writer)) and 0xff == 0) return null
        val size = cf.getFunction("CFDataGetLength").invokeLong(arrayOf(out)).toInt()
        return cf.ask("CFDataGetBytePtr", out)?.takeIf { size > 0 }?.getByteArray(0, size)
    }
}
