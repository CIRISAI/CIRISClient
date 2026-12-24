package ai.ciris.mobile.shared.backend

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The resume/restart contract.
 *
 * Two of these tests are the field bugs written down: [ios_does_not_restart_a_backend_that_is_merely_thawing]
 * is the iOS cold boot on every resume, and [android_recovers_a_service_that_stopped_itself]
 * is the Android backend that stayed dead until relaunch. If either regresses,
 * that platform's failure is back.
 *
 * No real time passes here. The clock is a variable and the supervisor is
 * tick-driven, so a 30-second budget and a 60-second sustained-health window
 * are asserted in microseconds.
 */
class BackendSupervisorTest {

    /** Scriptable host + probe, so each test states its scenario as data. */
    private class Fake(
        var host: HostLiveness = HostLiveness.ALIVE,
        private val revivable: Boolean = true,
        var reviveResult: () -> Result<Unit> = { Result.success(Unit) },
    ) : LocalBackendController {
        var reviveCalls = 0
        override val canRevive: Boolean get() = revivable
        override suspend fun hostLiveness() = host
        override suspend fun revive(): Result<Unit> {
            reviveCalls++
            return reviveResult()
        }
    }

    private class Clock(var t: Long = 0) { fun now() = t; fun advance(ms: Long) { t += ms } }

    private fun supervisor(
        fake: Fake,
        clock: Clock,
        outcome: () -> ProbeOutcome,
        ownership: Ownership = Ownership.OURS,
        policy: RevivePolicy = RevivePolicy(),
    ) = BackendSupervisor(
        probe = { outcome() },
        controller = fake,
        ownership = { ownership },
        policy = policy,
        now = clock::now,
    )

    // ------------------------------------------------------------------
    // The iOS bug
    // ------------------------------------------------------------------

    @Test
    fun ios_does_not_restart_a_backend_that_is_merely_thawing() = runTest {
        // The exact iOS scenario: app resumed, interpreter still thawing, so
        // the socket does not answer yet — but the runtime thread IS executing.
        val fake = Fake(host = HostLiveness.ALIVE)
        val clock = Clock()
        var outcome = ProbeOutcome.TIMEOUT
        val sup = supervisor(fake, clock, { outcome })

        sup.onResumed()

        // Twice the 2s deadline that shipped in PythonBridge.swift, and still
        // inside the resume budget. A resume is much faster than the ~14s cold
        // boot on a modern phone, so 4s of silence from a LIVE host is normal.
        repeat(4) { clock.advance(1_000); sup.tick() }

        assertIs<BackendState.Thawing>(sup.state.value, "a live host that has not answered is THAWING")
        assertEquals(0, fake.reviveCalls, "iOS cold-booted here on every resume; it must not")

        // And it wakes on its own, which is the whole point of waiting.
        outcome = ProbeOutcome.ANSWERED
        sup.tick()
        assertEquals(BackendState.Live, sup.state.value)
        assertEquals(0, fake.reviveCalls, "resumed without a restart")
    }

    @Test
    fun a_finished_runtime_thread_skips_the_wait_entirely() = runTest {
        // The branch PythonBridge.swift logged and never took: isFinished means
        // dead, and waiting 30s for a dead thread only delays the fix.
        val fake = Fake(host = HostLiveness.DEAD)
        val clock = Clock()
        val sup = supervisor(fake, clock, { ProbeOutcome.TIMEOUT })

        sup.onResumed()
        sup.tick()

        assertEquals(1, fake.reviveCalls, "positive evidence of death must short-circuit patience")
    }

    // ------------------------------------------------------------------
    // The Android bug
    // ------------------------------------------------------------------

    @Test
    fun android_recovers_a_service_that_stopped_itself() = runTest {
        // stopSelf() after the 3-minute background timeout. START_STICKY cannot
        // fire for this, and nothing else was watching.
        val fake = Fake(host = HostLiveness.DEAD)
        val clock = Clock()
        val sup = supervisor(fake, clock, { ProbeOutcome.REFUSED })

        sup.onResumed()
        sup.tick()

        assertTrue(fake.reviveCalls > 0, "the service stopped itself; nothing else will bring it back")
    }

