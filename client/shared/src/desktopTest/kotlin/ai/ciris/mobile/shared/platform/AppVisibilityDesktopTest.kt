package ai.ciris.mobile.shared.platform

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Desktop: always visible to the gate. A window in the background is still a running app. */
class AppVisibilityDesktopTest {

    @AfterTest fun tearDown() = AppVisibility.resetForTests()

    @Test
    fun theDesktopNeverWaits() {
        var now = 0L
        AppVisibility.resetForTests(clock = { now })
        assertFalse(AppVisibility.enforced, "desktop must not enforce the background gate")
        AppVisibility.reportBackground()
        now += 60 * 60_000
        assertTrue(AppVisibility.maySendNow(), "an hour behind other windows, a desktop request waited")
    }
}
