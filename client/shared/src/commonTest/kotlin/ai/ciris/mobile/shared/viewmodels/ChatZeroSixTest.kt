package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatApi
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.ChatMessageHistory
import ai.ciris.mobile.shared.models.chat.ChatTranscript
import ai.ciris.mobile.shared.models.chat.PairRoster
import ai.ciris.mobile.shared.models.chat.answeredWords
import ai.ciris.mobile.shared.models.chat.WithdrawEffect
import ai.ciris.mobile.shared.models.chat.pairRoster
import ai.ciris.mobile.shared.models.chat.unopenedText
import ai.ciris.mobile.shared.ui.components.AttHistory
import ai.ciris.mobile.shared.ui.screens.ModerationLabels
import ai.ciris.mobile.shared.ui.screens.chatModerationOps
import ai.ciris.mobile.shared.ui.screens.chatReasonOps
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class ZeroSixChat(
    var effect: WithdrawEffect? = null,
    var reviseFails: Boolean = false,
    var sendThrows: Exception? = null,
) : ChatApi {
    var transcriptReads = 0
    val historyCalls = mutableListOf<String>()
    val reviseCalls = mutableListOf<List<String?>>()
    val itemCalls = mutableListOf<String>()

    override suspend fun find(nodeUrl: String, contactKeyId: String) = foundBy { open(nodeUrl, contactKeyId) }
    override suspend fun open(nodeUrl: String, contactKeyId: String) =
        ChatCommunity(communityId = "room-1", memberKeyIds = listOf("me", contactKeyId))

    override suspend fun transcript(nodeUrl: String, communityId: String) =
        also { transcriptReads++ }.let { ChatTranscript(communityId = communityId, messages = listOf(MINE), total = 1, ready = true, withdrawEffect = effect) }

    override suspend fun send(nodeUrl: String, communityId: String, body: String): ai.ciris.mobile.shared.models.chat.SendChatMessageResult {
        throw sendThrows ?: UnsupportedOperationException()
    }

    override suspend fun history(nodeUrl: String, communityId: String, attestationId: String): ChatMessageHistory? {
        historyCalls += attestationId
        return null
    }

    override suspend fun moderateItem(nodeUrl: String, communityId: String, itemId: String, contentClass: String?) {
        itemCalls += "moderate:$itemId"
    }

    override suspend fun revise(
        nodeUrl: String, communityId: String, attestationId: String, op: String, body: String?, reason: String?,
    ): String {
        reviseCalls += listOf(attestationId, op, body, reason)
        if (reviseFails) throw RuntimeException("timeout")
        return "att-rev"
    }

    companion object {
        val MINE = CegChatMessage(
            attestationId = "att-1", body = "hello", communityId = "room-1", mine = true,
            viewerOps = listOf("supersede", "withdraw", "recant"),
        )
    }
}

class ChatZeroSixTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private fun vm(chat: ZeroSixChat, edition: NodeEdition) =
        UserChatViewModel(CIRISApiClient(baseUrl = "http://agent.invalid"), { "http://node.invalid" }, chat, { edition })
            .also { made += it; it.enter("room-1", "peer") }

    /** A chat with a contact: [names] is what this device calls people now. Counts the reads of the room's own row. */
    private class Named(var names: Map<String, String> = emptyMap(), var rows: Int = 0)
    private fun named(at: Named) = UserChatViewModel(
        CIRISApiClient(baseUrl = "http://agent.invalid"), { "http://node.invalid" }, ZeroSixChat(), { NodeEdition.EDITION_2 },
        roomRow = { _, id -> at.rows++; ai.ciris.mobile.shared.models.federation.CommunityRoom(communityId = id, memberCount = 2, isPairRoom = true, chatWith = "peer") },
        contactNames = { at.names }, driveAt = { node -> PagedDrive(node) }, // no network: a repeat waits for the files too
    ).also { made += it; it.enter("room-1", "peer") }
    private fun UserChatViewModel.calls(): String? = (roster.value as? ai.ciris.mobile.shared.models.chat.RoomRosterRead.Known)?.aliases?.get("peer")

    /** On a device just added the chat is there before the other person's name: the open chat takes the name on when it comes. */
    @Test
    fun anOpenChatWithSomebodyUnnamedTakesOnTheNameThatComesLater() {
        val at = Named()
        val vm = named(at)
        assertNull(vm.calls())
        repeat(UNNAMED_ROW_EVERY) { vm.poll() }
        assertNull(vm.calls(), "no name yet")
        at.names = mapOf("peer" to "Cleo")
        repeat(UNNAMED_ROW_EVERY) { vm.poll() }
        assertEquals("Cleo", vm.calls())
        val read = at.rows
        repeat(3 * ROOM_ROW_EVERY) { vm.poll() }
        assertEquals(read, at.rows, "somebody with a name isn't asked for again")
    }

    /** Somebody who never sets a name costs no more than any open room. */
    @Test
    fun aNameThatNeverComesIsAskedForMoreSeldomAfterTwoMinutes() {
        val at = Named()
        val vm = named(at)
        repeat(UNNAMED_SOON_POLLS) { vm.poll() }
        val soon = at.rows
        repeat(UNNAMED_SOON_POLLS) { vm.poll() }
        assertEquals(UNNAMED_SOON_POLLS / ROOM_ROW_EVERY, at.rows - soon)
    }

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun onEdition2HistoryIsTheRowsOwnRecordAndTheNodeIsNotAsked() {
        val chat = ZeroSixChat()
        val vm = vm(chat, NodeEdition.EDITION_2)
        vm.openHistory(ZeroSixChat.MINE)
        assertTrue(chat.historyCalls.isEmpty(), "0.6 retired the route: a GET is answered 405")
        assertFalse(assertIs<AttHistory.Loaded>(vm.history.value).complete)
    }

    @Test
    fun onEdition1HistoryStillAsksTheNode() {
        val chat = ZeroSixChat()
        val vm = vm(chat, NodeEdition.EDITION_1)
        vm.openHistory(ZeroSixChat.MINE)
        assertEquals(listOf("att-1"), chat.historyCalls)
    }

    @Test
    fun edition2SendsNoReasonAndEdition1SendsTheChosenOne() {
        val two = ZeroSixChat()
        vm(two, NodeEdition.EDITION_2).revise(ZeroSixChat.MINE, "withdraw", "privacy")
        assertEquals(listOf(listOf<String?>("att-1", "withdraw", null, null)), two.reviseCalls)
        val one = ZeroSixChat()
        vm(one, NodeEdition.EDITION_1).revise(ZeroSixChat.MINE, "withdraw", "privacy")
        assertEquals(listOf(listOf<String?>("att-1", "withdraw", null, "privacy")), one.reviseCalls)
    }

    @Test
    fun theSentenceAfterAWithdrawFollowsTheTranscriptsWithdrawEffect() {
        fun noteFor(effect: WithdrawEffect?): String? {
            val vm = vm(ZeroSixChat(effect = effect), NodeEdition.EDITION_2)
            vm.revise(ZeroSixChat.MINE, "withdraw")
            return vm.reviseNote.value
        }
        assertEquals("mobile.chat_withdraw_effect_body_kept", noteFor(null), "absent is read as body_kept")
        assertEquals("mobile.chat_withdraw_effect_body_kept", noteFor(WithdrawEffect("body_kept", "bytes_cut_at_author")))
        assertEquals("mobile.chat_withdraw_effect_words_removed", noteFor(WithdrawEffect("words_removed_except_signer", "bytes_removed_except_signer")))
        assertEquals("mobile.chat_withdraw_effect_unknown", noteFor(WithdrawEffect("something_new", null)), "unknown takes the cautious wording")
    }

    @Test
    fun aWithdrawWithNoAnswerIsNotKnownNeitherFailedNorRefused() {
        val vm = vm(ZeroSixChat(reviseFails = true), NodeEdition.EDITION_2)
        vm.revise(ZeroSixChat.MINE, "withdraw")
        assertEquals("mobile.chat_revise_unknown", vm.reviseNote.value)
        assertNull(vm.refusalReasonId.value)
        assertNull(vm.refusalDetail.value, "no 'failed' text for a write nobody answered")
    }

    @Test
    fun edition2DrawsNoModerationItemAndSendsNothing() {
        val chat = ZeroSixChat()
        val vm = vm(chat, NodeEdition.EDITION_2)
        val labels = ModerationLabels(
            moderate = "Moderate", flagReported = "Reported", flagInfohazard = "Harmful", clearFlag = "Clear",
            report = "Report", onlyModerator = "Only a moderator", reportUnavailable = "No route",
            notOnThisNode = "This device doesn't offer this yet.",
        )
        val theirs = ZeroSixChat.MINE.copy(attestationId = "att-9", mine = false, author = "them")
        val ops = chatModerationOps(theirs, isModerator = true, onModerate = { _, _ -> }, labels = labels, onFlag = { _, _ -> }, edition2 = true)
        assertTrue(ops.isEmpty(), "the item routes are not mounted on 0.6, so no control for them is drawn")
        vm.flagItem("att-9", "reported")
        vm.clearFlag("att-9")
        assertTrue(chat.itemCalls.isEmpty(), "the routes are not mounted on 0.6; nothing is called")
    }

    @Test
    fun theReasonCodeLivesInTheMenuOnEdition1AndIsAbsentOnEdition2() {
        val labels = mapOf("sent_in_error" to "x", "privacy" to "y", "outdated" to "z", "incorrect" to "w", "unspecified" to "n")
        val picked = mutableListOf<Pair<String, String>>()
        val one = chatReasonOps(ZeroSixChat.MINE, false, labels, labels) { op, r -> picked += op to r }
        assertEquals(
            listOf("mi_chat_withdraw_sent_in_error_att-1", "mi_chat_withdraw_privacy_att-1", "mi_chat_withdraw_outdated_att-1", "mi_chat_recant_incorrect_att-1"),
            one.map { it.tag },
        )
        one[1].onClick()
        assertEquals(listOf("withdraw" to "privacy"), picked, "one tap sends; no sheet in between")
        assertTrue(chatReasonOps(ZeroSixChat.MINE, true, labels, labels) { _, _ -> }.isEmpty())
        assertTrue(chatReasonOps(ZeroSixChat.MINE.copy(viewerOps = emptyList()), false, labels, labels) { _, _ -> }.isEmpty())
    }

    @Test
    fun each06UnopenedTokenHasItsOwnSentence() {
        listOf("no_body", "malformed_body", "key_not_held", "open_failed").forEach { token ->
            val row = CegChatMessage(attestationId = "a", unopenedReason = token)
            assertEquals("mobile.chat_unopened_$token", unopenedText(row)?.key)
        }
    }

    @Test
    fun aRowWithAFileIsReadAndIsNotDropped() {
        val row = json.decodeFromString(
            CegChatMessage.serializer(),
            """{"attestation_id":"a","body":"","dimension":"chat:message:v1","status":"live",
               "reply_to":"${"b".repeat(64)}","file":{"name":"cat.png","mime":"image/png","size":2048,"sha256":"ab"}}""",
        )
        assertEquals("cat.png", row.file?.name)
        assertEquals(2048L, row.file?.size)
        assertEquals("b".repeat(64), row.replyTo)
        assertFalse(row.isWordless, "a live row with a file is drawn")
        assertTrue(row.copy(file = null).isWordless, "a reaction (no words, no file) is still left out")
    }

    /** F7: `author` stays the room key (who); `author_person` is the fed-ID, for the name only. */
    @Test
    fun aRowNamesItsSpeakerByTheFedIdButKeysThemByTheRoomKey() {
        val row = json.decodeFromString(
            CegChatMessage.serializer(),
            """{"attestation_id":"a","body":"hi","status":"live","author":"alice-room","author_person":"alice-fed"}""",
        )
        assertEquals("alice-room", row.speakerKeyId)
        assertEquals("alice-fed", row.nameKeyId)
        val unknown = json.decodeFromString(
            CegChatMessage.serializer(),
            """{"attestation_id":"b","body":"hi","status":"live","author":"alice-room"}""",
        )
        assertEquals("alice-room", unknown.nameKeyId, "absent: named by the room key's short form, as before")
    }

    @Test
    fun theTranscriptAndTheOpenAnswerCarryWhatZeroSixAdds() {
        val t = json.decodeFromString(
            ChatTranscript.serializer(),
            """{"community_id":"c","messages":[],"withdraw_effect":{"message":"words_removed_except_signer","file":"bytes_removed_except_signer"}}""",
        )
        assertEquals("words_removed_except_signer", t.withdrawEffect?.message)
        val c = json.decodeFromString(ChatCommunity.serializer(), """{"community_id":"c","already_member":true}""")
        assertTrue(c.alreadyMember)
        assertFalse(json.decodeFromString(ChatCommunity.serializer(), """{"community_id":"c"}""").alreadyMember)
    }

    private fun said(key: String, mine: Boolean = false) =
        CegChatMessage(attestationId = "m-$key", author = key, attestingKeyId = "node", body = "hi", mine = mine)

    @Test
    fun aZeroSixPairRosterIsNotKnownAndIsNeverDrawnAsTwo() {
        // 0.6 answers an open pair with this person's room key alone.
        assertEquals(PairRoster.Unknown, pairRoster(listOf("mine"), listOf(said("me", true), said("them")), edition2 = true))
        assertEquals(PairRoster.Unknown, pairRoster(emptyList(), emptyList(), edition2 = false), "no answer yet is not two")
    }

    @Test
    fun aOneMemberPairOn05IsDrawnAsOneNotTwo() {
        assertEquals(PairRoster.Count(1), pairRoster(listOf("me"), emptyList(), edition2 = false))
        assertEquals(PairRoster.Count(2), pairRoster(listOf("me", "them"), emptyList(), edition2 = false))
    }

    /** One person has another key in each room, and their one chat can hold the messages of several rooms (`chat:one-per-person`). */
    @Test
    fun onePersonsMessagesFromTwoRoomsAreOnePerson() {
        val one = listOf(said("me", true), said("ann-in-room-1").copy(authorPerson = "ann"), said("ann-in-room-2").copy(authorPerson = "ann"))
        assertEquals(PairRoster.Unknown, pairRoster(listOf("mine"), one, edition2 = true), "not three people")
        val two = one + said("bo-in-room-2").copy(authorPerson = "bo")
        assertEquals(PairRoster.Widened(3, listOf("ann", "bo")), pairRoster(listOf("mine"), two, edition2 = true))
    }

    @Test
    fun anAnswerQuotesTheMessageItNamesWhereItsWordsAreHere() {
        val first = CegChatMessage(attestationId = "aa", body = "\n  Shall we plant peas?  \nor beans", communityId = "r")
        val answer = CegChatMessage(attestationId = "bb", body = "Peas", communityId = "r", replyTo = "aa")
        assertEquals("Shall we plant peas?", answer.answeredWords(listOf(first, answer)), "its first line")
        // An edit gives the row another id, and the answer still names the one it had.
        assertEquals("Plant peas", answer.answeredWords(listOf(first.copy(attestationId = "cc", edits = "aa", body = "Plant peas"), answer)))
        assertNull(first.answeredWords(listOf(first, answer)), "it answers nothing")
        for ((why, target) in mapOf(
            "it is not here" to first.copy(attestationId = "zz"),
            "it was taken back" to first.copy(status = CegChatMessage.STATUS_WITHDRAWN),
            "it did not open" to first.copy(unopenedReason = "no_key"),
            "it is held" to first.copy(moderation = ai.ciris.mobile.shared.models.chat.RoomModeration(itemAttestationId = "aa", withheld = true)),
            "it has no words" to first.copy(body = " "),
        )) assertNull(answer.answeredWords(listOf(target, answer)), why)
        val file = first.copy(body = "", file = ai.ciris.mobile.shared.models.chat.ChatInlineFile(name = "peas.jpg"))
        assertEquals("peas.jpg", answer.answeredWords(listOf(file, answer)))
        // A long one is cut, and never through a character of two units.
        val long = answer.answeredWords(listOf(first.copy(body = "a".repeat(78) + "\uD83C\uDF31 and more"), answer))!!
        assertEquals("a".repeat(78) + "…", long)
        assertEquals(80, answer.answeredWords(listOf(first.copy(body = "a".repeat(200)), answer))!!.length)
        assertEquals("a".repeat(80), answer.answeredWords(listOf(first.copy(body = "a".repeat(80)), answer)))
    }

    /** A reaction is a row with no words: it is read, and draws nothing. */
    @Test
    fun aReactionIsReadAndNotDrawnAsAnEmptyMessage() {
        val row = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(
            CegChatMessage.serializer(), """{"attestation_id":"dd","body":null,"reaction":"👍","reply_to":"aa","dimension":"chat:message:v1","kind":"message"}""",
        )
        assertEquals("👍", row.reaction)
        assertTrue(row.isWordless)
    }

    @Test
    fun aWidenedPairIsDrawnWithWhoIsInIt() {
        // Two other people have written: not one-to-one, on either edition.
        val widened = pairRoster(listOf("mine"), listOf(said("me", true), said("them"), said("third")), edition2 = true)
        assertEquals(PairRoster.Widened(3, listOf("them", "third")), widened)
        // A roster of three from the node says so too, even when only one has written.
        assertEquals(PairRoster.Widened(3, listOf("them")), pairRoster(listOf("a", "b", "c"), listOf(said("them")), edition2 = false))
    }

    private fun sentWith(e: Exception): Pair<ZeroSixChat, UserChatViewModel> {
        val chat = ZeroSixChat(sendThrows = e)
        val vm = vm(chat, NodeEdition.EDITION_2)
        val before = chat.transcriptReads
        vm.setDraft("hello there")
        vm.send()
        assertTrue(chat.transcriptReads > before, "the room is read again: the message may have landed")
        return chat to vm
    }

    @Test
    fun aSendWithNoAnswerIsNotKnownAndReReadsTheRoom() {
        listOf<Exception>(
            RuntimeException("timeout"),
            ai.ciris.mobile.shared.api.NodeRefusal(null, null, 503),
        ).forEach { e ->
            val (_, vm) = sentWith(e)
            assertEquals("mobile.chat_send_unknown", vm.reviseNote.value)
            assertNull(vm.refusalReasonId.value)
            assertNull(vm.refusalDetail.value, "no exception text in the refusal banner")
            assertEquals("hello there", vm.draft.value, "the draft stays and is never sent again by itself")
        }
    }

    @Test
    fun aRefusalWithAnIdStaysARefusal() {
        val (_, vm) = run {
            val chat = ZeroSixChat(sendThrows = ai.ciris.mobile.shared.api.NodeRefusal("chat.epoch_closed", "closed", 409))
            val vm = vm(chat, NodeEdition.EDITION_2)
            vm.setDraft("hello"); vm.send()
            chat to vm
        }
        // A refusal with an id is the node's answer: the message is held as not sent with that reason
        // (CIRISClient#371), and it is not the "not known" note.
        assertEquals("chat.epoch_closed", vm.unsent.value.single().reasonId)
        assertNull(vm.reviseNote.value)
    }
}
