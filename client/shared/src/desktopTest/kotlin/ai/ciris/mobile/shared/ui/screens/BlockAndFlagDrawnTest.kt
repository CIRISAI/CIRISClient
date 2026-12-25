package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatApi
import ai.ciris.mobile.shared.api.ClientDrive
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.ChatTranscript
import ai.ciris.mobile.shared.models.chat.FlaggedItem
import ai.ciris.mobile.shared.models.chat.ItemFlag
import ai.ciris.mobile.shared.models.chat.SendChatMessageResult
import ai.ciris.mobile.shared.models.federation.BlockAnswer
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.CommunityRoomMember
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerTrustAnswer
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.components.BlockPersonHost
import ai.ciris.mobile.shared.ui.components.LocalBlockPerson
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.viewmodels.BlockPersonApi
import ai.ciris.mobile.shared.viewmodels.BlockPersonViewModel
import ai.ciris.mobile.shared.viewmodels.FlaggedItemsApi
import ai.ciris.mobile.shared.viewmodels.FlaggedItemsViewModel
import ai.ciris.mobile.shared.viewmodels.UserChatViewModel
import ai.ciris.mobile.shared.viewmodels.foundBy
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A group where one person is blocked and another's message is flagged, on the real chat page (CSD-091, CSD-152, CSD-153). */
class BlockAndFlagDrawnTest {
    private val made = mutableListOf<ViewModel>()
    private var words = LocalizationHelper.getManager()
    private val drawn get() = FirstRunKit.registered

    @BeforeTest fun setUp() {
        Dispatchers.setMain(PageThread)
        words = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        FirstRunKit.arm()
    }

    @AfterTest fun tearDown() {
        FirstRunKit.disarm()
        stopViewModels(made)
        LocalizationHelper.setManager(words)
        Dispatchers.resetMain()
    }

    private fun message(id: String, key: String, body: String, mine: Boolean = false, replyTo: String? = null) = CegChatMessage(
        attestationId = id, communityId = "room-1", author = key, attestingKeyId = key, body = body, mine = mine, kind = "message",
        assertedAt = "2026-12-24T10:00:0${id.last()}Z", replyTo = replyTo,
    )

    private class Chat(val messages: List<CegChatMessage>) : ChatApi {
        val calls = mutableListOf<String>()
        var hides: () -> Unit = {}
        override suspend fun find(nodeUrl: String, contactKeyId: String) = foundBy { open(nodeUrl, contactKeyId) }
        override suspend fun open(nodeUrl: String, contactKeyId: String) = ChatCommunity(communityId = "room-1", memberKeyIds = listOf("me", contactKeyId))
        override suspend fun transcript(nodeUrl: String, communityId: String) =
            ChatTranscript(communityId = communityId, messages = messages, total = messages.size, ready = true)
        override suspend fun send(nodeUrl: String, communityId: String, body: String) = SendChatMessageResult(attestationId = "x", communityId = communityId)
        override suspend fun hide(nodeUrl: String, communityId: String, itemId: String) { calls += "hide $itemId"; hides() }
    }

    private class Blocks(var refused: Set<String>) : BlockPersonApi {
        val calls = mutableListOf<String>()
        private fun peer(key: String) = LocalPeerState(
            keyId = key, pubkeyEd25519Base64 = "AA==", canonical = false, trust = PeerTrustState.TRUSTED,
            firstSeen = Instant.fromEpochMilliseconds(0), refused = key in refused,
        )
        override suspend fun refuses(person: String) = person in refused
        override suspend fun rooms() = listOf(room)
        override suspend fun block(person: String): PeerTrustAnswer {
            calls += "block $person"; refused = refused + person
            return PeerTrustAnswer(peer(person), block = BlockAnswer(true, leftRooms = listOf("pair"), stillTogether = listOf("room-1")))
        }
        override suspend fun unblock(person: String): PeerTrustAnswer {
            calls += "unblock $person"; refused = refused - person
            return PeerTrustAnswer(peer(person), block = BlockAnswer(false))
        }
    }

