package ai.ciris.mobile.shared.testing

/**
 * Who may put the app into test mode (CIRISClient#473).
 *
 * THE RULE. A build that is not debuggable never enters test mode. Not from
 * anything outside the app (a file, a system property, an environment
 * variable, a launch argument), and not from the host's own code either. On
 * such a build the automation server is never opened and a call never gets
 * the test devices.
 *
 * WHAT HAPPENED. On a person's own phone the release app sent the grey-bar
 * test pattern and a 440 Hz tone into a video call instead of the camera and
 * the microphone. `/data/local/tmp/ciris_test_mode` was on the device, most
 * likely left by a QA run, and the Android actual honoured that file on every
 * build. Test mode is also the automation server on port 9091, which can
 * press every control in the app.
 *
 * NO EXCEPTION FOR A HOST'S MISTAKE. The host's own code may ask for test
 * mode ([enabled]'s `hostForced`: Android's `forceTestMode`, and
 * `TestAutomationState.isEnabled`, a public var, on Android and iOS). On a
 * debuggable build that is taken. On one that is not it is ignored, and the
 * log says so: a `qa` build type copied from `debug` with the flag left true
 * would otherwise ship the test pattern to every person who installed it.
 *
 * The decision is here, in common code with every input a parameter, so it is
 * tested on a desk and each platform's actual only supplies the inputs.
 */
object TestModeGate {
    /** The file `adb shell touch` leaves on an Android device (testing/gate/bringup.py arms and removes it). */
    const val ANDROID_SENTINEL = "/data/local/tmp/ciris_test_mode"

    /** The variable, on every platform that reads one. */
    const val VARIABLE = "CIRIS_TEST_MODE"

    private val ON = setOf("true", "1", "yes")

    /** Whether a variable's or property's value means on. */
    fun isOn(value: String?): Boolean = value?.lowercase() in ON

    /** One switch outside the app: its name for the log, and how to read it. */
    class Switch(val name: String, private val read: () -> Boolean) {
        /** A switch that cannot be read (a permission error on the file) is off. */
        fun isOn(): Boolean = try { read() } catch (_: Exception) { false }
    }

    /**
     * Whether the app is in test mode.
     *
     * [debuggable] is the RUNNING app's answer (Android: its own
     * `ApplicationInfo.FLAG_DEBUGGABLE`; iOS: a simulator or development-signed
     * build), never this library's build type: the library ships as a release
     * binary inside hosts of both kinds. When it answers false the answer is
     * false: [hostForced] counts for nothing and no switch is read at all.
     */
    fun enabled(hostForced: Boolean, debuggable: () -> Boolean, switches: List<Switch>): Boolean =
        debuggable() && (hostForced || switches.any { it.isOn() })

    /**
     * What is on and NOT honoured, because the build is not debuggable: the
     * host's force ([HOST_FORCE]) and each switch. For one line in the log at
     * startup, so a release app with a leftover file, or a host that forced
     * test mode by mistake, says why it is not in test mode.
     */
    fun ignored(debuggable: () -> Boolean, switches: List<Switch>, hostForced: Boolean = false): List<String> =
        if (debuggable()) emptyList()
        else listOfNotNull(HOST_FORCE.takeIf { hostForced }) + switches.filter { it.isOn() }.map { it.name }

    /** The name [ignored] gives the host's own force. */
    const val HOST_FORCE = "the host's forceTestMode"

    /** Every input outside the app that Android reads. */
    fun androidSwitches(
        fileExists: (String) -> Boolean,
        env: (String) -> String?,
        property: (String) -> String?,
    ): List<Switch> = listOf(
        Switch("file $ANDROID_SENTINEL") { fileExists(ANDROID_SENTINEL) },
        Switch("environment $VARIABLE") { isOn(env(VARIABLE)) },
        Switch("property $VARIABLE") { isOn(property(VARIABLE)) },
        Switch("property debug.$VARIABLE") { isOn(property("debug.$VARIABLE")) },
    )

    /** The one input outside the app that iOS reads. */
    fun iosSwitches(env: (String) -> String?): List<Switch> =
        listOf(Switch("environment $VARIABLE") { isOn(env(VARIABLE)) })

    /**
     * Whether an iOS provisioning profile (`embedded.mobileprovision`, read as
     * text) is a development one: `get-task-allow` true, the entitlement that
     * lets a debugger attach. An App Store, TestFlight, ad hoc or enterprise
     * build has it false or carries no profile at all ([profile] null).
     */
    fun provisionAllowsDebugging(profile: String?): Boolean =
        profile != null && GET_TASK_ALLOW.containsMatchIn(profile)

    private val GET_TASK_ALLOW = Regex("""<key>\s*get-task-allow\s*</key>\s*<true\s*/>""")
}
