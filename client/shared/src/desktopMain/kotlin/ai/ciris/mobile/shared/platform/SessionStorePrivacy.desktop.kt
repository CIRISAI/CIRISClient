package ai.ciris.mobile.shared.platform

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.attribute.PosixFilePermission

/**
 * The desktop answer (CIRISClient#407): [SecureStorage] is `java.util.prefs`,
 * kept under this user's account. On Windows that is the `HKEY_CURRENT_USER`
 * hive, which only this account (and an administrator) can open. On macOS it
 * is `~/Library/Preferences`, on Linux `~/.java/.userPrefs` (or the
 * `java.util.prefs.userRoot` the JVM was given); the store is private when
 * some directory between it and the home directory shuts out both the group
 * and everyone else, so no other account can reach the file. Anything that
 * cannot be read is not private.
 */
actual fun sessionStoreIsPrivate(): Boolean = try {
    val os = System.getProperty("os.name").orEmpty().lowercase()
    if (os.contains("windows")) {
        true
    } else {
        val home = Paths.get(System.getProperty("user.home"))
        val store = if (os.contains("mac")) {
            home.resolve("Library").resolve("Preferences")
        } else {
            Paths.get(System.getProperty("java.util.prefs.userRoot") ?: home.toString()).resolve(".java").resolve(".userPrefs")
        }
        storeIsShutToOthers(permissionChain(store, home))
    }
} catch (_: Exception) {
    false
}

/** The permissions of [store] (or its nearest existing ancestor) and each directory up to [home], inclusive. */
internal fun permissionChain(store: Path, home: Path): List<Set<PosixFilePermission>> {
    val chain = mutableListOf<Set<PosixFilePermission>>()
    var p: Path? = store.toAbsolutePath().normalize()
    val stop = home.toAbsolutePath().normalize()
    while (p != null) {
        if (Files.exists(p)) chain += Files.getPosixFilePermissions(p)
        if (p == stop || !p.startsWith(stop)) break
        p = p.parent
    }
    return chain
}

/**
 * Private when some directory in the chain lets neither its group nor anyone
 * else enter it. An empty chain (nothing could be read) is not private.
 */
internal fun storeIsShutToOthers(chain: List<Set<PosixFilePermission>>): Boolean =
    chain.any { perms ->
        PosixFilePermission.GROUP_EXECUTE !in perms && PosixFilePermission.OTHERS_EXECUTE !in perms
    }
