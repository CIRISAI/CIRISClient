package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.models.AgentRead
import ai.ciris.mobile.shared.models.PartnershipOptionsDto
import ai.ciris.mobile.shared.platform.DisabledControls
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import ai.ciris.mobile.shared.viewmodels.ConsentWriteOutcome
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** **The consent page, drawn** (CSD-054, CIRISClient#687, #727): what each answer looks like, and what "Partnered" promises. */
class ConsentScreenDrawnTest {

    @BeforeTest fun arm() = FirstRunKit.arm()

    @AfterTest fun disarm() = FirstRunKit.disarm()

    private val temporary = ConsentStreamInfo("temporary", "Temporary", "We forget about you in 14 days", durationDays = 14, autoForget = true)
    private val partnered = ConsentStreamInfo("partnered", "Partnered", "Mutual growth", learningEnabled = true, requiresApproval = true)
    private val anonymous = ConsentStreamInfo("anonymous", "Anonymous", "Statistics only", learningEnabled = true, identityRemoved = true)
    private val record = ConsentScreenData(
        hasConsent = true, currentStream = "anonymous",
        availableStreams = listOf(temporary, partnered, anonymous),
    )
    private val named = AgentRead.Ok(PartnershipOptionsDto(requiredCategories = listOf("interaction", "preference", "improvement"), revocation = "Can be revoked at any time"))

    private val data = mutableStateOf(record)
    private val loading = mutableStateOf(false)
    private val outcome = mutableStateOf<ConsentWriteOutcome?>(null)
    private val options = mutableStateOf<AgentRead<PartnershipOptionsDto>?>(named)
    private val changed = mutableListOf<String>()
    private var requested = 0

    @Composable
    private fun Page() = FirstRunKit.Themed {
        ConsentScreen(
            consentData = data.value, isLoading = loading.value, onStreamSelect = { changed += it }, onRequestPartnership = { requested++ },
            onRefresh = {}, onNavigateBack = {}, writeOutcome = outcome.value, partnershipOptions = options.value,
        )
    }

    private fun draw(look: (FirstRunKit.Scene) -> Unit) = FirstRunKit.Scene(900, 6000, 1f) { Page() }.use { scene ->
        scene.frames(3)
        look(scene)
    }

    private fun text(tag: String): String = assertNotNull(FirstRunKit.registered[tag], "no $tag; drawn: ${FirstRunKit.registered.keys.sorted()}").text.orEmpty()
    private fun drawn(tag: String) = tag in FirstRunKit.registered

    private fun until(scene: FirstRunKit.Scene, tag: String) {
        val end = System.nanoTime() + 5_000_000_000L
        while (!drawn(tag)) {
            assertTrue(System.nanoTime() < end, "no $tag; drawn: ${FirstRunKit.registered.keys.sorted()}")
            scene.frames(1)
            Thread.sleep(10)
        }
    }

    @Test
    fun whileAReadIsOutNothingOfTheLastAnswerIsDrawn() = draw { scene ->
        assertTrue(drawn("card_consent_status"))
        loading.value = true
        scene.frames(3)
        assertEquals("loading", text("state_consent_record"))
        assertTrue(drawn("consent_loading"))
        assertEquals(emptyList(), FirstRunKit.registered.keys.filter { it.startsWith("btn_stream_") || it.startsWith("card_consent") || it.startsWith("row_consent") || it.startsWith("partnership_") })
    }

    // csd-case: CSD-054 record.answer=answered
    @Test
    fun withNoRecordThePageClaimsNoStream() {
        data.value = record.copy(hasConsent = false, currentStream = null)
        draw {
            assertEquals("empty", text("state_consent_record"))
            assertTrue(drawn("consent_none"))
            assertFalse(drawn("card_consent_status"), "a status card says a stream, and there is none")
        }
    }

    /** The day the AI assistant sends is the first consent's and stays through every change, so no stream is said to be so since then. */
    @Test
    fun theCurrentStreamIsNamedWithItsEndAndWithNoDayItIsSoSince() = draw { scene ->
        assertEquals("Anonymous", text("card_consent_status"))
        val end = "2027-01-07T07:00:00Z"
        data.value = record.copy(currentStream = "temporary", expiresAt = end)
        scene.frames(3)
        assertEquals("Temporary\nExpires: ${ai.ciris.mobile.shared.ceg.messageTime(end)}", text("card_consent_status"))
    }

    // csd-case: CSD-054 options=failed
    @Test
    fun partneredIsOffAndSaysWhyUntilTheAssistantHasNamedWhatItCovers() {
        options.value = null
        draw { scene ->
            assertTrue(DisabledControls.isDisabled("btn_stream_partnered"))
            assertFalse(TestAutomation.triggerClick("btn_stream_partnered"))
            until(scene, "btn_stream_partnered__reason")
            assertEquals("Loading", text("btn_stream_partnered__reason"))

            options.value = AgentRead.Failed(ReadFailure.Failed("API error: HTTP 503"))
            scene.frames(3)
            assertEquals("What a partnership covers couldn't be read, so you can't ask for one right now. Refresh to try again.", text("btn_stream_partnered__reason"))
            assertEquals(0, requested)

            options.value = named
            scene.frames(3)
            assertFalse(drawn("btn_stream_partnered__reason"))
            assertTrue(TestAutomation.triggerClick("btn_stream_partnered"))
            assertEquals(1, requested)
            assertFalse(DisabledControls.isDisabled("btn_stream_temporary"), "the other streams never waited for it")
        }
    }

    /** A change of stream deletes nothing and starts no decay: only `POST /v1/consent/revoke` does, and this page never sends it. */
    @Test
    fun leavingPartneredPromisesNothingThatTheChangeDoesNotDo() {
        data.value = record.copy(currentStream = "partnered")
        draw { scene ->
            assertTrue(TestAutomation.triggerClick("btn_stream_temporary"))
            scene.frames(3)
            val changes = text("stream_fact_2")
            assertTrue("Your partnership ends and your consent becomes Temporary." in changes, changes)
            assertTrue("isn't deleted by this" in changes, changes)
            val everything = FirstRunKit.registered.values.mapNotNull { it.text }
            for (promise in listOf("90 days", "severs", "fade")) assertEquals(emptyList(), everything.filter { promise in it }, promise)
        }
    }

    // csd-case: CSD-054 switch=refused
    @Test
    fun whatAChangeCameToStandsOnThePage() {
        outcome.value = ConsentWriteOutcome.Refused("PARTNERED requires at least one category")
        draw { scene ->
            assertEquals("The AI assistant refused, so your consent stays as it is.\nPARTNERED requires at least one category", text("txt_consent_write_refused"))
            assertTrue(drawn("card_consent_status"), "and the record it left alone is there")

            outcome.value = ConsentWriteOutcome.NotKnown
            data.value = ConsentScreenData(readFailure = ReadFailure.Failed("java.net.ConnectException"))
            scene.frames(3)
            assertEquals("No answer: it isn't known whether this was done.", text("txt_consent_write_failed"))
            assertFalse(drawn("txt_consent_write_refused"))
            assertEquals("error", text("state_consent_record"), "the record that was asked again did not answer either, and both are said")

            outcome.value = null
            scene.frames(3)
            assertFalse(drawn("txt_consent_write_failed"))
        }
    }

    @Test
    fun theAnswerToARequestIsSaidAndAnUnreadOneIsNotNone() {
        val sentences = mapOf(
            PartnershipAnswer.ACCEPTED to "Your partnership request was accepted.",
            PartnershipAnswer.DECLINED to "Your partnership request was declined.",
            PartnershipAnswer.NOT_ACCEPTED to "The owner didn't accept your request. Nothing has changed for you.",
            PartnershipAnswer.UNDECIDED to "Your partnership request ended without a decision. You can ask again.",
        )
        draw { scene ->
            assertFalse(drawn("txt_consent_partnership_answer"))
            for ((answer, sentence) in sentences) {
                data.value = record.copy(partnership = answer)
                scene.frames(3)
                assertEquals(sentence, text("txt_consent_partnership_answer"))
                assertFalse(drawn("txt_consent_pending"))
            }
            data.value = record.copy(
                partnershipUnread = ReadFailure.Failed("API error: HTTP 503"),
                impactUnread = ReadFailure.Failed("API error: HTTP 500"),
                auditUnread = ReadFailure.Refused("mobile.state_too_many_requests", null),
            )
            scene.frames(3)
            assertEquals("Couldn't read whether a partnership request of yours is waiting.", text("txt_consent_partnership_unread"))
            assertEquals("Couldn't read this", text("txt_consent_impact_unread"))
            assertTrue(drawn("txt_consent_audit_unread"))
            assertFalse(FirstRunKit.registered.values.any { "HTTP" in it.text.orEmpty() || "mobile." in it.text.orEmpty() })
        }
    }

    /** It promised "You will be notified", and nothing sends a notice: the answer is said on this page ([theAnswerToARequestIsSaidAndAnUnreadOneIsNotNone]). */
    @Test
    fun aWaitingRequestSaysWhereItsAnswerIsSeen() {
        data.value = record.copy(partnership = PartnershipAnswer.PENDING)
        val said = WordScene(900, 6000) { Page() }.use { it.frames(); it.words("txt_consent_pending") }
        assertEquals(listOf("Partnership Request Pending", "It hasn't been answered yet. Once it is accepted, this page shows you as partnered."), said)
    }

    /** Who else asked, and who answers, is nobody's to read here: being a partner is the person's own choice. */
    @Test
    fun theSectionSaysWhatAPartnershipCoversAndNamesNobodyWhoAsked() = draw {
        assertEquals("populated", text("state_consent_options"))
        assertEquals("interaction · preference · improvement", text("txt_consent_covers").substringAfterLast("\n"))
        assertTrue(drawn("partnership_unsigned"))
        assertEquals(emptyList(), FirstRunKit.registered.keys.filter { "queue" in it || "request" in it || "history" in it || "decide" in it })
        assertFalse(FirstRunKit.registered.values.any { "has to accept" in it.text.orEmpty() })
    }

    @Test
    fun aStreamIsDescribedByWhatTheAssistantSaidOfIt() {
        assertEquals(listOf("mobile.consent_learns_not", "mobile.consent_forgets"), streamFacts(temporary))
        assertEquals(listOf("mobile.consent_learns"), streamFacts(partnered))
        assertEquals(listOf("mobile.consent_learns", "mobile.consent_no_identity"), streamFacts(anonymous))
    }
}
