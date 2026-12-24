package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.models.chat.RoomRosterRead
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Where a chat has its Call (CSD-134 §3): not in a public room, which the node refuses a call in. */
class ChatCallOfferedTest {
    private val json = Json { ignoreUnknownKeys = true }

    /** A room's row as a 0.6 node sends it, with or without the word on whether it is public. */
    private fun row(says: String?): RoomRosterRead.Known = RoomRosterRead.Known(
        json.decodeFromString<CommunityRoom>("""{"community_id":"c1","name":"Garden","member_count":5${says?.let { ""","private":$it""" }.orEmpty()}}"""), emptyMap(),
    )

    @Test
    fun aPublicRoomHasNoCallAndAPrivateOneHas() {
        assertEquals(false, chatCallOffered(isRoom = true, roster = row("false")))
        assertEquals(true, chatCallOffered(isRoom = true, roster = row("true")))
        assertEquals(true, chatCallOffered(isRoom = false, roster = row("true")))
    }

    @Test
    fun whereTheNodeDoesNotSayTheCallIsThereAndItsPageSaysWhatTheNodeAnswers() {
        assertNull(row(null).room.isPrivate)
        assertEquals(true, chatCallOffered(isRoom = true, roster = row(null)))
        for (read in listOf(RoomRosterRead.NotAsked, RoomRosterRead.Failed)) for (room in listOf(true, false)) assertEquals(true, chatCallOffered(room, read), "$read room=$room")
    }

    @Test
    fun whileTheRowIsReadARoomShowsNoCallThatMayHaveToGoAgainAndAPairHasIts() {
        assertEquals(false, chatCallOffered(isRoom = true, roster = RoomRosterRead.Loading))
        assertEquals(true, chatCallOffered(isRoom = false, roster = RoomRosterRead.Loading), "a chat of two is never public")
    }
}
