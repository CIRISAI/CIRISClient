package ai.ciris.mobile.shared.platform

/**
 * IS A SESSION KEPT IN [SecureStorage] PRIVATE TO THIS ACCOUNT? (CIRISClient#407)
 *
 * "Sign in once" opens a stored session at launch without asking, so it is
 * offered only where that session cannot be read by another user of the
 * device. Android (EncryptedSharedPreferences in the app's sandbox) and iOS
 * (the Keychain) are. On desktop [SecureStorage] is `java.util.prefs` under
 * the user's own account (macOS `~/Library/Preferences`, Linux
 * `~/.java/.userPrefs`, which the JDK creates 0700, Windows `HKEY_CURRENT_USER`),
 * whose AES layer is keyed by the user and OS names and protects nothing on
 * its own: the privacy is the account's file permissions, so the desktop
 * answer checks them and says no when another user could read the store. A
 * browser is never private to one account.
 */
expect fun sessionStoreIsPrivate(): Boolean
