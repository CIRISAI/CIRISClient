package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.api.ContactRequestsApi
import ai.ciris.mobile.shared.models.chat.RoomModeration
import ai.ciris.mobile.shared.models.federation.ContactRequest
import ai.ciris.mobile.shared.models.federation.ContactRequestIgnoreAnswer
import ai.ciris.mobile.shared.models.federation.ContactRequestList
import ai.ciris.mobile.shared.models.federation.InboxInvite
import ai.ciris.mobile.shared.platform.DebugLogBuffer
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.screens.ContactRequestsSection
import ai.ciris.mobile.shared.ui.screens.RevealConfirm
import ai.ciris.mobile.shared.viewmodels.ContactRequestsViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The sheets that had a branch with two facts, drawn; and a confirm given the wrong number, which is shown all the same. */
class ConfirmSheetDrawnTest {
    private val drawn = mutableMapOf<String, String?>()
    private val made = mutableListOf<ViewModel>()

    @BeforeTest
    fun arm() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        DebugLogBuffer.clear()
        TestAutomation.configure(
            onRegister = { tag, _, _, _, _, text -> drawn[tag] = text },
            onUnregister = { drawn.remove(it) },
            onSetScreen = {},
            onClear = { drawn.clear() },
            isEnabled = { true },
        )
    }

    @AfterTest
    fun disarm() {
        TestAutomation.configure(onRegister = { _, _, _, _, _, _ -> }, onUnregister = {}, onSetScreen = {}, onClear = {}, isEnabled = { false })
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    private fun draw(content: @Composable () -> Unit): Map<String, String?> {
        drawn.clear()
        ImageComposeScene(1080, 1920, Density(3f), content = content).use { scene ->
            repeat(10) { scene.render(it * 100_000_000L) }
            return drawn.toMap()
        }
    }

    private fun facts(on: Map<String, String?>, prefix: String) = on.keys.filter { Regex("^${prefix}_fact_\\d+$").matches(it) }.sorted()

    @Test
    fun aConfirmGivenTheWrongNumberIsShownWithBothButtonsAndLogged() {
        for (n in listOf(0, 1, 2, 4)) {
            val on = draw { ConfirmSheet("Sure of what?", List(n) { ConfirmFact("What", "$it") }, "Go", {}, {}, tagPrefix = "wrong$n") }
            assertTrue("sheet_wrong$n" in on && "btn_wrong${n}_confirm" in on && "btn_wrong${n}_cancel" in on, "$n facts: ${on.keys}")
            assertEquals(n, facts(on, "wrong$n").size)
            assertTrue(DebugLogBuffer.entries.value.any { "[wrong$n]" in it.message && "got $n" in it.message }, "$n facts: not logged")
        }
    }

    @Test
    fun answeringAnInvitationNobodyProvedNamesThreeFactsEitherWay() {
        val inv = InboxInvite(proposalId = "p", isPairRoom = true, inviterProven = null, claimsToBe = "nobody-known")
        val vm = ContactRequestsViewModel(object : ContactRequestsApi {
            override suspend fun list(nodeUrl: String) = ContactRequestList()
            override suspend fun accept(nodeUrl: String, request: ContactRequest) = throw UnsupportedOperationException()
            override suspend fun ignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer = throw UnsupportedOperationException()
            override suspend fun unignore(nodeUrl: String, grantAttestationId: String): ContactRequestIgnoreAnswer = throw UnsupportedOperationException()
            override suspend fun unproven(nodeUrl: String) = listOf(inv)
        }, { "http://node.invalid" }).also { made += it }
        for ((accept, prefix) in listOf(true to "contacts_unproven_accept", false to "contacts_unproven_decline")) {
            vm.requestUnproven(inv, accept)
            val on = draw { ContactRequestsSection(vm) }
            assertTrue("btn_${prefix}_confirm" in on, "accept=$accept draws no confirm: ${on.keys}")
            assertEquals(listOf("${prefix}_fact_1", "${prefix}_fact_2", "${prefix}_fact_3"), facts(on, prefix))
            // No name is known for whom it says it is from: it reads as nobody's, never as a contact with no name.
            assertEquals("mobile.contact_requests_title_someone", on["sheet_$prefix"])
        }
    }

    @Test
    fun seeingAHeldItemNamesThreeFactsWhateverItsClass() {
        for (m in listOf(
            RoomModeration(flag = "reported", withheld = true),
            RoomModeration(flag = "a_class_with_no_word", withheld = true, heldReason = "flag"),
            RoomModeration(flag = "reported", withheld = true, heldReason = "gated", classes = listOf("reported", "a_class_with_no_word")),
        )) {
            val on = draw { RevealConfirm(m, {}, {}) }
            assertEquals(3, facts(on, "moderation_reveal").size, "$m: ${on.keys}")
            assertTrue(on.values.none { "a_class_with_no_word" in it.orEmpty() }, "a class is never named by its id")
        }
    }
}