    @Test
    fun a_refused_connection_on_an_unknown_host_is_death_not_patience() = runTest {
        // Desktop/wasm-shaped: the platform cannot report host liveness, but
        // the socket layer said nothing is listening. That IS evidence.
        val fake = Fake(host = HostLiveness.UNKNOWN)
        val clock = Clock()
        var outcome = ProbeOutcome.ANSWERED
        val sup = supervisor(fake, clock, { outcome })
        sup.tick() // it was up: before a start's first answer a refusal is only "not yet"
        outcome = ProbeOutcome.REFUSED

        sup.onResumed()
        sup.tick()

        assertEquals(1, fake.reviveCalls)
    }

    // ------------------------------------------------------------------
    // A restart someone asked for (CIRISClient#643)
    // ------------------------------------------------------------------

    @Test
    fun a_restart_someone_asked_for_is_not_a_death_and_costs_no_attempt() = runTest {
        val fake = Fake(host = HostLiveness.DEAD)
        val clock = Clock()
        var held = true
        val sup = BackendSupervisor(
            probe = { ProbeOutcome.REFUSED }, controller = fake, ownership = { Ownership.OURS },
            now = { clock.t }, heldBack = { held },
        )
        sup.onResumed()
        repeat(20) { clock.advance(5_000); sup.tick() }
        assertEquals(0, fake.reviveCalls, "it started a node beside the one being started")
        assertIs<BackendState.Thawing>(sup.state.value)

        // It ended and nothing answers: now it is a death, with every attempt still to spend.
        held = false
        clock.advance(5_000); sup.tick()
        assertEquals(1, fake.reviveCalls)
    }

    @Test
    fun a_home_another_node_holds_is_asked_about_once_and_not_in_a_loop() = runTest {
        val fake = Fake(host = HostLiveness.DEAD, reviveResult = { Result.failure(HomeInUseException("CIRIS already runs in this home")) })
        val clock = Clock()
        val sup = supervisor(fake, clock, { ProbeOutcome.REFUSED })
        sup.onResumed()
        repeat(20) { clock.advance(60_000); sup.tick() }
        assertEquals(1, fake.reviveCalls)
        assertIs<BackendState.GaveUp>(sup.state.value)
        sup.retryNow()
        clock.advance(60_000); sup.tick()
        assertEquals(2, fake.reviveCalls, "a person may ask again")
    }

    /** A Stop is no restart that takes long: it has no end of its own, and it is said as what it is (CSD-084). */
    @Test
    fun what_a_person_stopped_stays_stopped_until_they_start_it() = runTest {
        val fake = Fake(host = HostLiveness.DEAD)
        val clock = Clock()
        val sup = supervisor(fake, clock, { ProbeOutcome.REFUSED })
        try {
            BackendHold.stop()
            sup.onResumed()
            repeat(20) { clock.advance(BackendHold.LONGEST_MS); sup.tick() }
            assertEquals(0, fake.reviveCalls, "it started what a person had stopped")
            assertEquals(BackendState.Down(DeathEvidence.StoppedByPerson), sup.state.value)

            // The banner's Try again is theirs to press.
            sup.retryNow()
            assertFalse(BackendHold.active() || BackendHold.stoppedByPerson)
            clock.advance(5_000); sup.tick()
            assertEquals(1, fake.reviveCalls)
        } finally {
            BackendHold.release()
        }
    }

    /** The Stop was this device's node; the app went on to another device's, which is watched as ever. */
    @Test
    fun a_stop_on_this_device_does_not_hide_another_devices_node() = runTest {
        val clock = Clock()
        var outcome = ProbeOutcome.ANSWERED
        val sup = supervisor(Fake(host = HostLiveness.DEAD), clock, { outcome }, ownership = Ownership.REMOTE)
        try {
            BackendHold.stop()
            sup.onResumed()
            sup.tick()
            assertEquals(BackendState.Live, sup.state.value)
            outcome = ProbeOutcome.REFUSED
            repeat(10) { clock.advance(5_000); sup.tick() }
            assertEquals(BackendState.NotOurs, sup.state.value)
            assertTrue(BackendHold.stoppedByPerson, "and this device's stays stopped")
        } finally {
            BackendHold.release()
        }
    }

