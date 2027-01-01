package ai.ciris.mobile.shared.sounds

import java.io.File
import kotlin.test.Test

/**
 * Not a check: the way to hear the sounds before they ship. With `CIRIS_SOUNDS_OUT` naming a directory, it writes each
 * sound there as a WAV file, a ring as two rounds of it (`call-bell.wav`, `message-chime.wav`). Without it, nothing.
 */
class SoundsToHearTest {
    @Test fun writesTheSoundsWhereAsked() {
        val out = System.getenv("CIRIS_SOUNDS_OUT")?.takeIf { it.isNotBlank() }?.let(::File) ?: return
        out.mkdirs()
        for ((kind, sounds) in listOf("call" to Sounds.calls, "message" to Sounds.messages)) for (sound in sounds) {
            val once = sound.wav()
            val file = File(out, "$kind-${sound.name}.wav")
            if (sound.cycleMs == 0) file.writeBytes(once) else {
                // Two rounds, so the quiet between them is heard too: the head's two lengths cover both.
                val data = once.copyOfRange(44, once.size)
                fun le(v: Int) = ByteArray(4) { i -> (v shr (8 * i)).toByte() }
                file.writeBytes(once.copyOfRange(0, 4) + le(36 + data.size * 2) + once.copyOfRange(8, 40) + le(data.size * 2) + data + data)
            }
        }
    }
}
