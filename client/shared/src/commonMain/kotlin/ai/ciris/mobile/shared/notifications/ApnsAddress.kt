package ai.ciris.mobile.shared.notifications

import ai.ciris.mobile.shared.models.notifications.PushAddress

/**
 * **Apple's device token as the address the device is handed** (CSD-155, step 2). Apart from Apple's classes so that
 * it is tested as it is.
 */
object ApnsAddress {
    /** The token as the device wants it: lower-case hex, two digits a byte. Null for no bytes. */
    fun hex(token: ByteArray): String? =
        if (token.isEmpty()) null else token.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    /**
     * Whether Apple's sandbox takes this build's tokens. It follows the profile the app was signed with and not how it
     * was compiled: a profile that says `aps-environment` `development` is the sandbox's. An app from the App Store or
     * TestFlight carries no profile ([profile] is null) and is production's.
     */
    fun sandbox(profile: String?): Boolean {
        if (profile == null) return false
        val at = profile.indexOf("<key>aps-environment</key>")
        if (at < 0) return false
        val value = profile.indexOf("<string>", at).takeIf { it >= 0 } ?: return false
        return profile.startsWith("development", value + "<string>".length)
    }

    fun of(token: ByteArray, profile: String?): PushAddress? = hex(token)?.let { PushAddress("apns", it, sandbox = sandbox(profile)) }
}
