package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.FlaggedItem
import ai.ciris.mobile.shared.models.chat.RoomFlags
import ai.ciris.mobile.shared.models.chat.RoomModeration
import ai.ciris.mobile.shared.ui.screens.ModerationLabels
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.chatModerationOps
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

/** What is flagged in a chat (CSD-153), and what a moderator is offered on a message, as server 0.7.9 answers. */
class FlaggedItemsViewModelTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private val json = Json { ignoreUnknownKeys = true }
    private fun flag(by: String, moderator: Boolean = true, cleared: Boolean = false, at: Long = 1) =
        """{"flag_attestation_id":"f-$by","class":"infohazard","flagged_by":"$by","by_moderator":$moderator,"retractions":[],"cleared":$cleared,"asserted_at_ms":$at}"""
    private fun item(id: String, vararg flags: String) = """{"community_id":"room-1","item_attestation_id":"$id","flags":[${flags.joinToString(",")}],"waiting":[]}"""
    private fun read(vararg items: String): List<FlaggedItem> =
        json.decodeFromString(RoomFlags.serializer(), """{"community_id":"room-1","items":[${items.joinToString(",")}],"hold_served":true}""").items

    private class Device(var items: () -> List<FlaggedItem>, var onClear: () -> Unit = {}) : FlaggedItemsApi {
        val calls = mutableListOf<String>()
        override suspend fun flags(communityId: String): List<FlaggedItem> { calls += "flags $communityId"; return items() }
        override suspend fun clear(communityId: String, itemId: String) { calls += "clear $communityId $itemId"; onClear() }
    }

    private fun vm(d: Device) = FlaggedItemsViewModel(d).also { made += it }

    // csd-case: CSD-153 flags=ok
    // csd-case: CSD-153 flags.kind=listed
    // csd-case: CSD-153 clear=done
    @Test
    fun theListSaysWhatHoldsAndWhoCanTakeItBack() {
        val all = read(item("old", flag("me", at = 1)), item("new", flag("carol", at = 9)), item("told", flag("dan", moderator = false, at = 5)), item("gone", flag("me", cleared = true, at = 3)), item("none"))
        val d = Device({ all })
        val vm = vm(d)
        vm.open("room-1")
        val items = assertIs<FlagsRead.Loaded>(vm.read.value).items
        assertEquals(listOf("new", "told", "gone", "old"), items.map { it.itemAttestationId }, "the newest flag first, and nothing that no flag names")
        assertEquals(listOf(true, false, false, true), items.map { it.held }, "a member's flag and one taken back hold nothing")
        assertEquals(listOf("old"), items.filter { it.clearedBy("me") }.map { it.itemAttestationId }, "only whoever flagged takes it back")
        assertTrue(items.none { it.clearedBy(null) })
        vm.clear(items.last())
        assertEquals(listOf("flags room-1", "clear room-1 old", "flags room-1"), d.calls)
    }

    // csd-case: CSD-153 clear=refused
    // csd-case: CSD-153 clear=failed
    // csd-case: CSD-153 flags=failed
    // csd-case: CSD-153 flags.kind=refused
    // csd-case: CSD-153 flags.kind=not_mounted
    @Test
    fun aNoToAClearAndASilenceAreSaidApart() {
        val one = read(item("i", flag("me")))
        val d = Device({ one }, onClear = { throw NodeRefusal("moderation.nothing_to_clear", "x", 409) })
        val vm = vm(d)
        vm.open("room-1"); vm.clear(one.single())
        assertEquals(ClearNote.Refused("moderation.nothing_to_clear"), vm.note.value)
        d.onClear = { throw NodeRefusal(null, null, 502) }
        vm.clear(one.single())
        assertEquals(ClearNote.NotKnown, vm.note.value)
        d.items = { throw NodeRefusal(null, null, 500) }
        vm.refresh()
        assertIs<ReadFailure.Failed>(assertIs<FlagsRead.Failed>(vm.read.value).failure)
        d.items = { throw NodeRefusal(null, null, 403) }
        vm.refresh()
        assertIs<ReadFailure.Refused>(assertIs<FlagsRead.Failed>(vm.read.value).failure)
        d.items = { throw NodeRefusal(null, null, 404) }
        vm.refresh()
        assertIs<ReadFailure.NotOnThisNode>(assertIs<FlagsRead.Failed>(vm.read.value).failure)
        vm.close()
        assertNull(vm.room.value); assertNull(vm.note.value)
    }

    // ── The message's own menu ──

    private val labels = ModerationLabels("moderate", "flag reported", "flag harmful", "clear", "report", "only a moderator", "no report")

    private fun offered(moderation: String? = null, held: Boolean = true, moderator: Boolean = true, mine: Boolean = false): List<String> {
        val m = CegChatMessage(
            attestationId = "m1", author = "bob", mine = mine, body = "hi",
            moderation = moderation?.let { json.decodeFromString(RoomModeration.serializer(), it) },
        )
        return chatModerationOps(
            message = m, isModerator = moderator, onModerate = { _, _ -> }, labels = labels, onFlag = { _, _ -> }, onClearFlag = {},
            isReviewer = true, onAppeal = { _, _ -> }, onRule = { _, _ -> }, edition2 = true, held = held, myKey = "room-me",
        ).map { it.label }
    }

    /** What the server answers for an item held by [by]'s flag. */
    private fun held(by: String) = """{"flag":"infohazard","item_attestation_id":"m1","flag_attestation_id":"f","flagged_by":"$by","withheld":true,"revealed":false,
        "held_reason":"flag","classes":["infohazard"],"may_reveal":true,"flags":[{"flag_attestation_id":"f","flagged_by":"$by","class":"infohazard","flagged_at_ms":1}]}"""

    @Test
    fun aModeratorFlagsAndClearsOnlyWhereTheDeviceSaysAFlagHolds() {
        assertEquals(listOf("flag harmful"), offered(), "one flag, no report, no appeal, and nobody moderates an author")
        assertEquals(emptyList(), offered(held = false), "without the word nothing is offered, as before")
        assertEquals(emptyList(), offered(moderator = false))
        assertEquals(emptyList(), offered(mine = true))
        assertEquals(listOf("clear"), offered(held("room-me")))
        assertEquals(emptyList(), offered(held("carol")), "only whoever flagged can clear")
    }

    @Test
    fun aChoiceToSeeItIsTheOnlyThingThatCanBeTakenBack() {
        fun shown(raw: String) = json.decodeFromString(RoomModeration.serializer(), raw).shownByChoice
        assertFalse(shown(held("carol")))
        assertTrue(shown("""{"flag":"infohazard","item_attestation_id":"m1","withheld":false,"revealed":true,"held_reason":null,"classes":["infohazard"],"may_reveal":false,"flags":[]}"""))
    }
}
