package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.models.federation.RoomPendingRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * CSD-103 `member_removal`, the client lead's ruling on CIRISClient#605 item 2: a held removal is flagged on the member
 * it concerns, with the voices the node sent, and Remove is not offered again while it waits. CSD-121 has no act that
 * adds a voice to a held removal, so nothing is offered in its place, voiced or not. One test per state.
 */
class RemovalWaitTest {
    private fun read(vararg rows: RoomPendingRow) = RoomPendingRead.Loaded(rows.toList())
    private val widening = RoomPendingRow(row = "w1", leaf = "widening", member = "k-bo", voices = listOf("k-ann"))

    // csd-case: CSD-103 pending=ok
    @Test
    fun a_held_removal_the_reader_voiced_is_flagged_with_its_voices_and_offers_no_Remove() {
        val r = read(RoomPendingRow(row = "r1", leaf = "removal", member = "k-bo", voices = listOf("k-me"), voiced = true, mayVoice = false))
        val w = removalWait(r, "k-bo")
        assertEquals(RemovalWait.Waiting(voices = listOf("k-me"), readerVoiced = true), w)
        assertFalse(w.removeOffered, "the reader's own voice is held: Remove is not offered again")
    }

    @Test
    fun a_held_removal_the_reader_did_not_voice_is_flagged_and_offers_no_Remove_and_no_other_act() {
        val r = read(widening, RoomPendingRow(row = "r1", leaf = "removal", member = "k-bo", voices = listOf("k-ann", "k-cy"), voiced = false, mayVoice = true))
        val w = removalWait(r, "k-bo")
        assertEquals(RemovalWait.Waiting(voices = listOf("k-ann", "k-cy"), readerVoiced = false), w)
        assertFalse(w.removeOffered, "a removal already held is not started again from Remove")
    }

    // csd-case: CSD-103 pending=failed
    @Test
    fun no_held_removal_offers_Remove() {
        assertEquals(RemovalWait.None, removalWait(read(widening), "k-bo"), "a widening of the same key is not a removal")
        assertEquals(RemovalWait.None, removalWait(read(), "k-bo"))
        assertEquals(RemovalWait.None, removalWait(RoomPendingRead.Failed(null, "x"), "k-bo"), "an unread list claims nothing")
        assertEquals(RemovalWait.None, removalWait(null, "k-bo"))
        assertTrue(RemovalWait.None.removeOffered)
        val other = read(RoomPendingRow(row = "r1", leaf = "removal", member = "k-cy", voices = listOf("k-ann")))
        assertEquals(RemovalWait.None, removalWait(other, "k-bo"), "a removal of someone else does not touch this row")
    }
}
