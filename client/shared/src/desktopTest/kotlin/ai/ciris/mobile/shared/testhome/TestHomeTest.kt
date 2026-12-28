package ai.ciris.mobile.shared.testhome

import ai.ciris.mobile.shared.platform.DesktopSecureScope
import ai.ciris.mobile.shared.platform.SecureStorage
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.prefs.Preferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The tests have a home and a store of their own. Without them `SecureStorage()` in a test is the one of `~/ciris`, the
 * app of the person whose computer it is: a test that went through eight languages left the last one there.
 */
class TestHomeTest {
    @Test
    fun aTestsHomeIsNotTheOneOfWhoeverRunsTheTests() {
        val home = DesktopSecureScope.home()
        assertFalse(DesktopSecureScope.isDefault(home), "CIRIS_HOME isn't set for the tests: SecureStorage() here is the one of $home")
        assertFalse(home.canonicalPath.startsWith(DesktopSecureScope.defaultHome().canonicalPath + File.separator), "a home inside the person's own: $home")
        assertTrue(home.isDirectory, "$home isn't there")
    }

    @Test
    fun whatATestKeepsIsInThisProcessOnly() {
        val root = assertIs<MemoryPreferences>(Preferences.userRoot(), "java.util.prefs in a test is the computer's own")
        runBlocking { SecureStorage().save("test_home_probe", "here").getOrThrow() }
        val node = root.node(DesktopSecureScope.root().absolutePath() + "/" + DesktopSecureScope.nodeName(DesktopSecureScope.home()))
        assertTrue("test_home_probe" in node.keys(), "SecureStorage() keeps it somewhere else")
        runBlocking { SecureStorage().delete("test_home_probe").getOrThrow() }
        assertFalse("test_home_probe" in node.keys())
    }

    /** A language that is picked is kept, and read by every manager after it in the same process: such a test has a store of its own. */
    @Test
    fun aTestThatPicksALanguageHasAStoreOfItsOwn() {
        val src = File("src/desktopTest/kotlin").takeIf { it.isDirectory } ?: File("shared/src/desktopTest/kotlin")
        val picking = src.walkTopDown().filter { it.extension == "kt" && it.name != "TestHomeTest.kt" }.map { it.name to it.readText() }.filter { ".setLanguage(" in it.second }.toList()
        assertTrue(picking.isNotEmpty(), "no test picks a language any more, or $src isn't where they are")
        assertEquals(emptyList(), picking.filter { Regex("""SecureStorage\(\)""") in it.second }.map { it.first }, "picks a language with the tests' common store")
    }
}
