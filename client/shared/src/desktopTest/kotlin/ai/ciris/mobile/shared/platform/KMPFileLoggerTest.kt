package ai.ciris.mobile.shared.platform

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Android kept no app log: its path was built from `user.home`, and every write failed without a word (CIRISClient#646). */
class KMPFileLoggerTest {
    private val dir: File = Files.createTempDirectory("kmplog").toFile()

    @AfterTest fun tearDown() { KMPFileLogger.resetForTest(); dir.deleteRecursively() }

    @Test
    fun androidKeepsItsLogInTheHome() {
        assertEquals("/data/user/0/app/files/ciris/logs", androidLogDir("/data/user/0/app/files/ciris", null))
        assertEquals("/data/user/0/app/files/ciris/logs", androidLogDir(null, "/data/user/0/app/files"), "before the home is set, the same place")
        assertEquals("", androidLogDir(null, null), "neither is known yet: not a path, and asked again")
        assertEquals("", androidLogDir(" ", ""))
        val actual = File("src/androidMain/kotlin/ai/ciris/mobile/shared/platform/KMPFileLogger.android.kt").readText()
        assertTrue("androidLogDir(EnvFileUpdater.getCirisHome()" in actual && "getProperty(\"user.home\")" !in actual)
    }

    @Test
    fun aHomeThatDoesNotExistYetIsMade() {
        val logs = File(dir, "ciris/logs")
        KMPFileLogger.init(logs.path)
        KMPFileLogger.log("INFO", "T", "hello")
        assertTrue("I/T: hello" in File(logs, "kmp_app.log").readText())
    }

    @Test
    fun aLogThatCannotBeWrittenIsSaidOnce() {
        KMPFileLogger.init(File(dir, "logs").path)
        File(dir, "logs").deleteRecursively()
        val said = ByteArrayOutputStream()
        val err = System.err
        System.setErr(PrintStream(said, true))
        try { repeat(5) { KMPFileLogger.log("INFO", "T", "line $it") } } finally { System.setErr(err) }
        assertEquals(1, Regex("can't be written").findAll(said.toString()).count(), said.toString())
        assertFalse(File(dir, "logs").exists(), "a wiped home is not made again by a log line")
    }
}
