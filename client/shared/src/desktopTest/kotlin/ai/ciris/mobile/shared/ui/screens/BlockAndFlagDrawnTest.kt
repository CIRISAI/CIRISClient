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
import ai.ciris.mobile.shared.models.chat.SendChatMessageResult
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.components.BlockPersonHost
import ai.ciris.mobile.shared.ui.components.LocalBlockPerson
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.viewmodels.BlockPersonViewModel
import ai.ciris.mobile.shared.viewmodels.FlaggedItemsApi
import ai.ciris.mobile.shared.viewmodels.FlaggedItemsViewModel
import ai.ciris.mobile.shared.viewmodels.ClientBlockPerson
import ai.ciris.mobile.shared.viewmodels.Recorded079
import ai.ciris.mobile.shared.viewmodels.RecordedServer079
import ai.ciris.mobile.shared.viewmodels.UserChatViewModel
import ai.ciris.mobile.shared.viewmodels.foundBy
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A group where one person is blocked and another's message is flagged, on the real chat page (CSD-091, CSD-152, CSD-153). Rooms, messages and blocks are [Recorded079]. */
class BlockAndFlagDrawnTest {
    private val made = mutableListOf<ViewModel>()
    private var words = LocalizationHelper.getManager()
    private val servers = mutableListOf<RecordedServer079>()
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
        servers.asReversed().forEach { it.close() }
        LocalizationHelper.setManager(words)
        Dispatchers.resetMain()
    }

    /** A recorded message of Ann's, in somebody's words. */
    private fun message(id: String, key: String, body: String, mine: Boolean = false, replyTo: String? = null) =
        Recorded079.firstOf("messages-while-blocked", "messages", CegChatMessage.serializer()).copy(
            attestationId = id, author = key, attestingKeyId = key, authorPerson = null, body = body, mine = mine,
            assertedAt = "2026-12-24T10:00:0${id.last()}Z", replyTo = replyTo,
        )

    private class Chat(val messages: List<CegChatMessage>) : ChatApi {
        val calls = mutableListOf<String>()
        var hides: () -> Unit = {}
        override suspend fun find(nodeUrl: String, contactKeyId: String) = foundBy { open(nodeUrl, contactKeyId) }
        override suspend fun open(nodeUrl: String, contactKeyId: String) = ChatCommunity(communityId = Recorded079.GARDEN, memberKeyIds = listOf("me", contactKeyId))
        override suspend fun transcript(nodeUrl: String, communityId: String) =
            ChatTranscript(communityId = communityId, messages = messages, total = messages.size, ready = true)
        override suspend fun send(nodeUrl: String, communityId: String, body: String) = SendChatMessageResult(attestationId = "x", communityId = communityId)
        override suspend fun hide(nodeUrl: String, communityId: String, itemId: String) { calls += "hide $itemId"; hides() }
    }

    private var chatVm: UserChatViewModel? = null
    private fun page(chat: Chat, blocks: RecordedServer079?, flagged: FlaggedItemsViewModel? = null, held: Boolean = false, row: () -> CommunityRoom = { room }, last: String = "chat_msg_m3", use: (FirstRunKit.Scene) -> Unit) {
        val none = "http://127.0.0.1:1"
        val api = CIRISApiClient(none)
        val vm = UserChatViewModel(
            api, { none }, chat, edition = { NodeEdition.EDITION_2 }, driveAt = { ClientDrive(CIRISApiClient(it, "tok"), { NodeEdition.EDITION_2 }) { none } },
            roomRow = { _, _ -> row() }, contactNames = { mapOf(ANN to "Ann", Recorded079.BOB to "Bob") }, moderationServed = { held },
        ).also { made += it; chatVm = it }
        val block = blocks?.let { b -> BlockPersonViewModel(ClientBlockPerson(b.client) { b.url }, { true }).also { made += it } }
        flagged?.let { made += it }
        FirstRunKit.Scene(420, 1400, 1f) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalBlockPerson provides block) {
                    block?.let { BlockPersonHost(it) }
                    ChatScreen(viewModel = vm, contactKeyId = null, communityId = Recorded079.GARDEN, contactLabel = "Garden", memberCount = 3, flagged = flagged)
                }
            }
        }.use { s ->
            s.until("the chat is drawn") { last in drawn && (blocks == null || (ANN in block!!.blocked.value) == blocks.annIsRefused && (blocks.readsFail || block.unread.value.isEmpty())) }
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

    private val talk = listOf(message("m1", Recorded079.ANNS_KEY, "from Ann"), message("m2", Recorded079.BOBS_KEY, "answering", replyTo = "m1"), message("m3", Recorded079.MY_KEY, "mine", mine = true))

    @Test
    fun whatABlockedPersonWroteInAGroupStandsBehindALineAndEachMessageOpens() = hiddenBehindALine(hasList = true)

    /** Several in a row by the same person are one line, and Show shows them all. Somebody else's message, or a new day, begins anew. */
    @Test
    fun whatTheyWroteInARowIsOneLine() {
        val a = Recorded079.ANNS_KEY; val b = Recorded079.BOBS_KEY
        val many = listOf(message("m1", a, "one"), message("m2", a, "two"), message("m3", a, "three"), message("m4", b, "Bob's"), message("m5", a, "four"))
        page(Chat(many + message("m9", Recorded079.MY_KEY, "mine", mine = true)), RecordedServer079(annIsRefused = true).also { servers += it }, last = "chat_msg_m9") { s ->
            val lines = drawn.filterKeys { it.startsWith("txt_chat_blocked.") }.values.sortedBy { it.y }.map { it.text }
            assertEquals(listOf("3 messages from someone you blocked, hidden on this device.", "A message from someone you blocked, hidden on this device."), lines)
            s.press(drawn.entries.filter { it.key.startsWith("btn_chat_blocked_show.") }.minBy { it.value.y }.key)
            assertTrue(listOf("chat_msg_m1", "chat_msg_m2", "chat_msg_m3").all { it in drawn } && "chat_msg_m5" !in drawn, "${drawn.keys}")
        }
        assertEquals(mapOf(0 to 0..1, 1 to 0..1, 2 to 2..2, 4 to 4..4), hiddenRunsOf(listOf("a", "a", "a", null, "b"), { it == 2 }))
    }

    /** The same on a server without the list of the blocked, which says it of each person. */
    @Test
    fun whatABlockedPersonWroteIsHiddenOnAServerWithoutTheList() = hiddenBehindALine(hasList = false)

    private fun hiddenBehindALine(hasList: Boolean) = page(Chat(talk), RecordedServer079(annIsRefused = true, hasList = hasList).also { servers += it }) { s ->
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
        val blocks = RecordedServer079().also { servers += it }
        page(Chat(talk), blocks) { s ->
            s.press("btn_chat_more")
            assertFalse("btn_chat_block" in drawn, "no Block in a group's own menu")
            s.press("btn_chat_refresh")
            s.until("read again") { "chat_msg_m1" in drawn }
            s.press("card_menu_m1"); s.press("mi_chat_block_m1")
            s.until("the panel opens") { drawn["state_block_person_panel"]?.text == "idle" && "txt_block_person_together" in drawn }
            assertEquals("Block Ann?", drawn["txt_block_person_title"]?.text)
            assertTrue(drawn["txt_block_person_stops"]?.text.orEmpty().startsWith("What it stops:"))
            assertTrue(drawn["txt_block_person_not_stopped"]?.text.orEmpty().startsWith("What it doesn't stop:"))
            assertEquals("You are both in: Garden", drawn["txt_block_person_together"]?.text)
            assertEquals("They can see that you left the chat.", drawn["txt_block_person_seen"]?.text)
            assertTrue(blocks.calls.none { it.startsWith("PUT") }, "the panel explains; nothing is sent by opening it")
            s.press("btn_block_person_block")
            s.until("what came of it") { drawn["state_block_person_panel"]?.text == "populated" }
            assertEquals(1, blocks.calls.count { it == "PUT /v1/federation/peers/$ANN/trust" })
            assertEquals("Ann", drawn["txt_block_person_title"]?.text, "no question any more once it is answered")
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
        val unknown = room.copy(members = room.members.map { if (it.keyId == Recorded079.ANNS_KEY) it.copy(person = null, servedName = null) else it })
        var says: () -> CommunityRoom = { unknown }
        val hidden = { drawn.keys.any { it.startsWith("txt_chat_blocked.") } && "chat_msg_m1" !in drawn }
        page(Chat(talk), RecordedServer079(annIsRefused = true).also { servers += it }, row = { says() }) { s ->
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
                assertTrue(chatVm!!.roster.value is ai.ciris.mobile.shared.models.chat.RoomRosterRead.Known, "a quiet read that failed takes nobody off the page: ${chatVm!!.roster.value}")
                chatVm!!.refresh()
                s.until("read by hand") { !chatVm!!.loading.value && chatVm!!.roster.value !is ai.ciris.mobile.shared.models.chat.RoomRosterRead.Loading && "chat_msg_m3" in drawn }
                s.frames(6)
                assertTrue(hidden(), "a later answer without it takes nothing away: ${drawn.keys}")
            }
        }
        says = { unknown }
        page(Chat(talk), RecordedServer079().also { servers += it }, row = { says() }) { s -> s.frames(20); assertFalse("txt_chat_members_unknown" in drawn, "nobody is blocked: no line") }
        page(Chat(talk), RecordedServer079().also { servers += it; it.readsFail = true }) { s -> s.until("it can't tell, and says so") { "txt_chat_members_unknown" in drawn } }
    }

    // ── Everybody who is blocked ──

    /** Where a person looks for them: on Me, Privacy, before the pages about consent. */
    @Test
    fun thePageOfPrivacyBeginsWithWhoIsBlocked() {
        val server = RecordedServer079(annIsRefused = true).also { servers += it }
        val vm = BlockPersonViewModel(ClientBlockPerson(server.client) { server.url }, { true }).also { made += it }
        FirstRunKit.registered.clear()
        FirstRunKit.Scene(420, 1400, 1f) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalBlockPerson provides vm) {
                    ai.ciris.mobile.shared.ui.shell.DestinationPage(ai.ciris.mobile.shared.ShellDestination.ME, ai.ciris.mobile.shared.ShellEntry.ME_PRIVACY, hasAgent = false, onOpen = {}, blockedPeople = { ai.ciris.mobile.shared.ui.components.BlockedPeopleCard() })
                }
            }
        }.use { s ->
            s.until("the row") { "row_blocked_person.$ANN" in drawn && "nav_epistemic_manage_consent" in drawn }
            assertTrue(drawn["row_blocked_person.$ANN"]!!.y < drawn["nav_epistemic_manage_consent"]!!.y)
        }
    }

    private var blockVm: BlockPersonViewModel? = null
    private fun blockedCard(server: RecordedServer079, use: (FirstRunKit.Scene) -> Unit) {
        val vm = BlockPersonViewModel(ClientBlockPerson(server.client) { server.url }, { true }).also { made += it; blockVm = it }
        FirstRunKit.registered.clear()
        FirstRunKit.Scene(420, 1400, 1f) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalBlockPerson provides vm) {
                    BlockPersonHost(vm)
                    ai.ciris.mobile.shared.ui.components.BlockedPeopleCard()
                }
            }
        }.use(use)
    }

    @Test
    fun whoIsBlockedIsListedAndUnblockedThere() {
        val server = RecordedServer079(annIsRefused = true).also { servers += it }
        blockedCard(server) { s ->
            s.until("the list") { drawn["state_block_person_list"]?.text == "populated" }
            assertEquals("Someone you haven't named yet", drawn["row_blocked_person.$ANN"]?.text)
            assertEquals("This is for this device only. On your other devices, block them there too.", drawn["txt_blocked_people_elsewhere"]?.text)
            s.press("btn_blocked_person_unblock.$ANN")
            s.press("btn_block_person_unblock")
            s.until("what came of it") { drawn["state_block_person_panel"]?.text == "populated" }
            s.press("btn_block_person_close")
            s.until("and the list is empty") { drawn["state_block_person_list"]?.text == "empty" && "row_blocked_person.$ANN" !in drawn }
        }
    }

    /** A block that an old version kept without a time: the row stands as it is, in the server's order, and says nothing of a time. */
    @Test
    fun aBlockWithoutATimeIsDrawnWithoutOne() {
        val server = RecordedServer079(annIsRefused = true).also { servers += it }
        val ann = Recorded079["blocked-one"].getValue("blocked").jsonArray.single().jsonObject
        val bob = JsonObject(ann + mapOf("key_id" to JsonPrimitive(Recorded079.BOB), "display_name" to JsonPrimitive("Bob"), "since" to JsonNull))
        server.listSays = JsonObject(mapOf("blocked" to JsonArray(listOf(bob, ann)), "total" to JsonPrimitive(2)))
        blockedCard(server) { s ->
            s.until("both rows") { "row_blocked_person.$ANN" in drawn && "row_blocked_person.${Recorded079.BOB}" in drawn }
            assertEquals("Bob", drawn["row_blocked_person.${Recorded079.BOB}"]?.text)
            assertTrue("btn_blocked_person_unblock.${Recorded079.BOB}" in drawn)
            assertTrue(drawn["row_blocked_person.${Recorded079.BOB}"]!!.y < drawn["row_blocked_person.$ANN"]!!.y, "in the server's order")
            val rows = (blockVm!!.everybody.value as ai.ciris.mobile.shared.viewmodels.BlockedList.Loaded).people
            assertEquals(listOf(null, "2026-12-25T04:11:16.054Z"), rows.map { it.sinceWhen()?.toString() })
        }
    }

    /** A server without the list draws no list, and one that can't read it never says that nobody is blocked. */
    @Test
    fun noListAndAListThatFailedAreNotAnEmptyOne() {
        val older = RecordedServer079(annIsRefused = true, hasList = false).also { servers += it }
        blockedCard(older) { s ->
            s.until("it was asked") { older.calls.any { "self/blocked" in it } }
            s.frames(20)
            assertFalse("card_blocked_people" in drawn && drawn["state_block_person_list"]?.text != "loading")
        }
        val broken = RecordedServer079(annIsRefused = true).also { servers += it; it.readsFail = true }
        blockedCard(broken) { s ->
            s.until("it says that it failed") { drawn["state_block_person_list"]?.text == "error" }
            assertFalse("state_block_person_list__empty" in drawn)
        }
    }

    // ── A moderator's flag ──

    @Test
    fun aModeratorSeesWhatIsFlaggedAndTakesBackOnlyTheirOwnFlag() {
        val calls = mutableListOf<String>()
        val flagged = FlaggedItemsViewModel(object : FlaggedItemsApi {
            override suspend fun flags(communityId: String) = Recorded079.firstOf("flags", "items", FlaggedItem.serializer()).let { mine ->
                assertEquals(Recorded079.MY_KEY, mine.flags.single().flaggedBy)
                listOf(mine.copy(itemAttestationId = "m1"), mine.copy(itemAttestationId = "m2", flags = mine.flags.map { it.copy(flaggedBy = Recorded079.ANNS_KEY, byModerator = false, assertedAtMs = 1) }))
            }
            override suspend fun clear(communityId: String, itemId: String) { calls += "clear $itemId" }
        })
        page(Chat(talk), blocks = null, flagged = flagged, held = true) { s ->
            s.press("btn_chat_more"); s.press("btn_chat_flagged")
            s.until("the list opens") { drawn["state_flagged_items_list"]?.text == "populated" }
            assertTrue("You flagged this as potentially harmful." in drawn["txt_flagged_items_flag.m1_0"]?.text.orEmpty())
            val told = drawn["txt_flagged_items_flag.m2_0"]?.text.orEmpty()
            assertTrue("Ann flagged this as potentially harmful." in told && "holds nothing back" in told, told)
            assertFalse(drawn.values.any { Recorded079.ANNS_KEY in it.text.orEmpty() }, "a key is never drawn for a name")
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
        s.press("btn_chat_more")
        assertNull(drawn["btn_chat_flagged"])
        s.press("btn_chat_refresh")
        s.until("read again") { "chat_msg_m1" in drawn }
        s.press("card_menu_m1")
        assertFalse(drawn.keys.any { it.startsWith("mi_chat_flag_") })
    }

    // csd-case: CSD-091 hide=done
    // csd-case: CSD-091 hide=refused
    // csd-case: CSD-091 hide=failed
    @Test
    fun aChoiceToSeeItCanBeTakenBack() {
        val shown = message("m1", Recorded079.BOBS_KEY, "opened").copy(
            moderation = Recorded079.firstOf("messages-revealed", "messages", CegChatMessage.serializer()).moderation!!.copy(itemAttestationId = "m1"),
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
        val ANN = Recorded079.ANN
        val room = Recorded079.of("group", CommunityRoom.serializer())
    }
}
