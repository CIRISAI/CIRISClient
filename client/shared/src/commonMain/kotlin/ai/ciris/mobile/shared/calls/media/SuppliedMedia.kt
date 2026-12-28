package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.folderForLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Which device a supplied file stands in for. [wire] is the `/inject-media` `kind`. */
enum class SuppliedKind(val wire: String, val fileNames: List<String>) {
    CAMERA("camera", listOf("camera.y4m")),
    MICROPHONE("microphone", listOf("microphone.wav", "microphone.pcm")),
    SCREEN("screen", listOf("screen.y4m"));

    companion object {
        fun of(wire: String): SuppliedKind? = entries.firstOrNull { it.wire == wire }
    }
}

/** The platform's half: where a runner's files live, and reading and writing them. Nothing else. */
interface MediaFiles {
    /**
     * The test-media directory: desktop `CIRIS_TEST_MEDIA_DIR` (else `$CIRIS_HOME/test-media`),
     * Android `<files dir>/test-media`, iOS `Documents/test-media`; null where there is none.
     */
    fun directory(): String?
    fun exists(path: String): Boolean
    /** Throws [SuppliedMediaException] (NOT_FOUND, UNREADABLE) when it cannot. */
    fun open(path: String): MediaBytes
    /** Writes [bytes] to [path], creating its directory; throws [SuppliedMediaException] (UNREADABLE) when it cannot. */
    fun write(path: String, bytes: ByteArray)
}

expect fun platformMediaFiles(): MediaFiles

/** What opening one kind's supplied file came to. */
sealed interface Supply<out T> {
    /** Nothing supplied for this kind: the test pattern and tone stay. */
    data object None : Supply<Nothing>
    data class Ready<T>(val source: T, val path: String, val description: String) : Supply<T>
    data class Refused(val path: String?, val reason: SuppliedMediaReason, val detail: String) : Supply<Nothing>
}

/**
 * The supplied media of this run (test mode only). A file reaches it two ways:
 *  - by name in the [MediaFiles.directory] (`camera.y4m`, `microphone.wav` or
 *    `microphone.pcm`, `screen.y4m`), so a runner can put files in place before
 *    the app starts (desktop env, `adb push` + `run-as cp`, `simctl` container);
 *  - by `/inject-media`, which names a path or carries the bytes
 *    ([TestAutomationHandler.handleInjectMedia]); a named path wins over the directory.
 *
 * Every entry point asks [testMode] first: outside test mode nothing is found,
 * nothing is supplied and nothing is written, whatever is on disk.
 *
 * A refusal is kept per kind in [refusals], so the call screen can carry the
 * reason in its test tag; supplying that kind again clears it.
 */
