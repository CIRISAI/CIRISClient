package ai.ciris.mobile.shared.platform

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Reset Device is the most destructive thing this app can do, and it shipped
 * four wrong answers: it deleted an unrelated installed agent, then a whole git
 * checkout including uncommitted work, then anything sharing a directory with a
 * bare `data/`, then the state of a node the client was not even talking to.
 *
 * Every one of those is a statement about what SURVIVES a wipe, which is why
 * these tests assert survival against a populated tree rather than checking
 * that the intended targets are gone.
 */
class LocalDataWipeTest {

    private lateinit var home: File

    @BeforeTest
    fun setUp() {
        home = Files.createTempDirectory("ciris-wipe-test").toFile()
    }

    @AfterTest
    fun tearDown() {
        home.deleteRecursively()
    }

    private fun populate() {
        File(home, ".env").writeText("CIRIS_CONFIGURED=true")
        File(home, "data").mkdirs()
        File(home, "data/ciris_engine.db").writeText("db")
        File(home, "identity").mkdirs()
        File(home, "identity/node.key").writeText("secret")
        File(home, "logs").mkdirs()
        File(home, "config").mkdirs()
        File(home, "config/essential.yaml").writeText("tracked source")

        // Never ours: a wipe that takes these is the bug, not the feature.
        File(home, "my_thesis.txt").writeText("years of work")
        File(home, "src").mkdirs()
        File(home, "src/main.py").writeText("code")
        File(home, ".git").mkdirs()
        File(home, ".git/HEAD").writeText("ref: refs/heads/main")
    }

    @Test
    fun `removes generated state and nothing else`() {
        populate()
        assertTrue(wipeGeneratedState(home, checkout = false))

        assertFalse(File(home, ".env").exists())
        assertFalse(File(home, "data").exists())
        assertFalse(File(home, "identity").exists())
        assertFalse(File(home, "logs").exists())

        assertTrue(File(home, "my_thesis.txt").exists(), "deleted a file it did not write")
        assertTrue(File(home, "src/main.py").exists(), "deleted source that is not node state")
        assertTrue(File(home, ".git/HEAD").exists(), "deleted the repository")
    }

    @Test
    fun `never removes the home directory itself`() {
        populate()
        wipeGeneratedState(home, checkout = false)
        assertTrue(home.exists(), "home directory was removed — bug #2 and #3")
        assertTrue(home.isDirectory)
    }

    @Test
    fun `keeps tracked config in a checkout and removes it otherwise`() {
        populate()
        wipeGeneratedState(home, checkout = true)
        assertTrue(
            File(home, "config/essential.yaml").exists(),
            "deleted tracked source: config/ is node state only outside a checkout",
        )

        tearDown(); setUp(); populate()
        wipeGeneratedState(home, checkout = false)
        assertFalse(File(home, "config").exists(), "kept generated config in a dedicated home")
    }

    @Test
    fun `an empty home succeeds without creating anything`() {
        assertTrue(wipeGeneratedState(home, checkout = false))
        assertTrue(home.listFiles()?.isEmpty() == true)
    }

    // -- WHAT THE NODE'S OWN WIPE REMOVES (CIRISServer v0.7.6 Item::WIPE, CIRISClient#643) -------------------

    private val nodeWipeDirs = listOf("databases", "archive", "audit_keys", ".secrets", ".ciris_keys")
    private val nodeWipeFiles =
        listOf("prior_mesh.json", "owner_last_confirmed.json", "calls_over.json", ".device_auth_session.json")

    private fun populateNodeWipe() {
        nodeWipeDirs.forEach { File(home, "$it/deep").mkdirs(); File(home, "$it/deep/f").writeText("theirs") }
        nodeWipeFiles.forEach { File(home, it).writeText("{}") }
    }

    /** Names beside the removed ones that a person, or another program, put there. */
    private fun populateNeighbours(): List<File> = listOf(
        "databases.sqlite", "databases_mine/notes.db", "archive.zip", "archive-2019/tax.pdf", "my archive/letter.txt",
        "prior_mesh.json.bak", "calls_over.json.old", "audit_keys.md", ".secrets.gpg", ".ciris_keys_backup/key",
        "adapters/my_skill/skill.md", "photos/cat.jpg", "install.json",
    ).map { File(home, it).apply { parentFile.mkdirs(); writeText("mine") } }

