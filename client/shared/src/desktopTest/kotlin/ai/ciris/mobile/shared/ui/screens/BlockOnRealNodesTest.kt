package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.capability.Capability
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.components.BlockPersonHost
import ai.ciris.mobile.shared.ui.components.LocalBlockPerson
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.viewmodels.BlockPersonViewModel
import ai.ciris.mobile.shared.viewmodels.ClientBlockPerson
import ai.ciris.mobile.shared.viewmodels.ClientFlaggedItems
import ai.ciris.mobile.shared.viewmodels.FlaggedItemsViewModel
import ai.ciris.mobile.shared.viewmodels.UserChatViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Blocking a person and a moderator's flag, through the app's own page, view models and client against real servers: `testing/realnode/app_blocks.py`
 * stands them up and names its round file in `CIRIS_BLOCK_ROUND`. Without one nothing runs, and it says so.
 */
class BlockOnRealNodesTest {
    private val drawn get() = FirstRunKit.registered
    private val made = mutableListOf<ViewModel>()

    @Test
    fun blockingAndFlaggingThroughTheAppsOwnPage() {
        val file = System.getenv("CIRIS_BLOCK_ROUND")?.takeIf { it.isNotBlank() }?.let(::File)
            ?: return println("[block round] skipped: CIRIS_BLOCK_ROUND names no round of real nodes")
        val round = Json.parseToJsonElement(file.readText()).jsonObject
        fun of(who: String, what: String) = round.getValue(who).jsonObject.getValue(what).jsonPrimitive.content
        val room = round.getValue("room").jsonPrimitive.content
        val before = CIRISApiClient.LOCAL_NODE_URL
        val words = LocalizationHelper.getManager()
        var came = "failed"
        Dispatchers.setMain(PageThread)
        LocalizationHelper.setManager(FirstRunKit.english)
        FirstRunKit.arm()
        try {
            CIRISApiClient.setLocalNodeUrl(of("a", "url"))
            play(CIRISApiClient(of("a", "url"), of("a", "token")), of("a", "url"), CIRISApiClient(of("b", "url"), of("b", "token")), of("b", "url"), room, round.getValue("person").jsonPrimitive.content)
            came = "passed"
        } finally {
            File("${file.path}.done").writeText(came)
            FirstRunKit.disarm()
            stopViewModels(made)
            words?.let { LocalizationHelper.setManager(it) }
            CIRISApiClient.setLocalNodeUrl(before)
            Dispatchers.resetMain()
        }
    }

