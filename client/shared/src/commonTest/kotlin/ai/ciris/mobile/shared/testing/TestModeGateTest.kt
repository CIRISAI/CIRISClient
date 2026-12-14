package ai.ciris.mobile.shared.testing

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A build that is not debuggable never enters test mode from outside the app
 * (CIRISClient#473): a release app on a person's phone sent the test pattern
 * and a tone into a call because a file was on the device.
 */
class TestModeGateTest {

    /** A device with every switch Android reads turned on. */
    private fun everythingOn(reads: MutableList<String> = mutableListOf()) = TestModeGate.androidSwitches(
        fileExists = { reads += it; it == TestModeGate.ANDROID_SENTINEL },
        env = { reads += it; "true" },
        property = { reads += it; "1" },
    )

    private val nothingOn = TestModeGate.androidSwitches(fileExists = { false }, env = { null }, property = { null })

    @Test fun aReleaseBuildIsNotInTestModeWithTheFilePresentAndThePropertiesSet() {
        assertFalse(TestModeGate.enabled(hostForced = false, debuggable = { false }, switches = everythingOn()))
    }

    @Test fun aReleaseBuildIgnoresEachSwitchOnItsOwn() {
        for (on in everythingOn()) {
            assertFalse(
                TestModeGate.enabled(hostForced = false, debuggable = { false }, switches = listOf(on)),
                "${on.name} put a release build into test mode",
            )
        }
    }

    @Test fun aReleaseBuildDoesNotEvenReadTheSwitches() {
        val reads = mutableListOf<String>()
        TestModeGate.enabled(hostForced = false, debuggable = { false }, switches = everythingOn(reads))
        assertEquals(emptyList(), reads)
    }

    @Test fun aDebuggableBuildHonoursEachSwitch() {
        assertTrue(TestModeGate.enabled(hostForced = false, debuggable = { true }, switches = everythingOn()))
        for (on in everythingOn()) {
            assertTrue(
                TestModeGate.enabled(hostForced = false, debuggable = { true }, switches = listOf(on)),
                "${on.name} did not put a debuggable build into test mode",
            )
        }
    }

    @Test fun aDebuggableBuildWithNoSwitchIsNotInTestMode() {
        assertFalse(TestModeGate.enabled(hostForced = false, debuggable = { true }, switches = nothingOn))
    }

    @Test fun aReleaseBuildIgnoresTheHostsForceToo() {
        // No exception for a host's mistake: a release build never sends a test pattern and never opens the server.
        assertFalse(TestModeGate.enabled(hostForced = true, debuggable = { false }, switches = nothingOn))
        assertFalse(TestModeGate.enabled(hostForced = true, debuggable = { false }, switches = everythingOn()))
    }

    @Test fun aDebuggableBuildTakesTheHostsForce() {
        assertTrue(TestModeGate.enabled(hostForced = true, debuggable = { true }, switches = nothingOn))
    }

    @Test fun aReleaseBuildNamesTheForceItIgnored() {
        assertEquals(
            listOf(TestModeGate.HOST_FORCE),
            TestModeGate.ignored(debuggable = { false }, switches = nothingOn, hostForced = true),
        )
        assertEquals(emptyList(), TestModeGate.ignored(debuggable = { true }, switches = nothingOn, hostForced = true))
    }

    @Test fun theFileIsTheOneTheHarnessArms() {
        // testing/gate/bringup.py ANDROID_TEST_SENTINEL; a different path here and the Android leg never comes up.
        assertEquals("/data/local/tmp/ciris_test_mode", TestModeGate.ANDROID_SENTINEL)
        val asked = mutableListOf<String>()
        TestModeGate.androidSwitches(fileExists = { asked += it; false }, env = { null }, property = { null })
            .forEach { it.isOn() }
        assertEquals(listOf(TestModeGate.ANDROID_SENTINEL), asked)
    }

    @Test fun aReleaseBuildNamesWhatItIgnored() {
        assertEquals(
            listOf(
                "file /data/local/tmp/ciris_test_mode",
                "environment CIRIS_TEST_MODE",
                "property CIRIS_TEST_MODE",
                "property debug.CIRIS_TEST_MODE",
            ),
            TestModeGate.ignored(debuggable = { false }, switches = everythingOn()),
        )
        assertEquals(emptyList(), TestModeGate.ignored(debuggable = { true }, switches = everythingOn()))
        assertEquals(emptyList(), TestModeGate.ignored(debuggable = { false }, switches = nothingOn))
    }

    @Test fun aSwitchThatCannotBeReadIsOff() {
        val unreadable = TestModeGate.androidSwitches(
            fileExists = { throw IllegalStateException("permission denied") },
            env = { null },
            property = { null },
        )
        assertFalse(TestModeGate.enabled(hostForced = false, debuggable = { true }, switches = unreadable))
    }

    @Test fun onIsTrueOneOrYes() {
        for (v in listOf("true", "TRUE", "1", "yes", "Yes")) assertTrue(TestModeGate.isOn(v), v)
        for (v in listOf(null, "", "false", "0", "no", "on")) assertFalse(TestModeGate.isOn(v), v.toString())
    }

    @Test fun iosReadsTheVariableOnADevelopmentOrSimulatorBuildOnly() {
        val set = TestModeGate.iosSwitches { if (it == "CIRIS_TEST_MODE") "true" else null }
        assertFalse(TestModeGate.enabled(hostForced = false, debuggable = { false }, switches = set))
        assertTrue(TestModeGate.enabled(hostForced = false, debuggable = { true }, switches = set))
        assertFalse(TestModeGate.enabled(hostForced = false, debuggable = { true }, switches = TestModeGate.iosSwitches { null }))
    }

    @Test fun onlyADevelopmentProfileAllowsDebugging() {
        val development = "<plist><dict><key>Entitlements</key><dict>\n\t<key>get-task-allow</key>\n\t<true/>\n</dict></dict></plist>"
        val distribution = "<plist><dict><key>Entitlements</key><dict>\n\t<key>get-task-allow</key>\n\t<false/>\n</dict></dict></plist>"
        assertTrue(TestModeGate.provisionAllowsDebugging(development))
        assertFalse(TestModeGate.provisionAllowsDebugging(distribution))
        // An App Store build carries no profile.
        assertFalse(TestModeGate.provisionAllowsDebugging(null))
        assertFalse(TestModeGate.provisionAllowsDebugging(""))
        // The key with another key's true after it is not a development profile.
        assertFalse(TestModeGate.provisionAllowsDebugging("<key>get-task-allow</key><false/><key>other</key><true/>"))
    }
}
