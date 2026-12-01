package ai.ciris.mobile.shared.models

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Server 0.6's `prior_mesh` on GET /v1/setup/status (CSD-088 §2.3). */
class PriorMeshTest {
    private fun obj(s: String) = Json.parseToJsonElement(s) as JsonObject

    @Test fun anUpgradedHomeSaysSo() {
        val p = PriorMesh.fromSetupStatus(obj("""{"setup_required":true,"prior_mesh":{"edition":1,
            "reset_at":"2026-12-01T10:00:00Z","archive_until":"2026-12-31T10:00:00Z"}}"""))
        assertEquals(PriorMesh(1, "2026-12-01T10:00:00Z", "2026-12-31T10:00:00Z"), p)
    }

    @Test fun insideTheDataEnvelopeToo() {
        assertNotNull(PriorMesh.fromSetupStatus(obj("""{"data":{"setup_required":true,"prior_mesh":{"edition":1}}}""")))
    }

    @Test fun aNewInstallOrA05NodeHasNone() {
        assertNull(PriorMesh.fromSetupStatus(obj("""{"setup_required":true,"has_env_file":false}""")))
        assertNull(PriorMesh.fromSetupStatus(obj("""{"setup_required":true,"prior_mesh":null}""")))
        assertNull(PriorMesh.fromSetupStatus(obj("""{"setup_required":true,"prior_mesh":"edition 1"}""")))
    }

    @Test fun membersItCannotReadAreNullNotAGuess() {
        // Present but unreadable members still mean an upgraded home: the notice shows.
        assertEquals(PriorMesh(null, null, null), PriorMesh.fromSetupStatus(obj("""{"prior_mesh":{"edition":"1","reset_at":5}}""")))
    }
}
