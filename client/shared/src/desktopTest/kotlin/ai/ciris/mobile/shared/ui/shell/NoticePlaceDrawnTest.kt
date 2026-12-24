package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.AgentCondition
import ai.ciris.mobile.shared.models.AgentConditions
import ai.ciris.mobile.shared.models.OwnerResumeRefused
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The owner's stop over every page (CSD-146), drawn: what stands under it while a resume is out, and after its answer. */
class NoticePlaceDrawnTest {
    private var savedWords = LocalizationHelper.getManager()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        FirstRunKit.arm()
    }

    @AfterTest
    fun tearDown() {
        FirstRunKit.disarm()
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private val stopped = AgentConditions(
        agent = "urn:agent", conditions = listOf(AgentCondition(kind = AgentCondition.STOPPED_BY_OWNER, by = "wa-owner")),
    )
    private val running = AgentConditions(agent = "urn:agent", conditions = emptyList())

    /** The notice's own tags, and the sentence under it. */
    private fun drawn() = FirstRunKit.registered.keys.filter { "notice" in it }.sorted()
    private fun english(key: String) = FirstRunKit.english.getString(key).also { assertFalse(it == key, "$key has no sentence") }

    private inner class Notices(var read: suspend () -> AgentConditions = { stopped }) : AutoCloseable {
        var reads = 0
        val asked = mutableListOf<String>()
        val answer = mutableListOf<CompletableDeferred<Unit>>()
        val scene = WordScene(900, 300) {
            FirstRunKit.Themed {
                NoticePlace(
                    hasAgent = true,
                    read = { reads++; read() },
                    resume = { asked += it; CompletableDeferred<Unit>().also { out -> answer += out }.await() },
                )
            }
        }

        fun press() {
            scene.until("the notice") { Notice.NOTICE_RESUME_TAG in drawn() }
            assertTrue(TestAutomation.triggerClick(Notice.NOTICE_RESUME_TAG))
            scene.until("the resume to be sent") { asked.isNotEmpty() }
        }

        override fun close() = scene.close()
    }

    @Test
    fun aResumeThatIsOutSaysSoAndTakesNoSecondPress() = Notices().use { n ->
        n.press()
        assertEquals(listOf(Notice.NOTICE_STOP_TAG, Notice.NOTICE_RESUMING_TAG).sorted(), drawn(), "no button while it is out")
        assertEquals(listOf(english("notice.stop.text"), english("notice.stop.resuming")), n.scene.words())
        assertFalse(TestAutomation.triggerClick(Notice.NOTICE_RESUME_TAG))

        // Taken: the line stays until the read after it says whether the stop still holds, and then all of it goes.
        val next = CompletableDeferred<AgentConditions>()
        val before = n.reads
        n.read = { next.await() }
        n.answer.single().complete(Unit)
        n.scene.until("the read after it") { n.reads > before }
        assertEquals(listOf(Notice.NOTICE_STOP_TAG, Notice.NOTICE_RESUMING_TAG).sorted(), drawn(), "not read back yet")
        next.complete(running)
        n.scene.until("the notice to go") { drawn().isEmpty() }
        assertEquals(listOf("urn:agent"), n.asked, "asked once, for the AI assistant the read named")
    }

    @Test
    fun aStopThatStillHoldsAfterItOffersResumeAgain() = Notices().use { n ->
        n.press()
        n.answer.single().complete(Unit)
        n.scene.until("the button to come back") { Notice.NOTICE_RESUME_TAG in drawn() }
        assertEquals(listOf(Notice.NOTICE_STOP_TAG, Notice.NOTICE_RESUME_TAG).sorted(), drawn())
    }

    @Test
    fun aRefusedResumeSaysItsOwnReasonAndMayBePressedAgain() {
        for (id in listOf("emergency.signer_not_owner", "emergency.command_expired", "emergency.engine_unavailable")) Notices().use { n ->
            n.press()
            n.answer.single().completeExceptionally(OwnerResumeRefused("resume", 409, "$id in english", id))
            n.scene.until("the refusal of $id") { Notice.NOTICE_NOT_RESUMED_TAG in drawn() }
            assertEquals(listOf(Notice.NOTICE_STOP_TAG, Notice.NOTICE_NOT_RESUMED_TAG, Notice.NOTICE_RESUME_TAG).sorted(), drawn(), id)
            assertEquals(english(id), FirstRunKit.registered[Notice.NOTICE_NOT_RESUMED_TAG]?.text)
            assertTrue(english(id) in n.scene.words(), "$id: ${n.scene.words()}")
        }
    }

    @Test
    fun aResumeWithNoAnswerSaysThatItIsNotKnown() = Notices().use { n ->
        n.press()
        n.answer.single().completeExceptionally(OwnerResumeRefused("resume", null, "connection reset"))
        n.scene.until("the line") { Notice.NOTICE_NOT_RESUMED_TAG in drawn() }
        assertTrue(english("notice.stop.resume_unknown") in n.scene.words(), "${n.scene.words()}")
        assertFalse(english("notice.stop.not_resumed") in n.scene.words(), "it may have happened")
    }
}
