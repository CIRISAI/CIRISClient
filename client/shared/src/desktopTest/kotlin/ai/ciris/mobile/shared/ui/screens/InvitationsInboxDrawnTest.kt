package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.ui.screens.PageOnNode.Companion.english
import ai.ciris.mobile.shared.viewmodels.GroupNode
import ai.ciris.mobile.shared.viewmodels.GroupNode.Companion.ID
import ai.ciris.mobile.shared.viewmodels.GroupNode.Says
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.util.concurrent.CountDownLatch
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **The invitations addressed to the person, drawn over a node** where the app shows them, above the list of Chats (the
 * invitee's half of CSD-106): who invited into what, what a no means before it is pressed, and what each answer came to.
 */
class InvitationsInboxDrawnTest {
    private val made = mutableListOf<ViewModel>()
    private var savedWords = LocalizationHelper.getManager()

    @BeforeTest fun setUp() {
        Dispatchers.setMain(PageThread)
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        PersonNames.forgetAll()
        FirstRunKit.arm()
    }

    @AfterTest fun tearDown() {
        FirstRunKit.disarm()
        stopViewModels(made)
        PersonNames.forgetAll()
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private fun chats(node: GroupNode) = ChatsOnNode(node).also { made += it.models }

    /** Chats over [node], once its list is there and it asks nothing more. */
    private fun onChats(node: GroupNode = GroupNode(), test: PageOnNode.(GroupNode) -> Unit) = node.use {
        val chats = chats(node)
        PageOnNode { chats.Page() }.use { page ->
            page.state(ChatsOnNode.ROOMS_STATE, "populated")
            page.settled(node)
            page.test(node)
        }
    }

    private fun invited(vararg rows: String = arrayOf(GroupNode.invitation("f607", "Choir"))) = GroupNode().also { it[GroupNode.INBOX] = Says(body = GroupNode.inbox(*rows)) }

    private fun answered(state: String) =
        """{"state":"$state","proposal_id":"f607","reply_id":"r1","group_kind":"community","group_id":"f607","awaiting":${if (state == "accepted") "\"the group's widening\"" else "null"}}"""

    // ── What is waiting ──────────────────────────────────────────────────────────────────────────

    // csd-case: CSD-106 inbox=ok
    // csd-case: CSD-106 inbox.kind=listed
    @Test
    fun anInvitationSaysIntoWhatAndWhatDecliningMeans() = onChats(invited()) {
        state(InviteTags.INBOX_STATE, "populated")
        val row = words(InviteTags.row("f607"))
        assertEquals(english("mobile.invites_row_unknown"), row.first())
        assertTrue(english("mobile.invites_group_called", mapOf("group" to "\u201CChoir\u201D")) in row, "$row")
        assertTrue(drawn(InviteTags.expires("f607")))
        assertEquals(english("mobile.invites_decline_final"), text(InviteTags.DECLINE_MEANS), "said before it is pressed")
    }

    /**
     * Every group's invitation is answered here, whichever circle the group is in, the newest first. Not drawn: one to a chat of
     * two, which is answered on that person's row on People, and one of a kind this app doesn't know.
     */
    @Test
    fun everyGroupsInvitationStandsHereAndNothingElse() {
        val rows = invited(
            GroupNode.invitation("f607", "Choir"),
            GroupNode.invitation("f608", "Partners").replace(""""group_kind":"community"""", """"group_kind":"affiliations"""").replace("2026-12-24T10", "2026-12-24T11"),
            GroupNode.invitation("f609", "chat").replace(""""is_pair_room":false""", """"is_pair_room":true"""),
            GroupNode.invitation("f610", "Home").replace(""""group_kind":"community"""", """"group_kind":"family""""),
        )
        onChats(rows) { node ->
            state(InviteTags.INBOX_STATE, "populated")
            val there = tags().filter { it.startsWith("invitation_row_") }.sortedBy { FirstRunKit.registered.getValue(it).y }
            assertEquals(listOf(InviteTags.row("f608"), InviteTags.row("f607")), there)
            node["POST /v1/self/invites/f608/accept"] = Says(body = answered("accepted"))
            press(InviteTags.accept("f608"))
            confirm(InviteTags.CONFIRM_ACCEPT)
            says(InviteTags.INBOX_NOTICE, "mobile.invites_notice_accepted")
        }
    }

    /**
     * The node names who invited only outside a private group: there it is a key of that group, which no contact has. Then the
     * row says that it can't be told, and never that somebody unnamed, or somebody who wants to connect, sent it.
     */
    @Test
    fun whoInvitedIsSaidOnlyWhereItCanBeTold() {
        val unknown = english("mobile.invites_row_unknown")
        val cantTell = english("mobile.invites_who_unknown")
        val known = english("mobile.invites_row_from_norole", mapOf("who" to "Bo"))
        val claimed = english("mobile.invites_row_from_norole", mapOf("who" to english("mobile.invite_unproven_who", mapOf("who" to "Bo"))))
        val rows = listOf(
            Triple("a private group's", GroupNode.invitation("f607", "Choir"), unknown to cantTell),
            Triple("a public group's", GroupNode.invitation("f607", "Choir", private = false), known to null),
            Triple("a 0.5 node's", GroupNode.invitation("f607", "Choir", private = null), known to null),
            Triple("one nobody proved", GroupNode.invitation("f607", "Choir", private = false, proven = false), unknown to cantTell),
            Triple("one that claims to be Bo's", GroupNode.invitation("f607", "Choir", private = false, proven = null, claims = "bo"), claimed to english("mobile.invite_unproven_cannot_tell")),
        )
        // Whom somebody claims to be is named as the app has learnt it: from the contacts, which it reads as soon as somebody is signed in.
        PersonNames.learn(mapOf("bo" to "Bo"))
        for ((case, row, says) in rows) onChats(invited(row)) {
            state(InviteTags.INBOX_STATE, "populated")
            val words = words(InviteTags.row("f607"))
            assertEquals(says.first, words.first(), case)
            for (line in listOf(cantTell, english("mobile.invite_unproven_cannot_tell"))) assertEquals(line == says.second, line in words, "$case: $words")
            assertFalse(words.any { "key-in-" in it }, "$case: a key of the group tells nobody anything: $words")
            for (wrong in listOf("mobile.person_unnamed_title", "mobile.contact_requests_title_someone")) assertFalse(words.any { english(wrong) in it }, "$case: $words")
            press(InviteTags.accept("f607"))
            val who = if (says.first == claimed) "${english("mobile.invite_unproven_who", mapOf("who" to "Bo"))}. ${english("mobile.invite_unproven_cannot_tell")}" else if (says.first == known) "Bo" else cantTell
            assertEquals(who, facts(InviteTags.CONFIRM_ACCEPT).first(), case)
        }
    }

    /** A 0.5 node shows a new invitation by the same person again; from 0.6 on a no holds for those as well. */
    @Test
    fun whatDecliningMeansIsWhatThisNodeMakesOfIt() = onChats(invited(GroupNode.invitation("f607", "Choir", private = null))) {
        state(InviteTags.INBOX_STATE, "populated")
        assertEquals(english("mobile.invites_decline_means") + " " + english("mobile.invite_decline_told"), text(InviteTags.DECLINE_MEANS))
    }

    @Test
    fun noInvitationSaysNothing() = onChats {
        state(InviteTags.INBOX_STATE, "empty")
        assertEquals(emptyList(), words(InviteTags.INBOX_STATE))
        assertFalse(drawn(InviteTags.DECLINE_MEANS))
    }

    /** Seen in the iOS simulator, 2026-12-25: a group's invitation came while Chats was open, and wasn't there before Refresh. */
    @Test
    fun anInvitationThatComesWhileChatsIsOpenAppearsWithoutAPress() {
        val before = inboxAgainMs
        inboxAgainMs = 1_000
        try {
            onChats { node ->
                state(InviteTags.INBOX_STATE, "empty")
                node[GroupNode.INBOX] = Says(body = GroupNode.inbox(GroupNode.invitation("f607", "Choir")))
                until("the invitation is there") { drawn(InviteTags.row("f607")) }
                state(InviteTags.INBOX_STATE, "populated")
            }
        } finally { inboxAgainMs = before }
    }

    // csd-case: CSD-106 inbox=failed
    // csd-case: CSD-106 inbox.kind=refused
    // csd-case: CSD-106 inbox.kind=not_mounted
    @Test
    fun invitationsThatDidntComeSayWhy() {
        val answers = listOf(
            Triple("error", Says(cut = true), InviteTags.INBOX_ERROR), Triple("error", Says(500), InviteTags.INBOX_ERROR),
            Triple("refused", GroupNode.NOT_THE_OWNER, InviteTags.INBOX_ERROR),
            Triple("not_on_this_node", Says(404), InviteTags.INBOX_NOT_ON_THIS_NODE),
        )
        for ((word, says, tag) in answers) {
            val node = GroupNode()
            node[GroupNode.INBOX] = says
            onChats(node) {
                state(InviteTags.INBOX_STATE, word)
                val said = said(tag)
                assertEquals(english(if (tag == InviteTags.INBOX_ERROR) "mobile.invites_read_failed" else "mobile.invites_not_on_this_node"), said.first(), word)
                if (word == "refused") assertTrue(english("auth.owner_gate.not_owner") in said, "$said")
                assertFalse(drawn(InviteTags.INBOX_EMPTY))
                assertTrue(drawn(ChatsOnNode.room(ID)), "$word: the chats beside it are there all the same")
            }
        }
    }

    // ── The answer ───────────────────────────────────────────────────────────────────────────────

    // csd-case: CSD-106 accept=done
    @Test
    fun acceptingAsksFirstAndIsNotYetBeingIn() = onChats(invited()) { node ->
        press(InviteTags.accept("f607"))
        assertEquals(listOf(english("mobile.invites_who_unknown"), english("mobile.invites_accept_means_community")), facts(InviteTags.CONFIRM_ACCEPT).let { listOf(it.first(), it.last()) })
        assertEquals(emptyList(), node.writes)
        node["POST /v1/self/invites/f607/accept"] = Says(body = answered("accepted"), then = { node[GroupNode.INBOX] = Says(body = GroupNode.inbox()) })
        confirm(InviteTags.CONFIRM_ACCEPT)
        says(InviteTags.INBOX_NOTICE, "mobile.invites_notice_accepted")
        state(InviteTags.INBOX_STATE, "empty")
        assertFalse(drawn(InviteTags.row("f607")))
    }

    // csd-case: CSD-106 decline=done
    @Test
    fun decliningIsOnePress() = onChats(invited()) { node ->
        node["POST /v1/self/invites/f607/decline"] = Says(body = answered("declined"), then = { node[GroupNode.INBOX] = Says(body = GroupNode.inbox()) })
        press(InviteTags.decline("f607"))
        says(InviteTags.INBOX_NOTICE, "mobile.invites_notice_declined")
        state(InviteTags.INBOX_STATE, "empty")
        assertEquals(listOf("POST /v1/self/invites/f607/decline"), node.writes, "one press, and nothing asked in between")
    }

    /** Without a key to answer with, the node drops the invitation and tells nobody: no more than that is said. */
    @Test
    fun aNoThatNobodyHeardOfSaysSo() = onChats(invited()) { node ->
        node["POST /v1/self/invites/f607/decline"] = Says(body = answered("declined_here"), then = { node[GroupNode.INBOX] = Says(body = GroupNode.inbox()) })
        press(InviteTags.decline("f607"))
        says(InviteTags.INBOX_NOTICE, "mobile.invites_notice_declined_here")
    }

    /** The next row comes to stand where the declined one stood. A second press meant for the first must not answer that one too. */
    @Test
    fun aSecondPressDeclinesNoOther() {
        val (choir, garden, chess) = listOf("Choir", "Garden", "Chess").mapIndexed { i, name -> GroupNode.invitation("f60$i", name) }
        onChats(invited(choir, garden, chess)) { node ->
            node["POST /v1/self/invites/f600/decline"] = Says(body = answered("declined"), then = { node[GroupNode.INBOX] = Says(body = GroupNode.inbox(garden, chess)) })
            press(InviteTags.decline("f600"))
            var atOnce: Boolean? = null
            until("the others are back") {
                (drawn(InviteTags.row("f601")) && !drawn(InviteTags.row("f600"))).also { if (it && atOnce == null) atOnce = pressable(InviteTags.decline("f601")) }
            }
            assertEquals(false, atOnce, "the row under the finger took a no the moment it came there")
            assertEquals(listOf("POST /v1/self/invites/f600/decline"), node.writes)
            until("and takes one after a moment") { pressable(InviteTags.decline("f601")) && pressable(InviteTags.decline("f602")) }
        }
    }

    /** What an answer came to is news for one visit: said when it came, also where it came while the page was away, and then gone. */
    @Test
    fun whatAnAnswerCameToIsSaidForOneVisit() = invited(GroupNode.invitation("f607", "Choir"), GroupNode.invitation("f608", "Garden")).use { node ->
        val chats = chats(node)
        val mine = chats.invitations
        var here by mutableStateOf(true)
        PageOnNode { if (here) chats.Page() }.use { page ->
            fun away() { here = false; page.until("the page is away") { !page.drawn(InviteTags.INBOX_STATE) } }
            fun back() { here = true; page.state(ChatsOnNode.ROOMS_STATE, "populated"); page.settled(node) }
            node["POST /v1/self/invites/f607/decline"] = Says(body = answered("declined"), then = { node[GroupNode.INBOX] = Says(body = GroupNode.inbox(GroupNode.invitation("f608", "Garden"))) })
            page.press(InviteTags.decline("f607"))
            page.says(InviteTags.INBOX_NOTICE, "mobile.invites_notice_declined")
            away()
            back()
            assertFalse(page.drawn(InviteTags.INBOX_NOTICE), "the visit it was given in is over")

            val answer = CountDownLatch(1)
            node["POST /v1/self/invites/f608/decline"] = Says(body = answered("declined"), until = answer, then = { node[GroupNode.INBOX] = Says(body = GroupNode.inbox()) })
            page.press(InviteTags.decline("f608"))
            away()
            answer.countDown()
            page.until("it is answered while nobody looks") { mine.answered.value != null && !mine.busy.value }
            back()
            page.says(InviteTags.INBOX_NOTICE, "mobile.invites_notice_declined")
            away()
            back()
            assertFalse(page.drawn(InviteTags.INBOX_NOTICE), "said once")
        }
    }

    /** On a small phone, in a language with long words, all of what the group is called and both answers can be read. */
    @Test
    fun aLongNameAndBothAnswersAreWholeOnASmallPhone() {
        val german = LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader())
        runBlocking { german.initialize(); german.preloadLanguages(listOf("de")) }
        german.setTemporaryLanguage("de")
        LocalizationHelper.setManager(german)
        val name = "Nachbarschaftshilfe Kreuzberg und Freundeskreis Gemeinschaft"
        invited(GroupNode.invitation("f607", name)).use { node ->
            val chats = chats(node)
            PageOnNode(width = 360, language = german) { chats.Page() }.use { page ->
                page.settled(node)
                page.state(InviteTags.INBOX_STATE, "populated")
                assertTrue(page.words(InviteTags.row("f607")).any { name in it }, "${page.words(InviteTags.row("f607"))}")
                assertEquals(emptyList(), page.cut(InviteTags.row("f607")))
                for ((tag, key) in listOf(InviteTags.decline("f607") to "mobile.invites_decline", InviteTags.accept("f607") to "mobile.invites_accept")) {
                    val word = page.set(tag).single()
                    assertEquals(german.getString(key), word.layoutInput.text.text)
                    assertEquals(1, word.lineCount, "a button's word is broken: ${word.layoutInput.text}")
                }
            }
            // The same row in half the width does lose text: the check above can fail.
            PageOnNode(width = 180, language = german) { chats.Page() }.use { page ->
                page.settled(node)
                page.state(InviteTags.INBOX_STATE, "populated")
                // The page reads the invitations again as it opens, and draws no row until they are there.
                page.until("the row loses text") { page.cut(InviteTags.row("f607")).isNotEmpty() }
            }
        }
    }

    // csd-case: CSD-106 accept=refused
    // csd-case: CSD-106 accept=failed
    // csd-case: CSD-106 decline=refused
    // csd-case: CSD-106 decline=failed
    @Test
    fun anAnswerThatWasNotTakenSaysWhyAndTheInvitationIsReadAgain() {
        for (act in listOf("accept", "decline")) for ((says, sentence) in listOf(
            GroupNode.NOT_THE_OWNER to "auth.owner_gate.not_owner",
            // What the device couldn't do, in words about an invitation and not about a message or a key record.
            GroupNode.no(502, "chat.write_failed", "The invitation could not be answered.") to "mobile.invites_answer_not_saved",
            GroupNode.no(503, "chat.store_unavailable", "The invitation could not be answered.") to "mobile.community_list_store_unavailable",
            Says(cut = true) to "mobile.invites_no_answer",
            Says(503) to "mobile.invites_no_answer",
        )) onChats(invited()) { node ->
            state(InviteTags.INBOX_STATE, "populated")
            val before = node.asked(GroupNode.INBOX)
            node["POST /v1/self/invites/f607/$act"] = says
            press(if (act == "accept") InviteTags.accept("f607") else InviteTags.decline("f607"))
            if (act == "accept") confirm(InviteTags.CONFIRM_ACCEPT)
            says(InviteTags.INBOX_REFUSAL, sentence)
            until("$act: the invitations are read again and it is still there") { node.asked(GroupNode.INBOX) > before && pressable(InviteTags.accept("f607")) }
            assertFalse(drawn(InviteTags.INBOX_NOTICE), "$act: nothing was answered")
            assertNull(text("sheet_${InviteTags.CONFIRM_ACCEPT}"))
        }
    }

    /** With the device gone altogether the list wasn't read again either, and nothing says that it was. */
    @Test
    fun noAnswerAndNoListIsNotCalledReadAgain() = onChats(invited()) { node ->
        node["POST /v1/self/invites/f607/decline"] = Says(cut = true, then = { node[GroupNode.INBOX] = Says(cut = true) })
        press(InviteTags.decline("f607"))
        state(InviteTags.INBOX_STATE, "error")
        says(InviteTags.INBOX_REFUSAL, "mobile.data_act_no_answer")
    }
}
