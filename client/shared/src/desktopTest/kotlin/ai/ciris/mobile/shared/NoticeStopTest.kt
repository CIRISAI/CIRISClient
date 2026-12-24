package ai.ciris.mobile.shared

import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.AgentConditions
import ai.ciris.mobile.shared.models.OwnerResumeRefused
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.shell.ResumeState
import ai.ciris.mobile.shared.ui.shell.pressResume
import ai.ciris.mobile.shared.ui.shell.Notice
import ai.ciris.mobile.shared.ui.shell.stopNoticeOf
import java.io.File
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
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
    private var savedWords = LocalizationHelper.getManager()

    /** Which sentence a refusal gets depends on whether the bundle has one for its id. */
    @BeforeTest
    fun words() {
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
    }

    @AfterTest
    fun wordsBack() = LocalizationHelper.setManager(savedWords)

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
        assertEquals<ResumeState>(ResumeState.Idle, pressResume(agent) { asked = it })
        assertEquals(agent, asked, "the resume names the agent the read gave")
    }

    // csd-case: CSD-146 resume=refused
    @Test
    fun aRefusedResumeSaysWhy() = kotlinx.coroutines.test.runTest {
        // Every id the AI assistant and this device refuse a resume with (CSD-145 §3.2) has a sentence of its own.
        val own = listOf(
            "emergency.invalid_command_type", "emergency.command_stale", "emergency.command_from_future", "emergency.command_expired",
            "emergency.accord_holder_uses_halt", "emergency.signer_record_not_held", "emergency.signer_not_valid", "emergency.bad_signature",
            "emergency.signer_not_owner", "emergency.engine_unavailable", "emergency.not_stopped", "emergency.resume_failed",
            "emergency.command_replayed", "emergency.command_wrong_target", "emergency.resume_needs_target",
        )
        val said = own.associateWith { id ->
            val at = pressResume(agent) { throw OwnerResumeRefused("resume", 409, "$id: english", id) }
            assertEquals<ResumeState>(ResumeState.NotResumed(id), at, id)
            FirstRunKit.english.getString(id).also { assertFalse(it == id, "$id has no sentence") }
        }
        assertEquals(own.size, said.values.toSet().size, "and each its own: $said")
        for ((_, words) in said) assertFalse(Regex("\\b(agent|node|HTTP|\\d{3})\\b").containsMatchIn(words), words)
    }

    // csd-case: CSD-146 resume=refused
    @Test
    fun aRefusalOfThisDeviceIsSaidInPlainWords() = kotlinx.coroutines.test.runTest {
        suspend fun said(status: Int, id: String?) = pressResume(agent) { throw OwnerResumeRefused("compose", status, "english", id) }
        assertEquals<ResumeState>(ResumeState.NotResumed("auth.not_the_owner"), said(403, "auth.owner_gate.not_owner"))
        assertEquals<ResumeState>(ResumeState.NotResumed("auth.session_expired"), said(401, null))
        // No id, or one the bundle has no words for: the plain sentence, never the id.
        for (id in listOf(null, "auth.owner_gate.node_unowned", "auth.owner_gate.no_self_identity", "emergency.something_new")) {
            assertEquals<ResumeState>(ResumeState.NotResumed(Notice.NOT_RESUMED_KEY), said(409, id), "$id")
        }
    }

    // csd-case: CSD-146 resume=failed
    @Test
    fun aResumeWithNoAnswerIsNotSaidToHaveDoneNothing() = kotlinx.coroutines.test.runTest {
        // Posted to the AI assistant and no answer came: it may be starting. Nothing was posted when the first step got none.
        assertEquals<ResumeState>(ResumeState.NotResumed(Notice.RESUME_UNKNOWN_KEY), pressResume(agent) { throw OwnerResumeRefused("resume", null, "connection refused") })
        assertEquals<ResumeState>(ResumeState.NotResumed(Notice.NOT_RESUMED_KEY), pressResume(agent) { throw OwnerResumeRefused("compose", null, "connection refused") })
    }

    private fun src(rel: String): String {
        val roots = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin")
        return roots.map { File(it, "ai/ciris/mobile/shared/$rel") }.firstOrNull { it.exists() }?.readText()
            ?: error("$rel not found from ${File(".").absolutePath}")
    }

    @Test
    fun onlyTheDestinationsShellDrawsTheNotice() {
        val app = src("CIRISApp.kt")
        val shell = app.indexOf("ai.ciris.mobile.shared.ui.shell.DestinationsShell(")
        val notice = app.indexOf("ai.ciris.mobile.shared.ui.shell.NoticePlace(")
        assertTrue(shell in 1 until notice, "the notice is drawn in the destinations shell's call")
        assertEquals(1, Regex("""NoticePlace\(""").findAll(app).count(), "and nowhere else")
    }

    @Test
    fun theNoticeDrawsTheStopAloneUntilTheOrderIsRuled() {
        // CSD-149 §6.3, 13: one notice has no order, no control that puts it away, and sends no notification.
        val place = src("ui/shell/NoticePlace.kt")
        for (kind in listOf("notice_halt", "notice_call", "notice_update")) assertFalse(place.contains(kind), kind)
        assertEquals("notice_stop", Notice.NOTICE_STOP_TAG)
    }
}
