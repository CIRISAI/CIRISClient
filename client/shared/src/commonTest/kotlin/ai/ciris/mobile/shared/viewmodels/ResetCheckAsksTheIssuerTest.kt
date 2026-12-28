package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.TwoDevices
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * After "Start over" or "Erase everything" and the restart the old session is asked about, at the device that issued it
 * (CSD-039). The app that asks is a new one: it knows nothing of the session but what the record says.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ResetCheckAsksTheIssuerTest {
    private val here = "http://127.0.0.1:4243"
    private val there = "https://second.example"
    private val session = "from-before"

    private class Kept(var value: String? = null) : ResetCheckStore {
        override suspend fun load() = value
        override suspend fun save(value: String?) { this.value = value }
    }

    private fun TestScope.devices(refuse: Boolean) = TwoDevices(StandardTestDispatcher(testScheduler), refuses = { refuse })

    /** The act on a signed-in app at [at], then a new start of the app, which asks at [asks]. */
    private suspend fun TestScope.outcome(kind: UnknownActKind, refuse: Boolean, at: String = here, asks: String = at, remote: Boolean = false): Pair<ResetCheckOutcome?, List<String?>> {
        val devices = devices(refuse)
        val store = Kept()
        val before = CIRISApiClient(at, null, devices.engine).apply { setAccessToken(session, from = at) }
        ResetCheck.through(before, store).arm(kind, before.getAccessToken())
        val after = CIRISApiClient(asks, null, devices.engine)
        val result = ResetCheck.through(after, store).check(isFirstRun = !remote, remote = remote)
        assertEquals(kind, result?.kind)
        assertEquals(null, store.value, "asked once")
        return result?.outcome to devices.carried.filter { it.url.encodedPath == "/v1/auth/me" }.map { it.session }
    }

    @Test fun theOldSessionIsRefusedSoItIsDone() = runTest {
        for (kind in UnknownActKind.entries) assertEquals(ResetCheckOutcome.DONE to listOf<String?>(session), outcome(kind, refuse = true), "$kind")
    }

    @Test fun theOldSessionStillWorksSoItIsNotDone() = runTest {
        for (kind in UnknownActKind.entries) assertEquals(ResetCheckOutcome.OLD_SESSION_WORKS to listOf<String?>(session), outcome(kind, refuse = false), "$kind")
        assertEquals(ResetCheckOutcome.OLD_SESSION_WORKS to listOf<String?>(session), outcome(UnknownActKind.WIPE_KEY, refuse = false, at = there, remote = true), "a CIRIS this app did not start")
    }

    @Test fun anotherDeviceIsNotAskedAndGetsNoSession() = runTest {
        for ((at, asks) in listOf(here to there, there to here, there to "https://first.example", there to "http://second.example")) {
            assertEquals(ResetCheckOutcome.NOT_KNOWN to emptyList<String?>(), outcome(UnknownActKind.WIPE_KEY, refuse = true, at = at, asks = asks), "$at, $asks")
        }
    }

    @Test fun aRecordFromBeforeTheIssuerWasKeptIsReadAndNobodyIsAsked() = runTest {
        val devices = devices(refuse = true)
        val store = Kept("""{"kind":"${UnknownActKind.WIPE_KEY.name}","session":"$session"}""")
        val check = ResetCheck.through(CIRISApiClient(here, null, devices.engine), store)
        assertEquals(UnknownActKind.WIPE_KEY, check.dueKind())
        assertEquals(ResetCheckOutcome.NOT_KNOWN, check.check(isFirstRun = true)?.outcome)
        assertTrue(devices.carried.isEmpty(), "${devices.carried.map { it.url }}")
    }

    @Test fun aSessionNobodyKnowsTheDeviceOfIsKeptWithoutOneAndGoesNowhere() = runTest {
        val devices = devices(refuse = true)
        val store = Kept()
        val before = CIRISApiClient(here, null, devices.engine).apply { setAccessToken(session) }
        ResetCheck.through(before, store).arm(UnknownActKind.RESET_ACCOUNT, before.getAccessToken())
        assertEquals(ResetCheckOutcome.NOT_KNOWN, ResetCheck.through(CIRISApiClient(here, null, devices.engine), store).check(isFirstRun = true)?.outcome)
        assertTrue(devices.carried.isEmpty())
    }
}
