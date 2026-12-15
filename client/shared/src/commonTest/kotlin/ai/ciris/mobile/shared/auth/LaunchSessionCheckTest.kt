package ai.ciris.mobile.shared.auth

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The launch check asks the session, not the node (iPhone, agent 3.0.10 over 3.0.3,
 * 2026-12-15): the stored session was refused by `/v1/auth/me` and by refresh, the
 * node's status answered without a session, and the app kept the dead session with no
 * sign-in offered.
 */
class LaunchSessionCheckTest {
    @Test fun aSessionTheNodeRefusesIsRefused() = runTest {
        assertTrue(launchSessionRefused(renewed = false) { false })
    }

    @Test fun aLiveSessionIsKept() = runTest {
        assertFalse(launchSessionRefused(renewed = false) { true })
    }

    @Test fun noAnswerIsNotARefusal() = runTest {
        assertFalse(launchSessionRefused(renewed = false) { null }, "the node could not tell")
        assertFalse(launchSessionRefused(renewed = false) { error("no route") }, "the probe failed")
    }

    @Test fun aSessionRenewedAMomentAgoIsNotAskedAgain() = runTest {
        var asked = false
        assertFalse(launchSessionRefused(renewed = true) { asked = true; false })
        assertFalse(asked, "a renewed session is live: the probe is not sent")
    }
}
