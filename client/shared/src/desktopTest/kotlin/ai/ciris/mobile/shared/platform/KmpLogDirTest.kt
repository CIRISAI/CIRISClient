package ai.ciris.mobile.shared.platform

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The desktop app's log is under the install's own home (CIRISClient#567): an app started with `CIRIS_HOME` set
 * to another directory wrote into `~/ciris/logs`, the default install's.
 */
class KmpLogDirTest {
    @Test
    fun anAppOnAnotherHomeLogsUnderThatHome() {
        assertEquals("/scratch/run/home/logs", kmpLogDir("/scratch/run/home", "/Users/someone"))
        assertEquals("/scratch/run/home/logs", kmpLogDir("/scratch/run/home/", "/Users/someone"))
    }

    @Test
    fun withNoHomeNamedTheLogIsUnderTheDefaultInstall() {
        assertEquals("/Users/someone/ciris/logs", kmpLogDir(null, "/Users/someone"))
        assertEquals("/Users/someone/ciris/logs", kmpLogDir("", "/Users/someone"))
        assertEquals("/Users/someone/ciris/logs", kmpLogDir("  ", "/Users/someone"))
    }

    @Test
    fun withNoUserHomeEitherItFallsBackAsBefore() {
        assertEquals("/tmp/ciris/logs", kmpLogDir(null, null))
    }
}