    private fun play(mine: CIRISApiClient, here: String, theirs: CIRISApiClient, there: String, room: String, person: String) {
        val caps = runBlocking { mine.getNodeCapabilities(here) }
        assertTrue(caps.hasFeature(Capability.PEER_BLOCK), "the server names the word")
        fun theyWrite(what: String) = runBlocking { theirs.sendChatMessage(room, what, nodeUrl = there) }

        /** The page as a person opens it: view models that know nothing yet, so who is blocked can only come from the server. */
        fun page(use: FirstRunKit.Scene.() -> Unit) {
            val chat = UserChatViewModel(mine, { here }, edition = { caps.edition }, moderationServed = { caps.hasFeature(Capability.ROOM_MODERATION) }).also { made += it }
            val block = BlockPersonViewModel(ClientBlockPerson(mine) { here }, { caps.hasFeature(Capability.PEER_BLOCK) }).also { made += it }
            val flags = FlaggedItemsViewModel(ClientFlaggedItems(mine) { here }).also { made += it }
            FirstRunKit.registered.clear()
            FirstRunKit.Scene(420, 2400, 1f) {
                FirstRunKit.Themed {
                    CompositionLocalProvider(LocalBlockPerson provides block) {
                        BlockPersonHost(block)
                        ChatScreen(viewModel = chat, contactKeyId = null, communityId = room, contactLabel = "Garden", memberCount = 3, flagged = flags)
                    }
                }
            }.use { it.use() }
        }

        val first = "before the block"
        val second = "after the block"
        theyWrite(first)
        page {
            until("their message is here") { tagOf(first) != null }
            val id = tagOf(first)!!.removePrefix("chat_msg_")
            press("card_menu_$id")
            until("the menu") { "mi_chat_block_$id" in drawn }
            assertEquals("Block…", drawn["mi_chat_block_$id"]?.text)
            press("mi_chat_block_$id")
            press("btn_block_person_block")
            until("what came of it") { drawn["state_block_person_panel"]?.text == "populated" }
            println("[block round] ${drawn["txt_block_person_outcome"]?.text} ${drawn["txt_block_person_together"]?.text}")
            press("btn_block_person_close")
            runBlocking { ClientBlockPerson(mine) { here }.everybody() }?.let { all -> assertEquals(listOf(person), all.map { it.keyId }, "the list names whom the page blocked") }
            until("it is hidden on the open page") { tagOf(first) == null && hiddenLines() > 0 }
            theyWrite(second)
        }
        page {
            until("a page opened anew hides both, from what the server says") { hiddenLines() == 1 && tagOf(first) == null && tagOf(second) == null }
            drawn.keys.filter { it.startsWith("btn_chat_blocked_show.") }.forEach { press(it) }
            until("each opens") { tagOf(first) != null && tagOf(second) != null }
            val id = tagOf(first)!!.removePrefix("chat_msg_")
            press("card_menu_$id")
            until("Unblock is offered") { drawn["mi_chat_block_$id"]?.text == "Unblock…" }
            press("mi_chat_block_$id")
            press("btn_block_person_unblock")
            until("what came of it") { drawn["state_block_person_panel"]?.text == "populated" }
            press("btn_block_person_close")
            until("both are back on the open page") { tagOf(first) != null && tagOf(second) != null && hiddenLines() == 0 }
        }
        page {
            until("and on a page opened anew") { tagOf(first) != null && tagOf(second) != null }
            frames(20)
            assertFalse(hiddenLines() > 0)
        }
        // ── Everybody who is blocked, where the server has the list ──
        val list = runBlocking { ClientBlockPerson(mine) { here }.everybody() }
        println("[block round] GET /v1/self/blocked: ${if (list == null) "not on this server" else "${list.size} after unblocking"}")
        assertTrue(list.isNullOrEmpty())

        // ── A moderator's flag: this person founded the group ──
        fun theyRead(words: String) = runBlocking { theirs.listChatMessages(room, nodeUrl = there) }.messages.any { it.body == words }
        page {
            until("their message is here") { tagOf(first) != null }
            val id = tagOf(first)!!.removePrefix("chat_msg_")
            press("card_menu_$id"); press("mi_chat_flag_infohazard_$id"); press("btn_moderation_flag_confirm")
            until("it is held back here") { tagOf(first) == null && "chat_msg_unopened_$id" in drawn }
            until("and at its own author's device") { !theyRead(first) }
            press("btn_chat_more"); press("btn_chat_flagged")
            until("the list names it") { "row_flagged_items_item.$id" in drawn }
            assertTrue("You flagged this" in drawn["txt_flagged_items_flag.${id}_0"]?.text.orEmpty())
            press("btn_flagged_items_clear.$id")
            until("the flag is taken back") { "btn_flagged_items_clear.$id" !in drawn }
            press("btn_flagged_items_close")
            until("everybody reads it again") { tagOf(first) != null && theyRead(first) }
        }
    }

    private fun tagOf(words: String) = drawn.entries.firstOrNull { it.key.startsWith("chat_msg_") && it.value.text == words }?.key
    private fun hiddenLines() = drawn.keys.count { it.startsWith("txt_chat_blocked.") }

    private fun FirstRunKit.Scene.until(what: String, holds: () -> Boolean) {
        val end = System.nanoTime() + 90_000_000_000L
        while (!holds()) {
            assertTrue(System.nanoTime() < end, "$what; drawn: ${drawn.mapValues { it.value.text }}")
            frames(1); Thread.sleep(20)
        }
    }

    private fun FirstRunKit.Scene.press(tag: String) { until("$tag takes no press") { TestAutomation.triggerClick(tag) }; frames(10) }
}