    @Test
    fun a_hold_ends_by_itself() {
        BackendHold.hold(nowMs = 1_000)
        assertTrue(BackendHold.active(nowMs = 1_000 + BackendHold.LONGEST_MS - 1))
        assertFalse(BackendHold.active(nowMs = 1_000 + BackendHold.LONGEST_MS))
        BackendHold.release()
        assertFalse(BackendHold.active(nowMs = 1_001))
    }

    // ------------------------------------------------------------------
    // Never revive what is not ours
    // ------------------------------------------------------------------

    @Test
    fun a_remote_node_is_never_restarted_even_when_the_platform_could() = runTest {
        val fake = Fake(host = HostLiveness.DEAD, revivable = true)
        val clock = Clock()
        val sup = supervisor(fake, clock, { ProbeOutcome.REFUSED }, ownership = Ownership.REMOTE)

        sup.onResumed()
        repeat(10) { clock.advance(5_000); sup.tick() }

        assertEquals(BackendState.NotOurs, sup.state.value)
        assertEquals(0, fake.reviveCalls, "someone else's research agent is not ours to restart")
    }

    @Test
    fun airplane_mode_is_not_a_dead_backend() = runTest {
        val fake = Fake(host = HostLiveness.UNKNOWN)
        val clock = Clock()
        val sup = supervisor(fake, clock, { ProbeOutcome.TRANSPORT })

        sup.onResumed()
        repeat(10) { clock.advance(10_000); sup.tick() }

        assertIs<BackendState.Unreachable>(sup.state.value)
        assertEquals(0, fake.reviveCalls, "restarting a node does not bring back the Wi-Fi")
    }

    @Test
    fun a_backgrounded_app_does_not_fight_the_deliberate_battery_stop() = runTest {
        val fake = Fake(host = HostLiveness.DEAD)
        val clock = Clock()
        val sup = supervisor(fake, clock, { ProbeOutcome.REFUSED })

        sup.onBackgrounded()
        sup.tick()

        assertEquals(0, fake.reviveCalls, "the 3-minute stop is a feature; reviving here is a battery leak")
    }

    // ------------------------------------------------------------------
    // Crash-loop protection
    // ------------------------------------------------------------------

    @Test
    fun revive_attempts_are_capped_and_then_it_asks_for_a_human() = runTest {
        val fake = Fake(host = HostLiveness.DEAD, reviveResult = { Result.failure(RuntimeException("boom")) })
        val clock = Clock()
        val policy = RevivePolicy(maxAttempts = 3)
        val sup = supervisor(fake, clock, { ProbeOutcome.REFUSED }, policy = policy)

        sup.onResumed()
        repeat(40) { clock.advance(30_000); sup.tick() }

        assertEquals(3, fake.reviveCalls, "capped")
        val s = sup.state.value
        assertIs<BackendState.GaveUp>(s)
        assertEquals("boom", s.lastError, "the UI needs something specific to say")
    }

    @Test
    fun backoff_grows_between_attempts() = runTest {
        val fake = Fake(host = HostLiveness.DEAD, reviveResult = { Result.failure(RuntimeException("x")) })
        val clock = Clock()
        val sup = supervisor(fake, clock, { ProbeOutcome.REFUSED }, policy = RevivePolicy(maxAttempts = 3))

        sup.onResumed()
        sup.tick()
        assertEquals(1, fake.reviveCalls)

        // Inside the 1s backoff: no second attempt.
        clock.advance(500); sup.tick()
        assertEquals(1, fake.reviveCalls, "backoff must actually hold")

        clock.advance(600); sup.tick()
        assertEquals(2, fake.reviveCalls)
    }

