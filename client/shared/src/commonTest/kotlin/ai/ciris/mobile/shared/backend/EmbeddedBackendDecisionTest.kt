package ai.ciris.mobile.shared.backend

import ai.ciris.mobile.shared.platform.AGENT_ENDPOINT
import ai.ciris.mobile.shared.platform.NODE_ONLY_ENDPOINT
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * CIRISClient#138 — "Resuming… Please wait…" over a run-without-AI install.
 *
 * The matrix is the rule: (which backend this install runs) × (supervisor
 * state) → (overlay, may revive). Every cell is written out, because the bug
 * lived in a cell nobody had looked at: NODE_ONLY × Thawing/Reviving.
 */
class EmbeddedBackendDecisionTest {

    private val everyState: List<BackendState> = listOf(
        BackendState.Live,
        BackendState.Thawing(0, 5_000),
        BackendState.Down(DeathEvidence.Refused),
        BackendState.Down(DeathEvidence.BudgetExpired(5_000)),
        BackendState.Reviving(1, 1_000),
        BackendState.GaveUp(5, "could not write .restart_signal"),
        BackendState.Unreachable("no network"),
        BackendState.NotOurs,
    )

    @Test
    fun run_without_ai_never_shows_an_overlay_whatever_the_supervisor_says() {
        for (state in everyState) {
            assertEquals(
                HostOverlay.NONE,
                hostOverlayFor(NODE_ONLY_ENDPOINT, state),
                "run without AI: :8080 down is the intended state, not a resume ($state)",
            )
        }
    }

    @Test
    fun run_without_ai_never_attempts_recovery() {
        assertFalse(embeddedAgentExpected(NODE_ONLY_ENDPOINT))
        assertFalse(mayReviveEmbeddedBackend(NODE_ONLY_ENDPOINT))
    }

    @Test
    fun with_ai_keeps_the_resuming_overlay_and_recovery() {
        assertTrue(embeddedAgentExpected(AGENT_ENDPOINT))
        assertTrue(mayReviveEmbeddedBackend(AGENT_ENDPOINT))
        assertEquals(HostOverlay.RESUMING, hostOverlayFor(AGENT_ENDPOINT, BackendState.Thawing(0, 5_000)))
        assertEquals(HostOverlay.RESUMING, hostOverlayFor(AGENT_ENDPOINT, BackendState.Reviving(2, 2_000)))
        assertEquals(
            HostOverlay.RESTART_REQUIRED,
            hostOverlayFor(AGENT_ENDPOINT, BackendState.GaveUp(5, "x")),
        )
    }

    @Test
    fun with_ai_shows_nothing_over_a_working_or_unaskable_backend() {
        for (state in listOf(
            BackendState.Live,
            BackendState.Down(DeathEvidence.Refused),
            BackendState.Unreachable("no network"),
            BackendState.NotOurs,
        )) {
            assertEquals(HostOverlay.NONE, hostOverlayFor(AGENT_ENDPOINT, state), "$state")
        }
    }

    // ------------------------------------------------------------------
    // The supervisor honours it
    // ------------------------------------------------------------------

    private class Host(var host: HostLiveness) : LocalBackendController {
        var reviveCalls = 0
        override val canRevive: Boolean = true
        override suspend fun hostLiveness() = host
        override suspend fun revive(): Result<Unit> { reviveCalls++; return Result.success(Unit) }
    }

    /**
     * The field sequence from run 37427594052: the runtime thread keeps
     * executing (the node lives in it) while :8080 refuses. With the old wiring
     * the thaw budget ran out and the supervisor wrote `.restart_signal`.
     */
    @Test
    fun supervisor_does_not_revive_after_run_without_ai() = runTest {
        var t = 0L
        val host = Host(HostLiveness.ALIVE)
        var endpoint = AGENT_ENDPOINT
        var outcome = ProbeOutcome.ANSWERED
        val sup = BackendSupervisor(
            probe = { outcome },
            controller = host,
            ownership = { Ownership.OURS },
            now = { t },
            mayRevive = { mayReviveEmbeddedBackend(endpoint) },
        )
        sup.onResumed()
        sup.tick() // the wizard ran against it
        outcome = ProbeOutcome.REFUSED

        // The person chooses Run without AI; :8080 stops on purpose.
        endpoint = NODE_ONLY_ENDPOINT
        val seen = mutableListOf<BackendState>()
        repeat(200) {
            t += 1_000
            sup.tick()
            seen += sup.state.value
            assertEquals(HostOverlay.NONE, hostOverlayFor(endpoint, sup.state.value), "tick $it: ${sup.state.value}")
        }

        assertEquals(0, host.reviveCalls, "nothing to revive on a run-without-AI install")
        assertTrue(seen.none { it is BackendState.Reviving || it is BackendState.GaveUp })
        assertTrue(seen.any { it is BackendState.Down }, "still REPORTED honestly, just not acted on")
    }

