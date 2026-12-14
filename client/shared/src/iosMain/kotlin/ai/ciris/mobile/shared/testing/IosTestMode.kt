@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package ai.ciris.mobile.shared.testing

import kotlinx.cinterop.toKString
import platform.Foundation.NSBundle
import platform.Foundation.NSISOLatin1StringEncoding
import platform.Foundation.NSString
import platform.Foundation.stringWithContentsOfFile
import platform.posix.getenv

/**
 * Whether this binary was compiled for the simulator. The compiler target's
 * answer (one `actual` per target), not the `SIMULATOR_*` environment: the
 * environment is the thing a release build must not be steered by.
 */
internal expect val builtForSimulator: Boolean

/**
 * Test mode on iOS: `CIRIS_TEST_MODE` in the process environment, honoured
 * only by a simulator build or a development-signed one (CIRISClient#473,
 * [TestModeGate]).
 *
 * The variable reaches the app from outside it: `simctl launch` passes
 * `SIMCTL_CHILD_*`, and Xcode or `devicectl device process launch
 * --environment-variables` sets it on a device. An App Store, TestFlight, ad
 * hoc or enterprise build ignores it, so it never opens the automation server
 * and a call never gets the test pattern in place of the camera.
 *
 * "Development-signed" is the provisioning profile in the app's own bundle
 * carrying `get-task-allow`, the entitlement that lets a debugger attach. The
 * bundle is signed and read-only, so nothing on the device can add it.
 */
object IosTestMode {
    private val developmentSigned: Boolean by lazy {
        val path = NSBundle.mainBundle.pathForResource("embedded", "mobileprovision")
        // A signed container around a text plist: Latin-1 decodes every byte, and the key is ASCII.
        val profile = path?.let { NSString.stringWithContentsOfFile(it, NSISOLatin1StringEncoding, null) as String? }
        TestModeGate.provisionAllowsDebugging(profile)
    }

    private val switches = TestModeGate.iosSwitches { getenv(it)?.toKString() }

    /** A simulator build, or a device build signed for development. */
    fun debuggable(): Boolean = builtForSimulator || developmentSigned

    fun enabled(): Boolean = TestModeGate.enabled(hostForced = false, debuggable = ::debuggable, switches = switches)

    /** The switches that are on and not honoured, for one line in the log at startup. */
    fun ignored(): List<String> = TestModeGate.ignored(::debuggable, switches)
}