    /**
     * THE CRASH-LOOP TRAP.
     *
     * A backend that dies two seconds after every boot. Resetting the attempt
     * counter on first success — the obvious implementation — would clear it on
     * each brief success, so the cap could never trip and the device would loop
     * until the battery was flat. The guard has to require SUSTAINED health.
     */
    @Test
    fun a_backend_that_dies_right_after_every_boot_still_trips_the_cap() = runTest {
        val fake = Fake(host = HostLiveness.DEAD)
        val clock = Clock()
        var healthy = false
        val policy = RevivePolicy(maxAttempts = 3, sustainedHealthMs = 60_000)
        val sup = supervisor(
            fake, clock,
            { if (healthy) ProbeOutcome.ANSWERED else ProbeOutcome.REFUSED },
            policy = policy,
        )

        sup.onResumed()
        repeat(30) {
            // brief success, then death again — 2s of health, never 60
            healthy = true; clock.advance(2_000); sup.tick()
            healthy = false; clock.advance(30_000); sup.tick()
        }

        assertIs<BackendState.GaveUp>(sup.state.value, "2s of health must not clear the counter")
        assertEquals(3, fake.reviveCalls)
    }

    @Test
    fun sustained_health_does_clear_the_counter() = runTest {
        val fake = Fake(host = HostLiveness.DEAD, reviveResult = { Result.failure(RuntimeException("x")) })
        val clock = Clock()
        var healthy = false
        val policy = RevivePolicy(maxAttempts = 3, sustainedHealthMs = 60_000)
        val sup = supervisor(
            fake, clock,
            { if (healthy) ProbeOutcome.ANSWERED else ProbeOutcome.REFUSED },
            policy = policy,
        )

        sup.onResumed()
        clock.advance(30_000); sup.tick()          // attempt 1
        assertEquals(1, fake.reviveCalls)

        healthy = true
        sup.tick()                                  // live
        clock.advance(90_000); sup.tick()           // sustained past 60s -> reset
        assertEquals(BackendState.Live, sup.state.value)

        healthy = false
        fake.reviveResult = { Result.failure(RuntimeException("x")) }
        clock.advance(30_000); sup.tick()
        assertEquals(2, fake.reviveCalls)
        assertTrue(sup.state.value !is BackendState.GaveUp, "counter was cleared by real health")
    }

    // ------------------------------------------------------------------
    // Honesty of the reported state
    // ------------------------------------------------------------------

    @Test
    fun a_platform_without_a_local_backend_reports_but_never_pretends() = runTest {
        val clock = Clock()
        val sup = BackendSupervisor(
            probe = { ProbeOutcome.REFUSED },
            controller = NoLocalBackend,
            ownership = { Ownership.OURS },
            now = clock::now,
        )

        sup.onResumed()
        clock.advance(60_000); sup.tick()

        assertIs<BackendState.Down>(sup.state.value, "honest about the backend")
        // and no exception from NoLocalBackend.revive(), because it is never called
    }

    @Test
    fun a_requested_revive_is_not_reported_as_success() = runTest {
        // The revive CALL succeeding means we asked, not that the backend
        // answered. Same discipline as everywhere else here.
        val fake = Fake(host = HostLiveness.DEAD)
        val clock = Clock()
        val sup = supervisor(fake, clock, { ProbeOutcome.REFUSED })

        sup.onResumed()
        sup.tick()

        assertEquals(1, fake.reviveCalls)
        assertIs<BackendState.Thawing>(sup.state.value, "asked, not confirmed — the next probe decides")
    }

    @Test
    fun a_wedged_but_running_host_is_eventually_acted_on() {
        // Patience is not infinite. A host that stays ALIVE and never answers
        // is wedged, and the budget is the backstop that stops us waiting
        // forever on it.
        val fake = Fake(host = HostLiveness.ALIVE)
        val clock = Clock()
        var outcome = ProbeOutcome.ANSWERED
        val sup = supervisor(fake, clock, { outcome })

        kotlinx.coroutines.test.runTest {
            sup.tick() // it has answered: the ten minutes of a first start are not for it
            outcome = ProbeOutcome.TIMEOUT
            sup.onResumed()
            repeat(3) { clock.advance(5_000); sup.tick() }
            assertTrue(fake.reviveCalls > 0, "the thaw budget must expire, not stall")
        }
    }

