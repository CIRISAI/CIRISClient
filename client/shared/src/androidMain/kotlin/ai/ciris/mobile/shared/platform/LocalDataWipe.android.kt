package ai.ciris.mobile.shared.platform

import android.content.Context
import android.system.Os
import android.system.OsConstants
import android.util.Log
import java.io.File

private const val TAG = "LocalDataWipe"

/**
 * Android wipe: the Python state directory, then the app's own key/value stores.
 *
 * CIRIS_HOME is resolved through EnvFileUpdater's existing accessor rather than
 * rebuilt here — two spellings of that path is how a wipe half-succeeds.
 */
actual fun wipeLocalData(declaredNodeHome: String?): Boolean {
    // Symmetry with desktop. Always false on a phone today, but the predicate is
    // the feature's one boundary and reading it here keeps that true if the
    // platform set ever changes.
    if (isManagedDeployment()) {
        Log.w(TAG, "refusing: managed deployment")
        return false
    }

    var ok = true

    // 1. The node's state: .env (the CIRIS_CONFIGURED flag the setup check reads),
    //    ciris_engine.db, logs, identity. This is the half that decides whether
    //    the next boot is a first run.
    val home = runCatching { EnvFileUpdater.getCirisHome() }.getOrNull()
    if (home == null) {
        // Not fatal: an unconfigured device may have no home yet, which is the
        // state we are trying to reach anyway.
        Log.w(TAG, "CIRIS_HOME not resolvable — nothing to delete there")
    } else {
        // The app's log may be in the home: no line may put it back between the delete and the look at what is left.
        // The halt's records stay ([eraseHome]); anything else left is a failed erase.
        val gone = KMPFileLogger.pausedWhile { runCatching { eraseHome(AndroidHome(home)) }.getOrDefault(false) }
        Log.i(TAG, "CIRIS_HOME wipe: path=${home.absolutePath} gone=$gone")
        if (!gone) ok = false
    }

    // 2. Client-side credentials. Without this the app restarts holding a token
    //    for an account the freshly-wiped node no longer knows, which reads as a
    //    login failure rather than a clean first run.
    val ctx = wipeContext
    if (ctx == null) {
        Log.w(TAG, "no Context — shared prefs NOT cleared")
        ok = false
    } else {
        runCatching {
            val prefsDir = File(ctx.applicationInfo.dataDir, "shared_prefs")
            prefsDir.listFiles()?.forEach { f ->
                val name = f.name.removeSuffix(".xml")
                // commit() RETURNS whether it persisted, and only a thrown
                // exception was being noticed (Codex, PR #9). A storage failure
                // therefore let the wipe report success, restart, and keep the
                // previous owner's credentials — the promise broken in the one
                // direction nobody would check.
                val persisted = ctx.getSharedPreferences(name, Context.MODE_PRIVATE)
                    .edit().clear().commit()
                if (persisted) {
                    Log.i(TAG, "cleared prefs: $name")
                } else {
                    Log.e(TAG, "prefs NOT persisted: $name")
                    ok = false
                }
            }
        }.onFailure {
            Log.e(TAG, "prefs clear failed: ${errorForLog(it)}")
            ok = false
        }
    }

    Log.i(TAG, "wipeLocalData complete, ok=$ok")
    return ok
}

/**
 * Delete [f] and what is in it, and nothing a link in it leads to, as the desktop's does (CIRISClient#643). Kotlin's
 * `deleteRecursively()` follows a link to a folder and erases what is there. `lstat` asks about the link itself (this
 * module's minSdk is 24, and `java.nio.file` needs 26). When it cannot answer, the folder is not entered: only the
 * name is deleted, which fails on a folder with something in it and is then reported.
 */
private fun deleteWithoutFollowing(f: File): Boolean {
    val plainFolder = runCatching { OsConstants.S_ISDIR(Os.lstat(f.path).st_mode) }.getOrDefault(false)
    if (plainFolder) f.listFiles()?.forEach { deleteWithoutFollowing(it) }
    return f.delete()
}

private class AndroidHome(private val home: File) : HomeEntries {
    override fun names(): List<String>? = home.list()?.toList()
    override fun homeExists(): Boolean = home.exists()
    override fun isPlainFile(name: String): Boolean? =
        runCatching { Os.lstat(File(home, name).path).st_mode }.getOrNull()?.let { mode ->
            when {
                OsConstants.S_ISREG(mode) -> true
                OsConstants.S_ISLNK(mode) || OsConstants.S_ISDIR(mode) -> false
                else -> null
            }
        }
    override fun delete(name: String) { deleteWithoutFollowing(File(home, name)) }
    override fun deleteEmptyHome() { home.delete() }
}

private var wipeContext: Context? = null

fun initLocalDataWipe(context: Context) {
    wipeContext = context.applicationContext
}

actual fun closeAfterErase() = Unit
