package ai.ciris.mobile.shared.models.drive

/**
 * Whether and how an opened file renders (CC 5.3.2.12 `render-tier`; the
 * section was numbered 5.3.2.6 when this was written).
 *
 * The decision comes from the bytes and this client's policy, never from a
 * claim in the descriptor. The leading bytes are sniffed, and the sniffed
 * essence must EQUAL the declared type. A mismatch is a refusal, not a
 * correction. So a sender cannot widen what renders here by labelling a page
 * `text/plain`.
 *
 * The client renders only Tier A `text/plain` itself. Tier A images, audio and
 * video render from the node's rendition. `FSD/MEDIA_EDGE.md` §7's rule is that a client
 * renders only bytes produced by a memory-safe encoder we control. CIRISServer
 * has not built that pipeline yet (#614), so those formats are named as
 * waiting, not decoded here.
 *
 * **Data after a picture's end marker** (CIRISClient#474, CSD-007 §2). A PNG
 * or JPEG is drawn from its own bytes, which stop at its end marker, so what
 * follows the marker never decides the tier. It decides what is SAVED
 * ([Save]): a camera's own trailer goes with the file, anything else is left
 * out of the copy ([ImageTrailer]). A cut is possible only where the picture's
 * end is known; a second file that cannot be cut away is still a
 * [Decision.Polyglot].
 *
 * Full-SHA verification (CC 5.3.2.11, once 5.3.2.5) happens BEFORE this:
 * [DigestCheck] compares the bytes to the `content_digest` the node states on
 * the read (CIRISServer 0.5.217, #641), and bytes that fail it never reach
 * [decide].
 */
object RenderTier {

    sealed interface Decision {
        /** Tier A text: valid UTF-8, with every bidi control made visible. */
        data class Text(val visible: String) : Decision

        /** Tier A media: renders only from the node's safe rendition, which does not exist yet. */
        data class AwaitingNodeRendition(val format: String) : Decision

        /** Tier B raw / Tier C download (PDF, HEIC, WebM, over-cap, unknown binary…): no preview, a copy may be saved. */
        data class DownloadOnly(val format: String) : Decision

        /** Tier C refuse (HTML, SVG, archives, executables…): never rendered here. */
        data class Refused(val format: String) : Decision

        /** Claimed as text, but not valid UTF-8. A replacement character would be a guess. */
        data object NotUtf8 : Decision

        /** The bytes are not what the file says it is. CC 5.3.2.12: a refusal, not a correction. */
        data class Mismatch(val declared: String, val sniffed: String) : Decision

        /**
         * A second file rides inside this one and cannot be cut away: a ZIP
         * directory in a file that is not an archive, anywhere but after a
         * picture's own end marker (that case is [Save.PictureOnly]).
         */
        data class Polyglot(val format: String) : Decision
    }

    /** What "Save a copy" does with an opened file. */
    sealed interface Save {
        /** Offered: the bytes exactly as they arrived. */
        data object AsReceived : Save

        /**
         * Offered, for the picture alone: the first [length] bytes, through its
         * end marker. What followed the marker is not a camera's own trailer,
         * so it is not saved, and the sheet says so.
         */
        data class PictureOnly(val length: Int) : Save

        /** Not offered: this kind of file, or the name it would be saved under, runs code when opened. */
        data object RunsCode : Save

        /** Not offered: the file is not what it says it is (a [Decision.Mismatch] or a [Decision.Polyglot]). */
        data object Disguised : Save
    }

    /** What an opened file shows and what saving it does. */
    data class Inspection(val decision: Decision, val save: Save)

    /** [decide] and [save] together, walking [bytes] once. */
    fun inspect(declared: String?, fileName: String, bytes: ByteArray, policy: MediaPolicy = MediaPolicy.RECOMMENDED): Inspection {
        val sniffed = sniff(bytes)
        val extent = ImageTrailer.of(sniffed, bytes)
        val decision = decide(declared, bytes, policy, sniffed, extent)
        return Inspection(decision, save(decision, fileName, sniffed, extent))
    }