    private var chatVm: UserChatViewModel? = null
    private fun page(chat: Chat, blocks: Blocks?, flagged: FlaggedItemsViewModel? = null, held: Boolean = false, row: () -> CommunityRoom = { room }, use: (FirstRunKit.Scene) -> Unit) {
        val none = "http://127.0.0.1:1"
        val api = CIRISApiClient(none)
        val vm = UserChatViewModel(
            api, { none }, chat, edition = { NodeEdition.EDITION_2 }, driveAt = { ClientDrive(CIRISApiClient(it, "tok"), { NodeEdition.EDITION_2 }) { none } },
            roomRow = { _, _ -> row() }, contactNames = { mapOf("urn:ann" to "Ann", "urn:bob" to "Bob") }, moderationServed = { held },
        ).also { made += it; chatVm = it }
        val block = blocks?.let { b -> BlockPersonViewModel(b, { true }).also { made += it } }
        flagged?.let { made += it }
        FirstRunKit.Scene(420, 1400, 1f) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalBlockPerson provides block) {
                    block?.let { BlockPersonHost(it) }
                    ChatScreen(viewModel = vm, contactKeyId = null, communityId = "room-1", contactLabel = "Garden", memberCount = 3, flagged = flagged)
                }
            }
        }.use { s ->
            s.until("the chat is drawn") { "chat_msg_m3" in drawn && (blocks == null || block!!.blocked.value == blocks.refused) }
            s.frames(6)
            use(s)
        }
    }

    private fun FirstRunKit.Scene.until(what: String, holds: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000L
        while (!holds()) {
            assertTrue(System.nanoTime() < end, "$what; drawn: ${drawn.mapValues { it.value.text }}")
            frames(1); Thread.sleep(5)
        }
    }

    private fun FirstRunKit.Scene.press(tag: String) { until("$tag takes no press") { TestAutomation.triggerClick(tag) }; frames(6) }

    private val talk = listOf(message("m1", "room-ann", "from Ann"), message("m2", "room-bob", "answering", replyTo = "m1"), message("m3", "room-me", "mine", mine = true))

    @Test
    fun whatABlockedPersonWroteInAGroupStandsBehindALineAndEachMessageOpens() = page(Chat(talk), Blocks(setOf("urn:ann"))) { s ->
        val key = drawn.keys.first { it.startsWith("txt_chat_blocked.") }.removePrefix("txt_chat_blocked.")
        assertEquals("A message from someone you blocked, hidden on this device.", drawn["txt_chat_blocked.$key"]?.text)
        assertFalse("chat_msg_m1" in drawn)
        assertTrue("chat_msg_m2" in drawn, "nobody else's message is hidden")
        assertFalse("from Ann" in drawn["txt_chat_reply_to.m2"]?.text.orEmpty(), "nor are their words quoted: ${drawn["txt_chat_reply_to.m2"]?.text}")
        s.press("btn_chat_blocked_show.$key")
        assertEquals("from Ann", drawn["chat_msg_m1"]?.text)
        s.press("btn_chat_blocked_show.$key")
        assertFalse("chat_msg_m1" in drawn)
    }

    @Test
    fun withoutTheWordNothingIsHiddenAndNobodyCanBeBlockedHere() = page(Chat(talk), blocks = null) { s ->
        assertEquals("from Ann", drawn["chat_msg_m1"]?.text)
        s.press("card_menu_m1")
        assertFalse("mi_chat_block_m1" in drawn)
    }

    /** From a message's menu to the panel, and from the panel's one button to what came of it. */
    @Test
    fun aPersonIsBlockedFromTheirMessageInTwoPresses() {
        val blocks = Blocks(emptySet())
        page(Chat(talk), blocks) { s ->
            assertFalse("btn_chat_block" in drawn || "btn_chat_more" in drawn, "no Block in the chat's own bar")
            s.press("card_menu_m1"); s.press("mi_chat_block_m1")
            s.until("the panel opens") { drawn["state_block_person_panel"]?.text == "idle" && "txt_block_person_together" in drawn }
            assertTrue(drawn["txt_block_person_stops"]?.text.orEmpty().startsWith("What it stops:"))
            assertTrue(drawn["txt_block_person_not_stopped"]?.text.orEmpty().startsWith("What it doesn't stop:"))
            assertEquals("You are both in: Garden", drawn["txt_block_person_together"]?.text)
            assertEquals("They can see that you left the chat.", drawn["txt_block_person_seen"]?.text)
            assertTrue(blocks.calls.isEmpty(), "the panel explains; nothing is sent by opening it")
            s.press("btn_block_person_block")
            s.until("what came of it") { drawn["state_block_person_panel"]?.text == "populated" }
            assertEquals(listOf("block urn:ann"), blocks.calls)
            assertEquals("You left the chat with them.", drawn["txt_block_person_left"]?.text)
            assertEquals("You are still both in: Garden. This device hides their messages there.", drawn["txt_block_person_together"]?.text)
            assertFalse("btn_block_person_block" in drawn)
            s.press("btn_block_person_close")
            s.until("their message goes behind the line") { drawn.keys.any { it.startsWith("txt_chat_blocked.") } && "chat_msg_m1" !in drawn }
        }
    }

    /** A member the device can't tell yet is "not known yet", never "not blocked": once it knows, what they wrote is hidden. */
    @Test
    fun aMemberKnownLaterIsHiddenThenAndNotForgottenAgain() {
        val unknown = room.copy(members = room.members.map { if (it.keyId == "room-ann") it.copy(person = null, servedName = null) else it })
        var says: () -> CommunityRoom = { unknown }
        val hidden = { drawn.keys.any { it.startsWith("txt_chat_blocked.") } && "chat_msg_m1" !in drawn }
        page(Chat(talk), Blocks(setOf("urn:ann")), row = { says() }) { s ->
            s.until("it says so") { "txt_chat_members_unknown" in drawn }
            assertEquals(
                "This device doesn't know yet who everyone here is. Messages from someone you blocked may show until it does.",
                drawn["txt_chat_members_unknown"]?.text,
            )
            assertEquals("from Ann", drawn["chat_msg_m1"]?.text)
            says = { room }
            repeat(ai.ciris.mobile.shared.viewmodels.ROOM_ROW_EVERY + 1) { val p = chatVm!!.poll(); s.until("read again") { p?.isActive != true } }
            s.until("their message is hidden, on the open page") { hidden() && "txt_chat_members_unknown" !in drawn }
            for (later in listOf<() -> CommunityRoom>({ unknown }, { throw ai.ciris.mobile.shared.api.NodeRefusal(null, null, 502) })) {
                says = later
                repeat(ai.ciris.mobile.shared.viewmodels.ROOM_ROW_EVERY + 1) { val p = chatVm!!.poll(); s.until("read again") { p?.isActive != true } }
                chatVm!!.refresh()
                s.until("read by hand") { !chatVm!!.loading.value && chatVm!!.roster.value !is ai.ciris.mobile.shared.models.chat.RoomRosterRead.Loading && "chat_msg_m3" in drawn }
                s.frames(6)
                assertTrue(hidden(), "a later answer without it takes nothing away: ${drawn.keys}")
            }
        }
        says = { unknown }
        page(Chat(talk), Blocks(emptySet()), row = { says() }) { s -> s.frames(20); assertFalse("txt_chat_members_unknown" in drawn, "nobody is blocked: no line") }
    }

    // ── A moderator's flag ──

    @Test
    fun aModeratorSeesWhatIsFlaggedAndTakesBackOnlyTheirOwnFlag() {
        val calls = mutableListOf<String>()
        val flagged = FlaggedItemsViewModel(object : FlaggedItemsApi {
            override suspend fun flags(communityId: String) = listOf(
                FlaggedItem("room-1", "m1", listOf(ItemFlag("f1", "infohazard", "room-me", byModerator = true, cleared = false, assertedAtMs = 2))),
                FlaggedItem("room-1", "m2", listOf(ItemFlag("f2", "infohazard", "room-ann", byModerator = false, cleared = false, assertedAtMs = 1))),
            )
            override suspend fun clear(communityId: String, itemId: String) { calls += "clear $itemId" }
        })
        page(Chat(talk), blocks = null, flagged = flagged, held = true) { s ->
            s.press("btn_chat_more"); s.press("btn_chat_flagged")
            s.until("the list opens") { drawn["state_flagged_items_list"]?.text == "populated" }
            assertTrue("You flagged this as potentially harmful." in drawn["txt_flagged_items_flag.m1_0"]?.text.orEmpty())
            val told = drawn["txt_flagged_items_flag.m2_0"]?.text.orEmpty()
            assertTrue("Ann flagged this as potentially harmful." in told && "holds nothing back" in told, told)
            assertFalse(drawn.values.any { "room-ann" in it.text.orEmpty() }, "a key is never drawn for a name")
            assertTrue("btn_flagged_items_clear.m1" in drawn)
            assertFalse("btn_flagged_items_clear.m2" in drawn)
            s.press("btn_flagged_items_clear.m1")
            s.until("it is sent") { calls == listOf("clear m1") }
        }
    }

    @Test
    fun withoutItsWordThereIsNoFlagAndNoList() = page(Chat(talk), blocks = null, flagged = FlaggedItemsViewModel(object : FlaggedItemsApi {
        override suspend fun flags(communityId: String) = emptyList<FlaggedItem>()
        override suspend fun clear(communityId: String, itemId: String) = Unit
    }), held = false) { s ->
        assertNull(drawn["btn_chat_more"])
        s.press("card_menu_m1")
        assertFalse(drawn.keys.any { it.startsWith("mi_chat_flag_") })
    }

    // csd-case: CSD-091 hide=done
    // csd-case: CSD-091 hide=refused
    // csd-case: CSD-091 hide=failed
    @Test
    fun aChoiceToSeeItCanBeTakenBack() {
        val shown = message("m1", "room-bob", "opened").copy(
            moderation = ai.ciris.mobile.shared.models.chat.RoomModeration(flag = "infohazard", itemAttestationId = "m1", revealed = true, classes = listOf("infohazard"), mayReveal = false),
        )
        val chat = Chat(listOf(shown) + talk.drop(1))
        page(chat, blocks = null, held = true) { s ->
            s.press("btn_chat_hide_again.m1")
            s.until("it is sent") { chat.calls == listOf("hide m1") }
        }
        for (no in listOf(409 to "moderation.nothing_to_hide", 502 to null)) {
            chat.hides = { throw ai.ciris.mobile.shared.api.NodeRefusal(no.second, null, no.first) }
            page(chat, blocks = null, held = true) { s ->
                assertFalse("chat_refusal" in drawn)
                s.press("btn_chat_hide_again.m1")
                s.until("what came of it is said") { "chat_refusal" in drawn }
            }
        }
        page(chat, blocks = null, held = false) { assertFalse("btn_chat_hide_again.m1" in drawn) }
    }

    private companion object {
        val room = CommunityRoom(
            communityId = "room-1", name = "Garden", memberCount = 3, myKeyId = "room-me", dutyHolders = mapOf("moderate" to listOf("room-me")),
            isPrivate = true,
            members = listOf(
                CommunityRoomMember("room-me", person = "urn:me", isMe = true),
                CommunityRoomMember("room-ann", person = "urn:ann", servedName = "Ann"),
                CommunityRoomMember("room-bob", person = "urn:bob", servedName = "Bob"),
            ),
        )
    }
}
