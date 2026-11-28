package ai.ciris.mobile.shared.models

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** CIRISAgent 2.24's health `install` (routes/system/schemas.py InstallInfo). */
class InstallInfoTest {
    private fun obj(s: String) = Json.parseToJsonElement(s) as JsonObject

    @Test fun signedInItCarriesTheUpgrade() {
        val i = InstallInfo.fromHealth(obj("""{"data":{"status":"healthy","install":{"agent_version":"2.24.0",
            "server_version":"0.5.255","client_version":"0.5.244","python_version":"3.13.1",
            "python_executable":"/usr/bin/python3","upgrade_argv":["/usr/bin/python3","-m","ciris_engine.cli","upgrade"],
            "upgrade_command":"/usr/bin/python3 -m ciris_engine.cli upgrade"}}}"""))
        assertEquals("2.24.0", i?.agentVersion)
        assertEquals(listOf("/usr/bin/python3", "-m", "ciris_engine.cli", "upgrade"), i?.upgradeArgv)
    }

    @Test fun signedOutItHasNoPathAndNoCommand() {
        val i = InstallInfo.fromHealth(obj("""{"install":{"agent_version":"2.24.0","server_version":null,
            "client_version":null,"python_version":"3.13.1","python_executable":null,"upgrade_argv":null,"upgrade_command":null}}"""))
        assertNull(i?.pythonExecutable)
        assertNull(i?.upgradeArgv)
        assertNull(i?.serverVersion)
    }

    @Test fun aNodeOrAnOlderAgentHasNone() {
        assertNull(InstallInfo.fromHealth(obj("""{"data":{"status":"healthy","version":"2.23.2"}}""")))
    }
}
