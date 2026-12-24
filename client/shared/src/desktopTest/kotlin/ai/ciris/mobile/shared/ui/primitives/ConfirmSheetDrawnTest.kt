package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ConsentWithdrawApi
import ai.ciris.mobile.shared.api.ContactRequestsApi
import ai.ciris.mobile.shared.api.ContactsApi
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.chat.RoomModeration
import ai.ciris.mobile.shared.models.drive.NoteListing
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.ContactListResponse
import ai.ciris.mobile.shared.models.federation.ContactRequest
import ai.ciris.mobile.shared.models.federation.ContactRequestIgnoreAnswer
import ai.ciris.mobile.shared.models.federation.ContactRequestList
import ai.ciris.mobile.shared.models.federation.FederationPeerListResponse
import ai.ciris.mobile.shared.models.federation.InboxInvite
import ai.ciris.mobile.shared.models.federation.RemoveContactResponse
import ai.ciris.mobile.shared.platform.DebugLogBuffer
import ai.ciris.mobile.shared.platform.QrCameraAccess
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.screens.ChatsScreen
import ai.ciris.mobile.shared.ui.screens.ContactRequestsSection
import ai.ciris.mobile.shared.ui.screens.ContactsScreen
import ai.ciris.mobile.shared.ui.screens.PeopleDestination
import ai.ciris.mobile.shared.ui.screens.RevealConfirm
import ai.ciris.mobile.shared.viewmodels.ChatsApi
import ai.ciris.mobile.shared.viewmodels.ChatsViewModel
import ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel
import ai.ciris.mobile.shared.viewmodels.ContactRequestsViewModel
import ai.ciris.mobile.shared.viewmodels.ContactsViewModel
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
            repeat(10) { scene.render(it * 100_000_000L).close() }   // a frame's pixels are native memory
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
            assertTrue(DebugLogBuffer.entries.value.any { "got $n: sheet_wrong$n" in it.message }, "$n facts: not logged")
            assertTrue(DebugLogBuffer.entries.value.none { "Sure of what?" in it.message }, "a question can name a person, so it stays out of the log")
        }
    }

    /** A screen that stays up while its buttons are pressed. */
    private fun walk(content: @Composable () -> Unit, width: Int = 1080, height: Int = 2400, steps: (press: (String) -> Unit) -> Unit) {
        drawn.clear()
        ImageComposeScene(width, height, Density(3f), content = content).use { scene ->
            var at = 0L
            fun frames() = repeat(10) { scene.render(at).close(); at += 100_000_000L }
            frames()
            steps { tag ->
                assertTrue(TestAutomation.triggerClick(tag), "$tag is not there to press: ${drawn.keys}")
                frames()
            }
        }
    }

    /** Remove threw on every node but edition 1, since client 0.6.0: the sheet had two facts there. */
    @Test
    fun removeOnAContactGoesThroughItsConfirmToTheCallOnEveryEdition() {
        for ((edition, ends) in NodeEdition.entries.map { it to false } + (NodeEdition.EDITION_2 to true)) {
            val removed = mutableListOf<String>()
            val vm = ContactsViewModel(
                CIRISApiClient(baseUrl = "http://node.invalid:4243"), { "http://node.invalid:4243" },
                api = object : ContactsApi {
                    override suspend fun listContacts(nodeUrl: String) = ContactListResponse(contacts = listOf(Contact(keyId = "k-ann", aliasOverride = "Ann")), total = 1)
                    override suspend fun listPeers() = FederationPeerListResponse()
                    override suspend fun addContact(nodeUrl: String, keyId: String) = throw UnsupportedOperationException()
                    override suspend fun contactCode(nodeUrl: String, nodes: String?) = throw UnsupportedOperationException()
                    override suspend fun announceThisDevice(nodeUrl: String) = throw UnsupportedOperationException()
                },
                withdraw = object : ConsentWithdrawApi {
                    override suspend fun removeContact(nodeUrl: String, keyId: String): RemoveContactResponse { removed += keyId; return RemoveContactResponse(keyId = keyId) }
                    override suspend fun revokeGrant(nodeUrl: String, attestationId: String, token: String?) = throw UnsupportedOperationException()
                },
                edition = { edition },
                removalEndsContact = { ends },
            ).also { made += it }
            walk({ ContactsScreen(vm, onBack = {}) }) { press ->
                press("btn_receipt_k-ann")
                press("btn_receipt_act_remove_k-ann")
                assertEquals(3, facts(drawn, "contacts_remove").size, "$edition: ${drawn.keys}")
                // What it says before the act is what this node does: only one that ends the contact says so.
                assertEquals(ends, drawn.values.any { "mobile.contacts_remove_ends_value" in it.orEmpty() }, "$edition ends=$ends: $drawn")
                assertEquals(!ends && edition != NodeEdition.EDITION_1, drawn.values.any { "mobile.contacts_remove_fact_local_value" in it.orEmpty() })
                assertTrue(removed.isEmpty(), "$edition: nothing goes before the confirm")
                press("btn_contacts_remove_confirm")
            }
            assertEquals(listOf("k-ann"), removed, "$edition")
        }
    }

    /** On 320 x 640 with four groups "Add contact" changed nothing on screen: its card opened below the fold. */
    @Test
    fun addContactBringsItsCardIntoViewUnderFourGroups() {
        val vm = ContactsViewModel(
            CIRISApiClient(baseUrl = "http://node.invalid:4243"), { "http://node.invalid:4243" },
            readContacts = { ContactListResponse(contacts = List(8) { Contact(keyId = "k-$it", aliasOverride = "Person $it") }, total = 8) },
            readRooms = { List(4) { CommunityRoom(communityId = "g-$it", name = "Group $it", memberCount = 3) } },
            readNotesRooms = { emptyList() },
        ).also { made += it }
        val people = PeopleDestination(camera = QrCameraAccess.Granted, onOpenGroup = {})
        walk({ ContactsScreen(vm, onBack = {}, destination = people) }, width = 960, height = 1920) { press ->
            assertTrue("input_contacts_add_key" !in drawn, "closed until it is pressed")
            press("btn_contacts_add_open")
            assertTrue("input_contacts_add_key" in drawn && "btn_contacts_add_submit" in drawn, "the card is not on screen: ${drawn.keys}")
        }
    }

    @Test
    fun removingAnUnfinishedChatAsksFirst() {
        val left = mutableListOf<String>()
        val vm = ChatsViewModel(object : ChatsApi {
            override suspend fun rooms() = listOf(CommunityRoom(communityId = "chat:room:v1:left", name = "chat", memberCount = 1, isPairRoom = true, unfinishedChat = true))
            override suspend fun notes() = NoteListing(room = "")
            override suspend fun agentHistory() = Unit
            override suspend fun contacts() = emptyList<Contact>()
            override suspend fun find(keyId: String) = ai.ciris.mobile.shared.api.FoundChat(ai.ciris.mobile.shared.api.ChatWithPerson.NONE)
            override suspend fun startChat(keyId: String) = throw UnsupportedOperationException()
            override suspend fun leave(communityId: String) { left += communityId }
        }, hasAgent = { false }).also { made += it }
        val founding = CommunitiesViewModel(CIRISApiClient(baseUrl = "http://node.invalid:4243"), "community") { "http://node.invalid:4243" }.also { made += it }
        walk({ ChatsScreen(vm, founding, hasAgent = false, onOpenPairChat = { _, _ -> }, onOpenRoom = {}, onOpenNotes = {}, onOpenAgent = {}, onStarted = { _, _ -> }) }) { press ->
            val remove = drawn.keys.single { it.startsWith("btn_community_chats_unfinished_remove.") }
            press(remove)
            assertEquals(3, facts(drawn, "community_chats_leave_unfinished").size)
            assertTrue(left.isEmpty(), "one press sends nothing")
            press("btn_community_chats_leave_unfinished_cancel")
            assertTrue(left.isEmpty())
            press(remove)
            press("btn_community_chats_leave_unfinished_confirm")
        }
        assertEquals(listOf("chat:room:v1:left"), left)
    }

    /** On real nodes both sentences stood there: the row for the notes kept the check for an empty list from working. */
    @Test
    fun whileTheChatsAreStillComingItNeverSaysThereAreNone() {
        for (coming in listOf(ai.ciris.mobile.shared.api.CatchingUp(reachable = true), ai.ciris.mobile.shared.api.CatchingUp(reachable = false), null)) {
            val vm = ChatsViewModel(object : ChatsApi {
                override val catchingUp = coming
                override suspend fun rooms() = emptyList<CommunityRoom>()
                override suspend fun notes() = NoteListing(room = "")
                override suspend fun agentHistory() = Unit
                override suspend fun contacts() = emptyList<Contact>()
                override suspend fun find(keyId: String) = ai.ciris.mobile.shared.api.FoundChat(ai.ciris.mobile.shared.api.ChatWithPerson.NONE)
                override suspend fun startChat(keyId: String) = throw UnsupportedOperationException()
            }, hasAgent = { false }).also { made += it }
            val founding = CommunitiesViewModel(CIRISApiClient(baseUrl = "http://node.invalid:4243"), "community") { "http://node.invalid:4243" }.also { made += it }
            val on = draw { ChatsScreen(vm, founding, hasAgent = false, onOpenPairChat = { _, _ -> }, onOpenRoom = {}, onOpenNotes = {}, onOpenAgent = {}, onStarted = { _, _ -> }) }
            // A list speaks of the chats, never of "this person": there is none here.
            assertEquals(coming?.let { if (it.reachable == false) "mobile.chats_getting_silent" else "mobile.chats_getting" }, on["txt_community_chats_catching_up"], "${on.keys}")
            assertEquals(coming == null, "txt_community_chats_list_empty" in on, "coming=$coming: ${on.keys}")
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
