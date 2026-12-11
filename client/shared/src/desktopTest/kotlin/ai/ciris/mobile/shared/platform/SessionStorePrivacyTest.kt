package ai.ciris.mobile.shared.platform

import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Where a computer keeps a session it opens without asking (CIRISClient#407):
 * private only when some directory between the store and home shuts out both
 * the group and everyone else.
 */
class SessionStorePrivacyTest {
    private fun perms(s: String) = PosixFilePermissions.fromString(s)

    @Test
    fun aStoreBehindA0700DirectoryIsPrivate() {
        assertTrue(storeIsShutToOthers(listOf(perms("rw-r--r--"), perms("rwx------"), perms("rwxr-xr-x"))))
    }

    @Test
    fun aStoreEveryoneCanWalkToIsNot() {
        assertFalse(storeIsShutToOthers(listOf(perms("rwxr-xr-x"), perms("rwxr-x---"), perms("rwxr-xr-x"))))
        // Shut to others but open to the group is still shared.
        assertFalse(storeIsShutToOthers(listOf(perms("rwxr-x---"))))
        assertFalse(storeIsShutToOthers(emptyList()), "nothing read is not private")
    }

    @Test
    fun theChainIsReadFromDiskUpToHome() {
        if (System.getProperty("os.name").orEmpty().lowercase().contains("windows")) return
        val home = Files.createTempDirectory("ciris-home")
        val store = Files.createDirectories(home.resolve(".java").resolve(".userPrefs"))
        Files.setPosixFilePermissions(home, perms("rwxr-xr-x"))
        Files.setPosixFilePermissions(home.resolve(".java"), perms("rwxr-xr-x"))
        Files.setPosixFilePermissions(store, perms("rwxr-xr-x"))
        assertFalse(storeIsShutToOthers(permissionChain(store, home)), "every directory open: another account can read it")
        Files.setPosixFilePermissions(store, perms("rwx------"))
        assertTrue(storeIsShutToOthers(permissionChain(store, home)), "the JDK's 0700 user root is the barrier")
        // A store not made yet is judged by what is there.
        assertFalse(storeIsShutToOthers(permissionChain(home.resolve("absent").resolve("x"), home.resolve("absent").parent)))
    }
}