    /** The one decision for [bytes] that claim to be [declared]. */
    fun decide(declared: String?, bytes: ByteArray, policy: MediaPolicy = MediaPolicy.RECOMMENDED): Decision {
        val sniffed = sniff(bytes)
        return decide(declared, bytes, policy, sniffed, ImageTrailer.of(sniffed, bytes))
    }

    private fun decide(declared: String?, bytes: ByteArray, policy: MediaPolicy, sniffed: String, extent: ImageTrailer.Extent?): Decision {
        val claim = essence(declared)
        // A hidden second file first: its bytes can also confuse every check below. An archive
        // directory AFTER a picture's end marker is not this: the picture is cut free of it on save.
        if (sniffed != ZIP && ImageTrailer.hasZipDirectory(bytes, until = extent?.end ?: bytes.size)) {
            return Decision.Polyglot(claim ?: sniffed)
        }
        if (claim != null && claim != OCTET && sniffed != OCTET && claim != sniffed) {
            return Decision.Mismatch(claim, sniffed)
        }
        if (claim == TEXT_PLAIN && sniffed == OCTET) return Decision.NotUtf8

        val cap = policy.tierA[sniffed]
        return when {
            sniffed in TIER_C_REFUSE -> Decision.Refused(sniffed)
            // An absent claim can never EQUAL a sniffed essence, so it never renders.
            cap == null || claim != sniffed -> Decision.DownloadOnly(if (sniffed == OCTET) (claim ?: OCTET) else sniffed)
            bytes.size > cap -> Decision.DownloadOnly(sniffed)
            sniffed == TEXT_PLAIN -> {
                val text = bytes.decodeToStringOrNull() ?: return Decision.NotUtf8
                Decision.Text(showBidiControls(text.removePrefix("﻿")))
            }
            else -> Decision.AwaitingNodeRendition(sniffed)
        }
    }

    /**
     * What "Save a copy" does. It is never offered for a mismatch or a
     * polyglot, because a disguised file is the attack. It is never offered
     * for a kind of file that runs code when opened, judged by the name it
     * will be SAVED under and by the sniffed bytes (CC 5.3.2.12:
     * "dangerous-extension block on save"). A picture followed by data that is
     * not a camera's own trailer is saved as the picture alone.
     */
    fun save(decision: Decision, fileName: String, bytes: ByteArray): Save {
        val sniffed = sniff(bytes)
        return save(decision, fileName, sniffed, ImageTrailer.of(sniffed, bytes))
    }

    private fun save(decision: Decision, fileName: String, sniffed: String, extent: ImageTrailer.Extent?): Save {
        if (decision is Decision.Mismatch || decision is Decision.Polyglot) return Save.Disguised
        if (sniffed in RUNS_CODE) return Save.RunsCode
        if (fileName.substringAfterLast('.', "").lowercase() in DANGEROUS_EXTENSIONS) return Save.RunsCode
        return if (extent?.after == ImageTrailer.After.Extra) Save.PictureOnly(extent.end) else Save.AsReceived
    }

    /** Whether "Save a copy" is offered at all ([save]). */
    fun saveAllowed(decision: Decision, fileName: String, bytes: ByteArray): Boolean =
        save(decision, fileName, bytes).let { it is Save.AsReceived || it is Save.PictureOnly }

    /** The bytes "Save a copy" writes under [save], or null where it is not offered. */
    fun bytesToSave(save: Save, bytes: ByteArray): ByteArray? = when (save) {
        Save.AsReceived -> bytes
        is Save.PictureOnly -> bytes.copyOf(save.length)
        Save.RunsCode, Save.Disguised -> null
    }

