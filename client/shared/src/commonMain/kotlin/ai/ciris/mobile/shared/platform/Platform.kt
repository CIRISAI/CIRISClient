package ai.ciris.mobile.shared.platform

/**
 * Platform detection for Kotlin Multiplatform.
 * Used to show platform-appropriate UI text and behavior.
 */
enum class Platform {
    ANDROID,
    IOS,
    DESKTOP,
    WEB
}

/**
 * Get the current platform.
 */
expect fun getPlatform(): Platform

/**
 * A desktop build running on macOS. False on every other platform, iOS included: it tells the Mac
 * apart from Linux and Windows, which share [Platform.DESKTOP].
 */
expect fun isMacDesktop(): Boolean

/**
 * A desktop build running on Windows. False on every other platform. The node runs on the same machine as a desktop
 * app, so this is also the node's platform there (CSD-039: what Reset can say before the press).
 */
expect fun isWindowsDesktop(): Boolean

/**
 * What the `Info.plist` of the running iPhone app says under `UIBackgroundModes`, as it stands there: a list of names, or
 * null where the entry is missing. The client is a library in other apps too, so this is the app's word and not ours. Null
 * on every other platform.
 */
expect fun hostBackgroundModes(): Any?

/**
 * Platform-specific logging.
 */
expect fun platformLog(tag: String, message: String)

/**
 * Check if running on iOS.
 */
fun isIOS(): Boolean = getPlatform() == Platform.IOS

/**
 * Check if running on Android.
 */
fun isAndroid(): Boolean = getPlatform() == Platform.ANDROID

/**
 * Check if running on Desktop.
 */
fun isDesktop(): Boolean = getPlatform() == Platform.DESKTOP

/**
 * Check if running on Web.
 */
fun isWeb(): Boolean = getPlatform() == Platform.WEB

/**
 * NODE VENDOR DRIFT #31 (restored after the 2.9.28 re-vendor dropped it):
 * The OAuth provider this platform signs in WITH — a proper noun, shown to the
 * user ("Sign in with Google"), so it is deliberately not translated.
 *
 * DESKTOP answered "Desktop" and WEB "Web", which are platform names, not
 * providers. That was a placeholder from when neither had OAuth at all, and it
 * rendered a button reading **"Sign in with Desktop"** — a sentence that names
 * no account the user has. Both use Google through the node's browser flow.
 */
fun getOAuthProviderName(): String = when (getPlatform()) {
    Platform.IOS -> "Apple"
    Platform.ANDROID -> "Google"
    // Desktop signs in through the Google browser-handoff flow (there is no
    // native SDK), so the provider the user sees is Google — not "Desktop".
    // Real OAuth routing already uses "google" here (CIRISApp: `else "google"`).
    Platform.DESKTOP -> "Google"
    // WEB is the same case, and upstream v2.9.33 named it "Web" — which is a
    // platform, not an account anyone has. Kept as Google, for the reason the
    // id below gives.
    Platform.WEB -> "Google"
}

/**
 * Get the platform-appropriate OAuth provider identifier.
 */
fun getOAuthProviderId(): String = when (getPlatform()) {
    Platform.IOS -> "apple"
    Platform.ANDROID -> "google"
    // NODE VENDOR DRIFT #31 (restored after the 2.9.28 re-vendor dropped it):
    // The wire id the node routes on (`/v1/auth/oauth/{provider}/login`).
    // "desktop" was never a provider the node serves — a request for it would
    // 404 "provider not configured".
    //
    // v2.9.33 fixed DESKTOP upstream and reintroduced the SAME defect one
    // platform over, as `Platform.WEB -> "web"`. The node serves exactly
    // google / apple / discord (CIRISServer src/auth/oauth.rs) — there is no
    // "web" provider, so a web sign-in would 404 the way "desktop" did.
    // Filed upstream; kept as google here.
    Platform.DESKTOP -> "google"
    Platform.WEB -> "google"
}

/**
 * Get device debug information for error reporting.
 * Includes platform, OS version, CPU architecture, and app version.
 */
expect fun getDeviceDebugInfo(): String

/**
 * Open a URL in the platform's default browser.
 * On iOS calls UIApplication.shared.open, on Android uses Intent.ACTION_VIEW.
 *
 * @return false when no browser could be asked to open it (no handler, no
 *   desktop integration, a malformed URL). True means the request was handed
 *   over, not that a page loaded: a caller waiting on the browser still needs
 *   its own patience (CIRISClient#284).
 */
expect fun openUrlInBrowser(url: String): Boolean

/**
 * Get the app version string (e.g., "2.3.1").
 * On Android reads from BuildConfig, on iOS from Bundle.main, on Desktop from constant.
 */
expect fun getAppVersion(): String

/**
 * Get the app build number/version code (e.g., "77").
 * On Android reads versionCode, on iOS reads CFBundleVersion, on Desktop returns "0".
 */
expect fun getAppBuildNumber(): String

/**
 * Start the test automation HTTP server if CIRIS_TEST_MODE is enabled.
 * On desktop: no-op (server is started from Main.kt).
 * On iOS: starts POSIX socket server on port 9091.
 * On Android: starts Ktor CIO server on port 9091.
 * Note: Port 9091 avoids collision with local LLM server (port 8091).
 */
expect fun startTestAutomationServer()