class SuppliedMedia(
    val testMode: () -> Boolean,
    private val files: MediaFiles,
) {
    /** Paths named by `/inject-media`; a flow so the automation server's thread and the call's agree. */
    private val named = MutableStateFlow<Map<SuppliedKind, String>>(emptyMap())
    private val _refusals = MutableStateFlow<Map<SuppliedKind, String>>(emptyMap())
    /** Per kind, `<reason token>: <detail>` of the last refusal. */
    val refusals: StateFlow<Map<SuppliedKind, String>> = _refusals.asStateFlow()

    /**
     * The file this kind would use now, or null for none. Throws AMBIGUOUS when the
     * directory holds more than one candidate and none was named.
     */
    fun pathFor(kind: SuppliedKind): String? {
        if (!testMode()) return null
        named.value[kind]?.let { return it }
        val dir = files.directory() ?: return null
        val found = kind.fileNames.map { "$dir/$it" }.filter { files.exists(it) }
        if (found.size > 1) throw SuppliedMediaException(SuppliedMediaReason.AMBIGUOUS, found.joinToString(" and "))
        return found.firstOrNull()
    }

    /** True when this kind has a file to use (good or not: a bad one is refused when opened, not skipped). */
    fun has(kind: SuppliedKind): Boolean = try {
        pathFor(kind) != null
    } catch (e: SuppliedMediaException) {
        true
    }

    /** The file's name, for the share choice's title: a name the runner chose, not a UI string. */
    fun nameOf(kind: SuppliedKind): String? = runCatching { pathFor(kind) }.getOrNull()?.substringAfterLast('/')

    /** Name [path] as [kind]'s file, after checking it reads. Answers what it holds; throws the refusal. */
    fun supplyPath(kind: SuppliedKind, path: String): String {
        if (!testMode()) throw SuppliedMediaException(SuppliedMediaReason.NOT_TEST_MODE, "supplied media is for test mode only")
        val description = checkFile(kind, path)
        named.update { it + (kind to path) }
        _refusals.update { it - kind }
        PlatformLogger.i(TAG, "[supplied] ${kind.wire} = ${folderForLog(path)} ($description)")
        return description
    }

    /** Write [bytes] into the test-media directory as [kind]'s file, then [supplyPath] it. Answers the path and what it holds. */
    fun supplyBytes(kind: SuppliedKind, bytes: ByteArray): Pair<String, String> {
        if (!testMode()) throw SuppliedMediaException(SuppliedMediaReason.NOT_TEST_MODE, "supplied media is for test mode only")
        if (bytes.isEmpty()) throw SuppliedMediaException(SuppliedMediaReason.EMPTY, "no bytes")
        val dir = files.directory() ?: throw SuppliedMediaException(SuppliedMediaReason.NO_FILES_HERE, "no test-media directory on this platform")
        val name = when (kind) {
            SuppliedKind.MICROPHONE -> if (bytes.size >= 4 && bytes.decodeToString(0, 4) == "RIFF") "microphone.wav" else "microphone.pcm"
            else -> kind.fileNames.first()
        }
        val path = "$dir/$name"
        // Checked before it is written: a refused file never replaces a good one.
        describe(kind, ByteArrayMediaBytes(bytes))
        files.write(path, bytes)
        return path to supplyPath(kind, path)
    }

    /** Back to the pattern or tone for [kind]: forget a named file (one in the directory still counts). */
    fun clear(kind: SuppliedKind) {
        named.update { it - kind }
        _refusals.update { it - kind }
    }

    /** The camera or screen clip as a source sending at most [maxW]x[maxH]. */
    fun video(kind: SuppliedKind, scope: CoroutineScope, maxW: Int, maxH: Int): Supply<VideoSource> =
        open(kind) { path ->
            val clip = Y4mClip.open(files.open(path))
            val vk = if (kind == SuppliedKind.SCREEN) VideoKind.SCREEN else VideoKind.CAMERA
            val src = FileVideoSource(scope, clip, vk, maxW, maxH) { e -> refused(kind, e) }
            Supply.Ready(src, path, "${clip.description}, sent at ${src.sendWidth}x${src.sendHeight}")
        }

    fun microphone(scope: CoroutineScope): Supply<AudioSource> =
        open(SuppliedKind.MICROPHONE) { path ->
            val clip = PcmClip.open(files.open(path))
            Supply.Ready(FileAudioSource(scope, clip) { e -> refused(SuppliedKind.MICROPHONE, e) }, path, clip.description)
        }

    private fun <T> open(kind: SuppliedKind, block: (String) -> Supply.Ready<T>): Supply<T> {
        var path: String? = null
        return try {
            path = pathFor(kind) ?: return Supply.None
            block(path).also { PlatformLogger.i(TAG, "[supplied] ${kind.wire} from ${folderForLog(path)}: ${it.description}") }
        } catch (e: SuppliedMediaException) {
            refused(kind, e)
            Supply.Refused(path, e.reason, e.message ?: e.reason.token)
        }
    }

    private fun refused(kind: SuppliedKind, e: SuppliedMediaException) {
        PlatformLogger.w(TAG, "[supplied] ${kind.wire} refused: ${errorForLog(e)}")
        _refusals.update { it + (kind to (e.message ?: e.reason.token)) }
    }

    private fun checkFile(kind: SuppliedKind, path: String): String {
        val bytes = files.open(path)
        return try { describe(kind, bytes) } finally { bytes.close() }
    }

    private fun describe(kind: SuppliedKind, bytes: MediaBytes): String = when (kind) {
        SuppliedKind.MICROPHONE -> PcmClip.open(bytes).description
        else -> Y4mClip.open(bytes).description
    }

    companion object {
        private const val TAG = "SuppliedMedia"

        /** The app's one instance: test mode as the app knows it, and this platform's files. */
        val shared: SuppliedMedia by lazy {
            SuppliedMedia({ ai.ciris.mobile.shared.platform.TestAutomation.isEnabled() }, platformMediaFiles())
        }

        /** The share choice's id: its button is `btn_call_share_pick_supplied_screen`. */
        const val SCREEN_CHOICE_ID = "supplied_screen"

        /**
         * The two sides of a camera's box and of a share's, read from the rule
         * ([VideoBox.CAMERA], [VideoBox.SHARE]) and written nowhere else: a supplied
         * clip is sent at the size a real camera or screen of its shape would be.
         */
        val CAMERA_MAX_W: Int get() = VideoBox.CAMERA.longSide
        val CAMERA_MAX_H: Int get() = VideoBox.CAMERA.shortSide
        val SCREEN_MAX_W: Int get() = VideoBox.SHARE.longSide
        val SCREEN_MAX_H: Int get() = VideoBox.SHARE.shortSide
    }
}

/**
 * In test mode with a screen clip supplied, the share picker offers that clip as
 * one more choice, so a runner can share without the OS picker (which no runner
 * can drive: MediaProjection's consent, ReplayKit, the browser's). On a phone it
 * is then the only choice. Choosing it starts the same share as a real screen:
 * the clip goes through the share's encoder and socket like captured pixels.
 */
class SuppliedSharePicker(private val real: SharePicker, private val supplied: SuppliedMedia) : SharePicker {
    override fun choices(): List<ShareChoice> {
        if (!supplied.has(SuppliedKind.SCREEN)) return real.choices()
        val title = supplied.nameOf(SuppliedKind.SCREEN) ?: SuppliedKind.SCREEN.fileNames.first()
        return real.choices() + ShareChoice(SuppliedMedia.SCREEN_CHOICE_ID, title, VideoKind.SCREEN)
    }

    override val unavailable: String?
        get() = if (supplied.has(SuppliedKind.SCREEN)) null else real.unavailable

    override fun pick(choice: ShareChoice?, onSource: (VideoSource?) -> Unit) {
        if (choice?.id != SuppliedMedia.SCREEN_CHOICE_ID) return real.pick(choice, onSource)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        // Where this device can send large pictures the clip comes at its own size, and the call makes it fit.
        val (w, h) = if (largeVideoCodecs().isEmpty()) SuppliedMedia.SCREEN_MAX_W to SuppliedMedia.SCREEN_MAX_H else VideoStep.P2160.longSide to VideoStep.P2160.longSide
        when (val r = supplied.video(SuppliedKind.SCREEN, scope, w, h)) {
            is Supply.Ready -> onSource(r.source)
            // Refused (said in refusals, and so on the screen's tag), or gone since the list was drawn.
            else -> onSource(null)
        }
    }
}

/** [this] as test mode sees it: unchanged outside test mode. */
fun SharePicker.withSuppliedMedia(supplied: SuppliedMedia = SuppliedMedia.shared): SharePicker =
    if (supplied.testMode()) SuppliedSharePicker(this, supplied) else this
