package ai.ciris.mobile.shared.calls.media

/** The browser has no files to read and no test mode (TestAutomation.isEnabled is false): nothing is ever supplied. */
actual fun platformMediaFiles(): MediaFiles = object : MediaFiles {
    override fun directory(): String? = null
    override fun exists(path: String): Boolean = false
    override fun open(path: String): MediaBytes =
        throw SuppliedMediaException(SuppliedMediaReason.NO_FILES_HERE, "the browser reads no files")
    override fun write(path: String, bytes: ByteArray) =
        throw SuppliedMediaException(SuppliedMediaReason.NO_FILES_HERE, "the browser writes no files")
}