    /**
     * THE ARM32 BOOT LOOP.
     *
     * A revived node COLD BOOTS — 22 services, ~14s on a modern phone and up to
     * ~45s on arm32. Judging that by the resume-sized budget would declare the
     * boot dead and restart it, then restart that, which is precisely the
     * CrashLoopBackOff a Kubernetes startup probe exists to prevent. The single
     * 30s budget this replaced would have done exactly that on arm32.
     */
    @Test
    fun a_slow_cold_boot_after_a_revive_is_not_restarted_again() = runTest {
        val fake = Fake(host = HostLiveness.ALIVE)
        val clock = Clock()
        var healthy = false
        val sup = supervisor(
            fake, clock,
            { if (healthy) ProbeOutcome.ANSWERED else ProbeOutcome.TIMEOUT },
            policy = RevivePolicy(thawBudgetMs = 5_000, bootBudgetMs = 90_000),
        )

        // Dead host -> one revive.
        fake.host = HostLiveness.DEAD
        sup.onResumed()
        sup.tick()
        assertEquals(1, fake.reviveCalls)

        // Now it is booting: host alive, not answering yet. 45 seconds of that
        // is a normal arm32 cold boot and must NOT be a second revive.
        fake.host = HostLiveness.ALIVE
        repeat(45) { clock.advance(1_000); sup.tick() }
        assertEquals(1, fake.reviveCalls, "an arm32 cold boot must not be restarted mid-boot")
        assertIs<BackendState.Thawing>(sup.state.value)

        healthy = true
        sup.tick()
        assertEquals(BackendState.Live, sup.state.value, "it came up on its own")
        assertEquals(1, fake.reviveCalls)
    }

    // ------------------------------------------------------------------
    // Ownership
    // ------------------------------------------------------------------

    @Test
    fun only_loopback_is_ours_to_restart() {
        assertEquals(Ownership.OURS, ownershipOf("http://127.0.0.1:4243"))
        assertEquals(Ownership.OURS, ownershipOf("http://localhost:8080"))
        assertEquals(Ownership.OURS, ownershipOf("http://0.0.0.0:8080"))
        assertEquals(Ownership.OURS, ownershipOf("HTTP://LOCALHOST:8080"), "case must not decide ownership")
    }

    @Test
    fun a_node_on_the_lan_belongs_to_someone_else() {
        // Same desk, still not ours. A research agent on the next machine is
        // exactly the case that must never be restarted from here.
        assertEquals(Ownership.REMOTE, ownershipOf("http://192.168.1.40:4243"))
        assertEquals(Ownership.REMOTE, ownershipOf("https://node.example.org"))
        assertEquals(Ownership.REMOTE, ownershipOf("http://10.0.0.7:8080"))
        // The host decides, not a name that stands somewhere in the text.
        assertEquals(Ownership.REMOTE, ownershipOf("http://localhost.example.org:4243"))
        assertEquals(Ownership.REMOTE, ownershipOf("http://localhost:x@node.example.org"))
    }

    @Test
    fun manual_retry_clears_the_guard() = runTest {
        val fake = Fake(host = HostLiveness.DEAD, reviveResult = { Result.failure(RuntimeException("x")) })
        val clock = Clock()
        val sup = supervisor(fake, clock, { ProbeOutcome.REFUSED }, policy = RevivePolicy(maxAttempts = 2))

        sup.onResumed()
        repeat(20) { clock.advance(30_000); sup.tick() }
        assertIs<BackendState.GaveUp>(sup.state.value)

        sup.retryNow()
        clock.advance(30_000); sup.tick()
        assertTrue(fake.reviveCalls > 2, "a human said try again")
    }

    // ------------------------------------------------------------------
    // The first start after an update (server 0.7.7: the store is changed, no API answers meanwhile)
    // ------------------------------------------------------------------