    /** The other half: a with-AI agent that genuinely died is still revived. */
    @Test
    fun supervisor_still_revives_a_with_ai_agent_that_died() = runTest {
        var t = 0L
        val host = Host(HostLiveness.DEAD)
        val sup = BackendSupervisor(
            probe = { ProbeOutcome.REFUSED },
            controller = host,
            ownership = { Ownership.OURS },
            now = { t },
            mayRevive = { mayReviveEmbeddedBackend(AGENT_ENDPOINT) },
        )
        sup.onResumed()
        t += 500
        sup.tick()

        assertEquals(1, host.reviveCalls)
        assertEquals(HostOverlay.RESUMING, hostOverlayFor(AGENT_ENDPOINT, sup.state.value))
    }

    // ------------------------------------------------------------------
    // Inactive for a moment is not away (seen on a real iPhone after "Allow")
    // ------------------------------------------------------------------

    private class Phone(var outcome: ProbeOutcome = ProbeOutcome.ANSWERED) {
        var t = 0L
        var asked = 0
        val host = Host(HostLiveness.ALIVE)
        val sup = BackendSupervisor(probe = { asked++; outcome }, controller = host, ownership = { Ownership.OURS }, now = { t })
        val overlay get() = hostOverlayFor(AGENT_ENDPOINT, sup.state.value)
        suspend fun second() { t += 1_000; sup.tick() }
    }

    @Test
    fun a_question_of_the_system_draws_nothing_over_the_page() = runTest {
        val p = Phone(); p.second()
        assertEquals(BackendState.Live, p.sup.state.value)
        repeat(3) {
            p.sup.onResumed() // active again, and it was never in the background
            assertEquals(HostOverlay.NONE, p.overlay, "the page was covered")
            assertEquals(BackendState.Live, p.sup.state.value)
        }
        val before = p.asked; p.second()
        assertEquals(before + 1, p.asked, "and the node is asked on")
    }

    @Test
    fun back_from_the_background_it_still_says_so_until_the_node_answers() = runTest {
        val p = Phone(); p.second()
        p.sup.onBackgrounded(); p.t += 3_600_000; p.outcome = ProbeOutcome.TIMEOUT
        p.sup.onResumed()
        assertEquals(HostOverlay.RESUMING, p.overlay, "at once, before anything was asked")
        // A question over the app meanwhile does not begin the wait anew: five seconds stay five.
        p.second(); p.second(); p.sup.onResumed(); p.second()
        assertEquals(BackendState.Thawing(3_000, 5_000), p.sup.state.value)
        assertEquals(HostOverlay.RESUMING, p.overlay)
        p.outcome = ProbeOutcome.ANSWERED; p.second()
        assertEquals(HostOverlay.NONE, p.overlay)
        p.sup.onResumed()
        assertEquals(HostOverlay.NONE, p.overlay, "and the next question draws nothing again")
        // Each stay in the background counts.
        p.sup.onBackgrounded(); p.sup.onResumed()
        assertEquals(HostOverlay.RESUMING, p.overlay)
    }

    /** The other side: what broke while a question stood there is found by the next look, as at any other time. */
    @Test
    fun a_node_that_ended_during_the_question_is_still_brought_back() = runTest {
        val p = Phone(); p.second()
        p.outcome = ProbeOutcome.REFUSED; p.host.host = HostLiveness.DEAD
        p.sup.onResumed(); p.second()
        assertEquals(1, p.host.reviveCalls)
        assertEquals(HostOverlay.RESUMING, p.overlay)
    }

    /** "Restart required" is not wiped away by a banner pulled down. */
    @Test
    fun what_was_given_up_stays_said_after_a_question() = runTest {
        val p = Phone(ProbeOutcome.REFUSED); p.host.host = HostLiveness.DEAD
        repeat(60) { p.t += 60_000; p.sup.tick() }
        assertEquals(HostOverlay.RESTART_REQUIRED, p.overlay, "${p.sup.state.value}")
        p.sup.onResumed()
        assertEquals(HostOverlay.RESTART_REQUIRED, p.overlay)
    }
}