    /**
     * The type to DECLARE to anything downstream — the platform's saver, a
     * viewer, the sheet's own header. It is the sniffed essence, never the
     * label the row carries (CC 5.3.2.12; `FSD/MEDIA_EDGE.md` §4): a label is a
     * claim, and a claim that survived [decide] only did so by EQUALLING the
     * bytes or by claiming nothing. Unknown bytes are `application/octet-stream`.
     */
    fun typeToDeclare(bytes: ByteArray): String = sniff(bytes)

    /** The media-type essence: lowercased, parameters dropped, common aliases folded. */
    fun essence(mediaType: String?): String? {
        val e = mediaType?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return ALIASES[e] ?: e
    }

    /**
     * The essence the leading bytes show: a masked-prefix table plus the
     * `ftyp` brand, `FSD/MEDIA_EDGE.md` §4 step 2. No libmagic. Unknown binary is
     * `application/octet-stream`.
     */
    fun sniff(bytes: ByteArray): String {
        fun at(i: Int) = if (i < bytes.size) bytes[i].toInt() and 0xFF else -1
        fun ascii(from: Int, s: String) = s.indices.all { at(from + it) == s[it].code }
        return when {
            ascii(0, "\u0089PNG\r\n\u001A\n") -> "image/png"
            at(0) == 0xFF && at(1) == 0xD8 && at(2) == 0xFF -> "image/jpeg"
            ascii(0, "GIF87a") || ascii(0, "GIF89a") -> "image/gif"
            ascii(0, "RIFF") && ascii(8, "WEBP") -> "image/webp"
            ascii(0, "RIFF") && ascii(8, "WAVE") -> "audio/wav"
            ascii(0, "%PDF-") -> "application/pdf"
            ascii(4, "ftyp") -> when {
                ascii(8, "M4A ") -> "audio/mp4"
                ascii(8, "heic") || ascii(8, "heix") || ascii(8, "mif1") -> "image/heic"
                ascii(8, "avif") -> "image/avif"
                ascii(8, "qt  ") -> "video/quicktime"
                else -> "video/mp4"
            }
            at(0) == 0x1A && at(1) == 0x45 && at(2) == 0xDF && at(3) == 0xA3 -> "video/webm"
            ascii(0, "OggS") -> "audio/ogg"
            ascii(0, "fLaC") -> "audio/flac"
            ascii(0, "ID3") || (at(0) == 0xFF && at(1) >= 0xE0 && at(1) != 0xFF) -> "audio/mpeg"
            ascii(0, "PK\u0003\u0004") || ascii(0, "PK\u0005\u0006") -> ZIP
            ascii(0, "\u007FELF") -> EXECUTABLE
            ascii(0, "MZ") && isPortableExecutable(bytes) -> EXECUTABLE
            at(0) == 0xCF && at(1) == 0xFA && at(2) == 0xED && at(3) == 0xFE -> EXECUTABLE // Mach-O
            ascii(0, "#!") -> SCRIPT
            else -> sniffText(bytes)
        }
    }

    /** Text, or markup that must not pass as `text/plain`. */
    private fun sniffText(bytes: ByteArray): String {
        if (bytes.isEmpty()) return TEXT_PLAIN
        val head = bytes.copyOfRange(0, minOf(bytes.size, SNIFF_BYTES))
        if (head.any { it.toInt() == 0 }) return OCTET
        // A head cut mid-character is still text: drop up to three trailing bytes of a partial sequence.
        val cut = if (bytes.size > head.size) 3 else 0
        val text = (0..cut).firstNotNullOfOrNull { head.copyOfRange(0, head.size - it).decodeToStringOrNull() }
            ?: return OCTET
        val lead = text.removePrefix("﻿").trimStart().lowercase()
        return when {
            lead.startsWith("<svg") || (lead.startsWith("<?xml") && "<svg" in lead) -> "image/svg+xml"
            lead.startsWith("<!doctype html") || lead.startsWith("<html") || lead.startsWith("<script") ||
                lead.startsWith("<head") || lead.startsWith("<body") || lead.startsWith("<iframe") -> "text/html"
            else -> TEXT_PLAIN
        }
    }