    /** A node that lives, and answers from [answersAt] on. A second a step. */
    private suspend fun firstStart(host: HostLiveness, answersAt: Long, minutes: Int): Pair<Fake, BackendSupervisor> {
        val fake = Fake(host = host)
        val clock = Clock()
        val sup = supervisor(fake, clock, { if (clock.t >= answersAt) ProbeOutcome.ANSWERED else ProbeOutcome.REFUSED })
        repeat(minutes * 60) {
            clock.advance(1_000)
            sup.tick()
            if (clock.t < answersAt) {
                val s = assertIs<BackendState.Thawing>(sup.state.value, "after ${clock.t / 1000} s")
                assertTrue(s.firstStart)
                assertFalse(noticeFor(s).isError, "waiting is not an error")
                assertEquals(HostOverlay.NONE, hostOverlayFor(ai.ciris.mobile.shared.platform.AGENT_ENDPOINT, s))
            }
        }
        return fake to sup
    }

    @Test
    fun a_living_node_that_has_not_answered_is_left_alone_for_three_and_nine_minutes() = runTest {
        for (host in listOf(HostLiveness.ALIVE, HostLiveness.UNKNOWN)) for (m in listOf(3, 9)) {
            val (fake, sup) = firstStart(host, answersAt = m * 60_000L, minutes = m)
            assertEquals(BackendState.Live, sup.state.value)
            assertEquals(0, fake.reviveCalls, "$host, $m minutes")
        }
    }

    @Test
    fun without_the_first_starts_time_a_node_nobody_can_vouch_for_is_started_again() = runTest {
        // What the app did before, so that the tests above are known to be able to fail.
        val fake = Fake(host = HostLiveness.UNKNOWN)
        val clock = Clock()
        val sup = supervisor(fake, clock, { ProbeOutcome.REFUSED }, policy = RevivePolicy(firstStartMs = 0))
        repeat(180) { clock.advance(1_000); sup.tick() }
        assertTrue(fake.reviveCalls > 0)
    }

    @Test
    fun one_that_dies_in_the_middle_is_acted_on_at_once() = runTest {
        val (fake, sup) = firstStart(HostLiveness.ALIVE, answersAt = Long.MAX_VALUE, minutes = 2)
        fake.host = HostLiveness.DEAD
        sup.tick()
        assertEquals(1, fake.reviveCalls)
    }

    @Test
    fun one_that_lives_and_never_answers_is_reported_and_never_started_again() = runTest {
        val fake = Fake(host = HostLiveness.ALIVE)
        val clock = Clock()
        val sup = supervisor(fake, clock, { ProbeOutcome.REFUSED })
        repeat(20 * 60) { clock.advance(1_000); sup.tick() }
        assertTrue(noticeFor(sup.state.value).isError, "after ten minutes it is said: ${sup.state.value}")
        assertEquals(0, fake.reviveCalls)
        // Retry waits again, and starts nothing beside it either.
        sup.retryNow()
        repeat(5 * 60) { clock.advance(1_000); sup.tick() }
        assertIs<BackendState.Thawing>(sup.state.value)
        assertEquals(0, fake.reviveCalls)
    }

    @Test
    fun one_that_has_answered_and_falls_silent_keeps_the_short_wait() = runTest {
        val fake = Fake(host = HostLiveness.ALIVE)
        val clock = Clock()
        var outcome = ProbeOutcome.ANSWERED
        val sup = supervisor(fake, clock, { outcome })
        sup.tick()
        outcome = ProbeOutcome.TIMEOUT
        repeat(7) { clock.advance(1_000); sup.tick() }
        assertEquals(1, fake.reviveCalls)
        // What it started has the long wait again.
        repeat(8 * 60) { clock.advance(1_000); sup.tick() }
        assertEquals(1, fake.reviveCalls)
    }

    @Test
    fun a_phone_that_slept_in_the_middle_goes_on_waiting() = runTest {
        val fake = Fake(host = HostLiveness.ALIVE)
        val clock = Clock()
        val sup = supervisor(fake, clock, { ProbeOutcome.REFUSED })
        repeat(60) { clock.advance(1_000); sup.tick() }
        sup.onBackgrounded(); clock.advance(8 * 3_600_000L); sup.onResumed()
        repeat(60) { clock.advance(1_000); sup.tick() }
        assertIs<BackendState.Thawing>(sup.state.value)
        assertEquals(0, fake.reviveCalls)
    }
}
