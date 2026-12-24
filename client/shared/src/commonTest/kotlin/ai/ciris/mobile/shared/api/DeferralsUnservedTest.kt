package ai.ciris.mobile.shared.api

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * CSD-041: which statuses on `GET /v1/wa/deferrals` say that this device has
 * no such list (drawn "not on this device", never "nothing waiting"). A 503 is
 * the agent saying its WA service is missing (`routes/wa.py:41`); CC 4.3
 * freezes an agent without one, so that answer must surface as a failed read.
 */
class DeferralsUnservedTest {
    @Test
    fun aRouterThatNeverHadTheRouteReadsAsNotOnThisDevice() {
        for (s in listOf(404, 405, 501)) assertTrue(s in DEFERRALS_UNSERVED, "$s")
    }

    @Test
    fun aMissingWaServiceIsAFailedRead() {
        assertFalse(503 in DEFERRALS_UNSERVED, "503 = WA service missing; the list is served here")
        assertFalse(502 in DEFERRALS_UNSERVED)
    }

    @Test
    fun anExpiredTokenIsARefusal() {
        assertFalse(401 in DEFERRALS_UNSERVED)
        assertFalse(403 in DEFERRALS_UNSERVED)
    }
}
