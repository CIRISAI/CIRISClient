package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.platform.SecureStorage
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.UUID
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The reset check's record and the person's AI key are two things in two places.
 *
 * On a desktop `SecureStorage.saveApiKey` / `getApiKey` are the AI key: they read and rewrite the key's line in
 * the home's `.env`, under whatever name they are given. The record was first kept through them, so the start's
 * check read the AI key as its record, did not recognise it, and wrote the line back empty: a person's key was
 * cleared a few seconds after setup (the 0.7.0 pair run's live-provider leg; no release carried it). These
 * tests run the real desktop store on a throwaway home and Preferences node.
 */
class ResetCheckStoreDesktopTest {
    private val root: Preferences = Preferences.userRoot().node("ai/ciris/test-reset-store-${UUID.randomUUID()}")
    private val home = File(System.getProperty("java.io.tmpdir"), "ciris-reset-store-${UUID.randomUUID()}")
    private val env = File(home, ".env")
    private val envText = "# written by setup\nOPENAI_API_KEY=\"sk-or-a-persons-key\"\nOPENAI_API_BASE=\"https://example.invalid/v1\"\n"

    private fun storage() = SecureStorage(home, File(home, "default")) { root }

    private fun check(storage: SecureStorage) = ResetCheck(SecureResetCheckStore(storage)) { null }

    private fun plantEnv() {
        home.mkdirs()
        env.writeText(envText)
    }

    @AfterTest
    fun tearDown() {
        runCatching { root.removeNode(); root.flush() }
        home.deleteRecursively()
    }

    @Test
    fun theStartsCheckLeavesThePersonsAiKeyAlone() = runBlocking {
        plantEnv()
        val check = check(storage())
        assertNull(check.check(isFirstRun = false), "no reset was asked for, so nothing is due")
        assertNull(check.dueKind(), "the AI key is not a record")
        assertEquals(envText, env.readText(), "the home's .env is byte for byte what setup wrote")
    }

    @Test
    fun aDueCheckIsKeptOutsideTheEnvFileAndComesBack() = runBlocking {
        plantEnv()
        val session = "session-from-before-${UUID.randomUUID()}"
        check(storage()).arm(UnknownActKind.entries.first(), session, "a message")
        assertEquals(envText, env.readText(), "arming writes nothing to .env")
        assertFalse(home.walkTopDown().filter { it.isFile }.any { session in it.readText() }, "the record is in no file of the home")
        // A new start, a new store over the same home.
        val later = check(storage())
        assertEquals(UnknownActKind.entries.first(), later.dueKind(), "the record is read back after a restart")
        later.disarm()
        assertNull(check(storage()).dueKind(), "disarmed, nothing is due")
        assertEquals(envText, env.readText(), "disarming writes nothing to .env")
    }

    @Test
    fun theDeviceThatIssuedTheSessionIsReadBackWithItAfterARestart() = runBlocking {
        plantEnv()
        ResetCheck(SecureResetCheckStore(storage()), issuedBy = { "loopback" }) { null }.arm(UnknownActKind.WIPE_KEY, "session-from-before")
        val known = mutableListOf<Pair<String, String>>()
        val later = ResetCheck(SecureResetCheckStore(storage()), knowsAs = { s, d -> known += s to d }) { false }
        assertEquals(ResetCheckOutcome.DONE, later.check(isFirstRun = true)?.outcome)
        assertEquals(listOf("session-from-before" to "loopback"), known.toList())
    }

    @Test
    fun aRecordThatCannotBeReadIsDroppedWithoutTouchingTheEnvFile() = runBlocking {
        plantEnv()
        val store = SecureResetCheckStore(storage())
        store.save("not a record")
        assertNotNull(store.load())
        assertNull(ResetCheck(store) { null }.check(isFirstRun = false))
        assertNull(store.load(), "the unreadable record is gone")
        assertEquals(envText, env.readText())
    }

    @Test
    fun theDueCheckOutlivesTheAppsOwnEraseOfItsStore() = runBlocking {
        plantEnv()
        val storage = storage()
        val check = check(storage)
        check.arm(UnknownActKind.WIPE_KEY, "session-from-before")
        check.keepAcross { storage.clear().getOrThrow() }
        assertEquals(UnknownActKind.WIPE_KEY, check(storage()).dueKind(), "still due on the next start")
        // Nothing due, nothing written back.
        check.disarm()
        check.keepAcross { storage.clear().getOrThrow() }
        assertNull(check(storage()).dueKind())
        assertEquals(envText, env.readText())
    }

    /** The trap stays shut: in shared code only the AI settings screen may use the AI-key store. */
    @Test
    fun onlyTheAiSettingsUseTheAiKeyStore() {
        val src = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "shared/src/commonMain/kotlin") }.firstOrNull { it.isDirectory }
            ?: generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "src/commonMain/kotlin") }.first { it.isDirectory }
        val users = src.walkTopDown().filter { it.extension == "kt" }
            .filter { f -> f.readLines().any { Regex("""\.(saveApiKey|getApiKey)\(""").containsMatchIn(it) && !it.trimStart().startsWith("*") && !it.trimStart().startsWith("//") } }
            .map { it.name }.toSortedSet()
        assertTrue(users.isNotEmpty(), "the scan found the store's one user, so it is reading the source")
        assertEquals(sortedSetOf("SettingsViewModel.kt"), users, "saveApiKey/getApiKey are the person's AI key; keep other values with save/get/delete")
    }
}
