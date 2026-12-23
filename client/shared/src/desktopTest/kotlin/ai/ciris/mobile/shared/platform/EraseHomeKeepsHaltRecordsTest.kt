package ai.ciris.mobile.shared.platform

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A PHONE'S ERASE KEEPS THE HALT'S TWO RECORDS AND NOTHING ELSE (CSD-039 section 1.1; the owner, 2026-12-22).
 *
 * [eraseHome] is what Android and iOS run; here it runs over real folders of this machine. The two platforms' own file
 * calls (`AndroidHome`, `IosHome`) are not covered by this test.
 */
class EraseHomeKeepsHaltRecordsTest {
    private val base = Files.createTempDirectory("ciris-halt").toFile()
    private val home = File(base, "ciris").apply { mkdirs() }
    private val halt = File(home, "HUMANITY_ACCORD_HALT")
    private val journal = File(home, "HUMANITY_ACCORD_RELEASES.jsonl")
    @AfterTest fun tearDown() { base.deleteRecursively() }

    private open inner class Jvm : HomeEntries {
        val deleted = mutableListOf<String>()
        override fun names() = home.list()?.toList()
        override fun homeExists() = home.exists()
        override fun isPlainFile(name: String): Boolean? = Files.isRegularFile(File(home, name).toPath(), NOFOLLOW_LINKS)
        override fun delete(name: String) { deleted += name; deleteWithoutFollowing(File(home, name)) }
        override fun deleteEmptyHome() { home.delete() }
    }

    private fun populate() {
        listOf(".env", "data/ciris_engine.db", "identity/key", "archive/old/chats.db", "adapters/skill/x.py", "logs/kmp_app.log",
            "HUMANITY_ACCORD_HALT.bak", "human_notes.txt", "data/HUMANITY_ACCORD_HALT").forEach {
            File(home, it).apply { parentFile.mkdirs(); writeText("theirs") }
        }
        Files.createSymbolicLink(File(home, "nowhere").toPath(), File(base, "not-there").toPath())
    }

    @Test
    fun aHaltedHomeKeepsBothByteForByteAndLosesTheRest() {
        populate()
        val a = ByteArray(300) { it.toByte() }; val b = "{\"ended\":1}\r\n{\"torn".toByteArray()
        halt.writeBytes(a); journal.writeBytes(b)
        val inode = Files.getAttribute(halt.toPath(), "unix:ino")
        val h = Jvm()
        assertTrue(eraseHome(h), "the two records are not a failed erase")
        assertEquals(setOf(halt.name, journal.name), home.list()!!.toSet())
        assertContentEquals(a, halt.readBytes()); assertContentEquals(b, journal.readBytes())
        assertEquals(inode, Files.getAttribute(halt.toPath(), "unix:ino"), "never copied out and back")
        assertFalse(halt.name in h.deleted || journal.name in h.deleted, "never touched")
    }

    @Test
    fun oneOfTheTwoAloneIsKeptToo() {
        populate(); journal.writeText("{}")
        assertTrue(eraseHome(Jvm()))
        assertEquals(listOf(journal.name), home.list()!!.toList())
    }

    @Test
    fun aHomeWithNoRecordIsRemovedWhole() {
        populate()
        assertTrue(eraseHome(Jvm()))
        assertFalse(home.exists())
        assertTrue(eraseHome(Jvm()), "no home at all is already the goal")
    }

    @Test
    fun aFolderOrALinkWithOneOfTheNamesGoesAndItsTargetIsUntouched() {
        val outside = File(base, "outside/mine.txt").apply { parentFile.mkdirs(); writeText("mine") }
        File(home, "HUMANITY_ACCORD_HALT/deep").mkdirs()
        Files.createSymbolicLink(File(home, "HUMANITY_ACCORD_HALT/deep/link").toPath(), outside.parentFile.toPath())
        Files.createSymbolicLink(journal.toPath(), outside.toPath())
        assertTrue(eraseHome(Jvm()))
        assertFalse(home.exists())
        assertEquals("mine", outside.readText())
    }

    @Test
    fun anythingElseLeftIsAFailedEraseWithOrWithoutARecord() {
        for (halted in listOf(true, false)) {
            populate()
            if (halted) halt.writeText("{}") else halt.delete()
            val stuck = object : Jvm() {
                override fun delete(name: String) { if (name == "data") error("held open") else super.delete(name) }
            }
            assertFalse(eraseHome(stuck), "halted=$halted: data/ stayed and it was called done")
            assertTrue(File(home, "data").exists())
            assertFalse(File(home, "identity").exists(), "one entry that will not go does not stop the rest")
            assertEquals(halted, halt.exists())
        }
    }

    @Test
    fun aRecordThePlatformCannotReadIsKeptAndIsNotAFailedErase() {
        populate(); halt.writeText("{}")
        val asked = mutableListOf<String>()
        val h = object : Jvm() { override fun isPlainFile(name: String): Boolean? { asked += name; return null } }
        assertTrue(eraseHome(h))
        assertEquals(listOf(halt.name), home.list()!!.toList(), "in doubt it stays, and the rest still goes")
        assertFalse(halt.name in h.deleted)
        assertEquals(setOf(halt.name), asked.toSet(), "doubt keeps nothing that is not named as a record")
    }

    @Test
    fun aHomeThatCannotBeListedIsNotCalledErased() {
        populate()
        assertFalse(eraseHome(object : Jvm() { override fun names(): List<String>? = null }))
    }
}