    @Test
    fun `removes every name the node's own wipe removes`() {
        populateNodeWipe()
        assertTrue(wipeGeneratedState(home, checkout = false))
        (nodeWipeDirs + nodeWipeFiles).forEach { assertFalse(File(home, it).exists(), "left for the next person: $it") }
    }

    @Test
    fun `a file or folder that only starts with one of the names survives, and so do imported skills`() {
        populate()
        populateNodeWipe()
        val mine = populateNeighbours()
        assertTrue(wipeGeneratedState(home, checkout = false))
        mine.forEach { assertTrue(it.exists() && it.readText() == "mine", "deleted something it does not own: ${it.name}") }
        assertTrue(File(home, "my_thesis.txt").exists())
        assertTrue(File(home, "src/main.py").exists())
        assertTrue(File(home, ".git/HEAD").exists())
    }

    @Test
    fun `the same names one level down, or beside the home, are never reached`() {
        val parent = Files.createTempDirectory("ciris-wipe-parent").toFile()
        try {
            val inner = File(parent, "ciris").apply { mkdirs() }
            val beside = File(parent, "archive/old.txt").apply { parentFile.mkdirs(); writeText("mine") }
            val below = File(inner, "work/databases/ledger.db").apply { parentFile.mkdirs(); writeText("mine") }
            File(inner, "archive").mkdirs()
            assertTrue(wipeGeneratedState(inner, checkout = false))
            assertFalse(File(inner, "archive").exists())
            assertTrue(beside.exists(), "deleted outside the home")
            assertTrue(below.exists(), "deleted a folder of the person's by its name alone")
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun `a symlink under one of the names goes and what it points at survives`() {
        val volume = Files.createTempDirectory("ciris-wipe-volume").toFile()
        try {
            val kept = File(volume, "old-chats.db").apply { writeText("mine") }
            val link = File(home, "archive").toPath()
            Files.createSymbolicLink(link, volume.toPath())
            assertTrue(wipeGeneratedState(home, checkout = false))
            assertFalse(Files.exists(link, java.nio.file.LinkOption.NOFOLLOW_LINKS), "the link stayed")
            assertTrue(kept.exists(), "walked through the link and erased its target")
        } finally {
            volume.deleteRecursively()
        }
    }

    // -- A LINK INSIDE a removed folder. The check on the top-level name never sees it. -----------------------

    @Test
    fun `a link to a folder deep inside a removed one goes and its target's contents survive`() {
        val outside = Files.createTempDirectory("ciris-wipe-outside").toFile()
        try {
            val kept = File(outside, "photos/cat.jpg").apply { parentFile.mkdirs(); writeText("mine") }
            File(home, "archive/deep").mkdirs()
            File(home, "archive/deep/old.db").writeText("theirs")
            val link = File(home, "archive/deep/link").toPath()
            Files.createSymbolicLink(link, outside.toPath())
            assertTrue(wipeGeneratedState(home, checkout = false))
            assertTrue(kept.exists() && kept.readText() == "mine", "walked through a link inside archive/ and erased what it points at")
            assertFalse(Files.exists(link, java.nio.file.LinkOption.NOFOLLOW_LINKS), "the link stayed")
            assertFalse(File(home, "archive").exists())
        } finally {
            outside.deleteRecursively()
        }
    }

    @Test
    fun `a link to a file and a link to nothing inside a removed folder go and the file survives`() {
        val outside = Files.createTempDirectory("ciris-wipe-outside").toFile()
        try {
            val kept = File(outside, "ledger.db").apply { writeText("mine") }
            File(home, "data").mkdirs()
            Files.createSymbolicLink(File(home, "data/ledger.db").toPath(), kept.toPath())
            Files.createSymbolicLink(File(home, "data/gone").toPath(), File(outside, "not-there").toPath())
            assertTrue(wipeGeneratedState(home, checkout = false))
            assertEquals("mine", kept.readText())
            assertFalse(File(home, "data").exists())
        } finally {
            outside.deleteRecursively()
        }
    }

    @Test
    fun `in a checkout the node's names go and tracked source stays`() {
        populate()
        populateNodeWipe()
        assertTrue(wipeGeneratedState(home, checkout = true))
        assertTrue(File(home, "config/essential.yaml").exists())
        assertTrue(File(home, "src/main.py").exists())
        assertTrue(File(home, ".git/HEAD").exists())
        (nodeWipeDirs + nodeWipeFiles).forEach { assertFalse(File(home, it).exists(), "left: $it") }
    }

    // -- THE APP'S OWN LOG is in `logs`: a line written during the erase must not put it back. -----------------

    @Test
    fun `a log line written while its folder is being removed does not fail the erase, and the log starts again after`() {
        val logs = File(home, "logs")
        val file = File(logs, "kmp_app.log")
        KMPFileLogger.init(logs.path)
        KMPFileLogger.log("INFO", "Test", "before")
        assertTrue(file.readText().contains("before"))

        val logged = mutableListOf<String>()
        val whileLogging: (File) -> Unit = { f ->
            f.listFiles()?.forEach { it.deleteRecursively() }
            if (f.name == "logs") KMPFileLogger.log("INFO", "Test", "during").also { logged += f.name }
            f.delete()
            if (f.name == "logs") KMPFileLogger.log("INFO", "Test", "between the delete and the check")
        }
        assertTrue(wipeGeneratedState(home, checkout = false, attempts = 1, pauseMs = 1, remove = whileLogging))
        assertEquals(listOf("logs"), logged, "the line was asked for in the middle of the erase")
        assertFalse(logs.exists(), "a line put the log back")

        KMPFileLogger.log("INFO", "Test", "after")
        val now = file.readText()
        assertTrue(now.contains("after"), "the log did not start again")
        assertFalse(now.contains("before") || now.contains("during") || now.contains("between"), now)
    }

    @Test
    fun `lines from other threads never fail an erase`() {
        val logs = File(home, "logs")
        KMPFileLogger.init(logs.path)
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        val writers = List(4) { n -> Thread { while (!stop.get()) KMPFileLogger.log("INFO", "Test", "writer $n") }.apply { start() } }
        try {
            repeat(50) {
                // What is written after an erase is the next run's; only the erase's own answer is asked about.
                assertTrue(wipeGeneratedState(home, checkout = false, attempts = 1, pauseMs = 1), "erase $it failed under a running log")
            }
        } finally {
            stop.set(true)
            writers.forEach { it.join() }
        }
    }

    // -- A HELD FILE (Windows) ------------------------------------------------
    //
    // On Windows an open handle makes a delete fail outright. The Linux test
    // host cannot hold a file that way, so the remover is the seam: it fails
    // the first N calls for `data` the way a handle closing a moment late does.

    private fun heldFor(failures: Int, calls: MutableMap<String, Int>): (File) -> Unit = { f ->
        val n = calls.merge(f.name, 1, Int::plus)!!
        if (!(f.name == "data" && n <= failures)) {
            if (f.isDirectory) f.deleteRecursively() else f.delete()
        }
    }

    @Test
    fun `a handle released a moment late is retried and the wipe succeeds`() {
        populate()
        val calls = mutableMapOf<String, Int>()
        assertTrue(wipeGeneratedState(home, checkout = false, attempts = 5, pauseMs = 1, remove = heldFor(2, calls)))
        assertFalse(File(home, "data").exists())
        assertEquals(3, calls["data"], "two failed tries, then the one that removed it")
        assertEquals(1, calls[".env"], "an entry removed on the first try is not retried")
    }

    @Test
    fun `a handle that is never released fails the wipe after the bound`() {
        populate()
        val calls = mutableMapOf<String, Int>()
        assertFalse(wipeGeneratedState(home, checkout = false, attempts = 4, pauseMs = 1, remove = heldFor(Int.MAX_VALUE, calls)))
        assertTrue(File(home, "data/ciris_engine.db").exists())
        assertEquals(4, calls["data"])
        // and nothing outside the allow-list was touched by the retries
        assertTrue(File(home, "my_thesis.txt").exists())
    }
}
