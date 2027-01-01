package ai.ciris.mobile.shared.platform

import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.kCFAllocatorDefault
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileType
import platform.Foundation.NSFileTypeDirectory
import platform.Foundation.NSFileTypeRegular
import platform.Foundation.NSFileTypeSymbolicLink
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSUserDefaults
import platform.Security.SecItemDelete
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword

@OptIn(ExperimentalForeignApi::class)
private class IosHome(private val path: String) : HomeEntries {
    private val fm = NSFileManager.defaultManager
    override fun names(): List<String>? = fm.contentsOfDirectoryAtPath(path, null)?.map { it.toString() }
    override fun homeExists(): Boolean = fm.fileExistsAtPath(path)
    // The item's own attributes: neither this nor removeItemAtPath follows a link.
    override fun isPlainFile(name: String): Boolean? =
        when (fm.attributesOfItemAtPath("$path/$name", null)?.get(NSFileType)) {
            NSFileTypeRegular -> true
            NSFileTypeSymbolicLink, NSFileTypeDirectory -> false
            else -> null
        }
    override fun delete(name: String) { fm.removeItemAtPath("$path/$name", null) }
    override fun deleteEmptyHome() { fm.removeItemAtPath(path, null) }
}

/**
 * iOS wipe: the state directory AND the Keychain.
 *
 * The Keychain half is not optional. `SecureStorage.ios` stores provider
 * credentials as `api_key_*` under the `ai.ciris.mobile` service, and
 * `SettingsViewModel.logout()` removes only the access token, refresh token and
 * user fields — not `clear()`. Deleting `Documents/ciris` alone would therefore
 * leave live API keys in the Keychain for whoever configures the device next,
 * under a dialog that says "erase all local data". That is the same false
 * promise this whole change exists to remove, one layer down.
 *
 * Deletes the service rather than enumerating keys: `api_key_<provider>` is
 * open-ended, so any list would drift the moment a provider is added.
 */
@OptIn(ExperimentalForeignApi::class)
actual fun wipeLocalData(declaredNodeHome: String?): Boolean {
    var ok = true

    // 1. The node's state directory.
    val path = "${NSHomeDirectory()}/Documents/ciris"
    // The app's log is in this folder: no line may put it back between the delete and the look at what is left.
    // The halt's records stay ([eraseHome]); anything else left is a failed erase.
    if (!KMPFileLogger.pausedWhile { runCatching { eraseHome(IosHome(path)) }.getOrDefault(false) }) ok = false

    // 2. The Keychain service. Mirrors SecureStorage.clear()'s query; that
    //    function is `suspend` and this is not, but SecItemDelete is a
    //    synchronous call, so the work is identical.
    val status = runCatching {
        val query = CFDictionaryCreateMutable(kCFAllocatorDefault, 2, null, null)
        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        CFDictionarySetValue(query, kSecAttrService, CFBridgingRetain("ai.ciris.mobile"))
        SecItemDelete(query)
    }.getOrElse { errSecSuccess - 1 }

    // errSecItemNotFound means there was nothing stored — already the goal.
    if (status != errSecSuccess && status != errSecItemNotFound) ok = false

    // 3. The remembered Apple account. AppleSignInHelper persists
    //    `appleSignInUserId` in UserDefaults (AppleSignInHelper.swift:158) and
    //    drives silentSignIn from it. Leaving it means a "wiped" device still
    //    silently re-authenticates as the previous owner on next launch — the
    //    node is fresh, the account is not, which is the same
    //    signed-in-but-no-local-identity mismatch that started this whole thread.
    runCatching {
        NSUserDefaults.standardUserDefaults.removeObjectForKey("appleSignInUserId")
        NSUserDefaults.standardUserDefaults.synchronize()
    }.onFailure { ok = false }

    return ok
}

actual fun closeAfterErase() { platform.posix.exit(0) }
