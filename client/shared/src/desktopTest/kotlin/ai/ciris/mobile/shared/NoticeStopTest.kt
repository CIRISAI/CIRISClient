package ai.ciris.mobile.shared

import ai.ciris.mobile.shared.models.AgentConditions
import ai.ciris.mobile.shared.models.OwnerResumeRefused
import ai.ciris.mobile.shared.ui.shell.ResumeState
import ai.ciris.mobile.shared.ui.shell.pressResume
import ai.ciris.mobile.shared.ui.shell.Notice
import ai.ciris.mobile.shared.ui.shell.stopNoticeOf
import java.io.File
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * THE NOTICE (CSD-146 §5): `notice_stop` is drawn only while the agent's conditions read lists the owner's stop, Resume
 * only for the owner, and nothing at all from a failed read. The bodies below are the agent's own shape
 * (CIRISAgent `schemas/runtime/agent_conditions.py`), as `GET /v1/agent/conditions` answers them, unwrapped.
 */
class NoticeStopTest {
    private val json = Json { ignoreUnknownKeys = true }
    private fun read(body: String) = json.decodeFromString(AgentConditions.serializer(), body)
    private val agent = "urn:ietf:params:oauth:ckt:sha-256:abc"

    // csd-case: CSD-146 conditions=ok
    @Test
    fun theOwnersStopIsANoticeAndTheOwnerMayResume() {
        val n = assertNotNull(stopNoticeOf(read(
            """{"revision":3,"agent":"$agent","conditions":[{"kind":"stopped_by_owner","since":"2026-12-19T10:00:00Z","by":"wa-owner","reason":"owner stops the agent"}]}""",
        )))
        assertTrue(n.owner)
        assertTrue(n.canResume)
        assertEquals(agent, n.agent)
    }

    @Test
    fun anotherSessionSeesTheNoticeButNoResume() {
        // The agent gives `by` and `reason` of the owner's stop to the owner's session only.
        val n = assertNotNull(stopNoticeOf(read(
            """{"revision":3,"agent":"$agent","conditions":[{"kind":"stopped_by_owner","since":"2026-12-19T10:00:00Z","by":null,"reason":null}]}""",
        )))
        assertFalse(n.owner)
        assertFalse(n.canResume)
    }

    @Test
    fun withNoTargetThereIsNoResume() {
        // A resume must name the agent it restarts (`emergency.resume_needs_target`); with no engine up there is none.
        val n = assertNotNull(stopNoticeOf(read(
            """{"revision":1,"agent":null,"conditions":[{"kind":"stopped_by_owner","since":"2026-12-19T10:00:00Z","by":"wa-owner"}]}""",
        )))
        assertFalse(n.canResume)
    }

    @Test
    fun nothingHoldingOrOtherConditionsDrawNoStopNotice() {
        assertNull(stopNoticeOf(read("""{"revision":0,"agent":"$agent","conditions":[]}""")))
        assertNull(stopNoticeOf(read(
            """{"revision":2,"agent":"$agent","conditions":[{"kind":"paused","since":"2026-12-19T10:00:00Z"},{"kind":"halted","since":"2026-12-19T10:00:00Z"},{"kind":"setup_incomplete","since":"2026-12-19T10:00:00Z"}]}""",
        )), "a pause, a halt and an unclaimed node are not the owner's stop")
    }

    // csd-case: CSD-146 conditions=failed
    @Test
    fun aFailedReadDrawsNothingAndNoAllClear() {
        // No answer is not "nothing holds" (L3): there is nothing to draw, and no line saying so.
        assertNull(stopNoticeOf(null))
    }

    // csd-case: CSD-146 resume=done
    @Test
    fun anAcceptedResumeLeavesTheNoticeToTheNextRead() = kotlinx.coroutines.test.runTest {
        var asked: String? = null
        assertEquals(ResumeState.IDLE, pressResume(agent) { asked = it })
        assertEquals(agent, asked, "the resume names the agent the read gave")
    }

    // csd-case: CSD-146 resume=refused
    @Test
    fun aRefusedResumeIsNotResumed() = kotlinx.coroutines.test.runTest {
        assertEquals(ResumeState.NOT_RESUMED, pressResume(agent) { throw OwnerResumeRefused("resume", 409, "emergency.not_stopped") })
        assertEquals(ResumeState.NOT_RESUMED, pressResume(agent) { throw OwnerResumeRefused("compose", 403, "auth.owner_gate.not_owner") })
    }

    // csd-case: CSD-146 resume=failed
    @Test
    fun anUnansweredResumeIsNotResumed() = kotlinx.coroutines.test.runTest {
        assertEquals(ResumeState.NOT_RESUMED, pressResume(agent) { throw OwnerResumeRefused("resume", null, "connection refused") })
    }

    private fun src(rel: String): String {
        val roots = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin")
        return roots.map { File(it, "ai/ciris/mobile/shared/$rel") }.firstOrNull { it.exists() }?.readText()
            ?: error("$rel not found from ${File(".").absolutePath}")
    }

    @Test
    fun onlyTheDestinationsShellDrawsTheNotice() {
        val app = src("CIRISApp.kt")
        val branch = app.indexOf("} else if (shellIsDestinations()) {")
        val grid = app.indexOf("ai.ciris.mobile.shared.ui.shell.CirclesShell(", branch)
        val notice = app.indexOf("ai.ciris.mobile.shared.ui.shell.NoticePlace(")
        assertTrue(branch in 1 until notice && notice < grid, "the notice is drawn in the destinations branch, before the grid's")
        assertEquals(1, Regex("""NoticePlace\(""").findAll(app).count(), "and nowhere else")
        assertFalse(src("ui/shell/CirclesShell.kt").contains("NoticePlace"), "the grid draws no notice (arm A)")
    }

    @Test
    fun theNoticeDrawsTheStopAloneUntilTheOrderIsRuled() {
        // CSD-149 §6.3, 13: one notice has no order, no control that puts it away, and sends no notification.
        val place = src("ui/shell/NoticePlace.kt")
        for (kind in listOf("notice_halt", "notice_call", "notice_update")) assertFalse(place.contains(kind), kind)
        assertEquals("notice_stop", Notice.NOTICE_STOP_TAG)
    }
}