    /** `MZ` alone is two letters of text; a PE file also carries `PE\0\0` where `e_lfanew` (0x3C) points. */
    private fun isPortableExecutable(bytes: ByteArray): Boolean {
        if (bytes.size < 0x40) return false
        val off = (bytes[0x3C].toInt() and 0xFF) or ((bytes[0x3D].toInt() and 0xFF) shl 8) or
            ((bytes[0x3E].toInt() and 0xFF) shl 16) or ((bytes[0x3F].toInt() and 0xFF) shl 24)
        if (off < 0 || off + 4 > bytes.size) return false
        return bytes[off].toInt() == 'P'.code && bytes[off + 1].toInt() == 'E'.code && bytes[off + 2].toInt() == 0 && bytes[off + 3].toInt() == 0
    }

    private fun ByteArray.decodeToStringOrNull(): String? =
        try { decodeToString(throwOnInvalidSequence = true) } catch (_: CharacterCodingException) { null }

    /**
     * Every bidi control shown as a visible mark, so text cannot read one way
     * and mean another (CC 5.3.2.12 Tier A text: "bidi controls rendered visibly").
     */
    fun showBidiControls(text: String): String = buildString(text.length) {
        for (c in text) append(BIDI_MARKS[c] ?: c.toString())
    }

    /** `FSD/MEDIA_EDGE.md` §4 step 2: "the first 2 KB". */
    private const val SNIFF_BYTES = 2048

    private const val TEXT_PLAIN = "text/plain"
    private const val OCTET = "application/octet-stream"
    private const val ZIP = "application/zip"
    private const val EXECUTABLE = "application/x-executable"
    private const val SCRIPT = "text/x-script"

    private val ALIASES = mapOf(
        "image/jpg" to "image/jpeg", "image/pjpeg" to "image/jpeg",
        "audio/mp3" to "audio/mpeg", "audio/x-m4a" to "audio/mp4", "audio/m4a" to "audio/mp4",
        "image/heif" to "image/heic", "audio/x-wav" to "audio/wav", "audio/wave" to "audio/wav",
        "application/x-zip-compressed" to "application/zip",
    )

    /** CC 5.3.2.12 Tier C refuse (the formats this sniff can name). */
    private val TIER_C_REFUSE = setOf("text/html", "image/svg+xml", ZIP, EXECUTABLE, SCRIPT)

    /** Sniffed kinds that run code when opened, whatever they are named. */
    private val RUNS_CODE = setOf("text/html", "image/svg+xml", EXECUTABLE, SCRIPT)

    /** Names that run code when opened. */
    private val DANGEROUS_EXTENSIONS = setOf(
        "exe", "com", "scr", "msi", "msp", "bat", "cmd", "pif", "cpl", "dll", "sys", "lnk", "hta", "reg",
        "js", "jse", "mjs", "vbs", "vbe", "wsf", "wsh", "ps1", "psm1", "sh", "bash", "zsh", "command", "csh",
        "app", "dmg", "pkg", "deb", "rpm", "apk", "aab", "ipa", "jar", "appimage", "run", "bin",
        "html", "htm", "xhtml", "shtml", "svg", "svgz", "xml", "mht", "mhtml", "url", "webloc", "desktop",
        "docm", "xlsm", "pptm", "iso", "img", "vhd", "vhdx",
    )

    private val BIDI_MARKS: Map<Char, String> = mapOf(
        '‪' to "⟨LRE⟩", '‫' to "⟨RLE⟩", '‬' to "⟨PDF⟩", '‭' to "⟨LRO⟩", '‮' to "⟨RLO⟩",
        '⁦' to "⟨LRI⟩", '⁧' to "⟨RLI⟩", '⁨' to "⟨FSI⟩", '⁩' to "⟨PDI⟩",
        '‎' to "⟨LRM⟩", '‏' to "⟨RLM⟩", '؜' to "⟨ALM⟩",
    )
}
