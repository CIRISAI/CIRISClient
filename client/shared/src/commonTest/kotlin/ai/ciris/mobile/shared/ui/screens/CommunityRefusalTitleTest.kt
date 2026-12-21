package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.viewmodels.CommunityActRefusal
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Adding a member (CSD-103 §3, CSD-106 R3). `community.not_a_contact` and
 * `community.already_member` are 0.7.7: pending (CIRISServer): no release up to
 * v0.7.5 sends either. Until a node does, the add's refusal draws the generic
 * line with the node's detail beneath it; once it does, the id's own sentence.
 */
class CommunityRefusalTitleTest {
    /** A bundle that has the two ids' sentences and the generic lines; anything else comes back as its key. */
    private val bundle = mapOf(
        "community.not_a_contact" to "That person is not a contact yet. Add them as a contact first.",
        "community.already_member" to "That person is already in this room.",
        "mobile.community_act_failed" to "That change was not made.",
        "mobile.community_write_not_served" to "This device does not take that change.",
    )
    /** What the screen hands [refusalTitle]: the id's own text (the key itself when the bundle has none). */
    private fun title(r: CommunityActRefusal) = refusalTitle(
        r,
        idText = r.reasonId?.let { bundle[it] ?: it },
        notServed = bundle.getValue("mobile.community_write_not_served"),
        actFailed = bundle.getValue("mobile.community_act_failed"),
    )

    @Test
    fun theTwoPendingIdsDrawTheirOwnSentenceOnceANodeSendsThem() {
        assertEquals(bundle["community.not_a_contact"], title(CommunityActRefusal("invite", "community.not_a_contact", "no grant", 403)))
        assertEquals(bundle["community.already_member"], title(CommunityActRefusal("invite", "community.already_member", "seated", 409)))
    }

    @Test
    fun untilThenTheRefusalFallsBackToTheGenericLine() {
        // What a 0.6..0.7.6 node answers for the same two cases: another id, or none.
        assertEquals("That change was not made.", title(CommunityActRefusal("invite", "rooms.some_new_id", "not a contact", 409)))
        assertEquals("That change was not made.", title(CommunityActRefusal("invite", null, "already seated", 409)))
        assertEquals("This device does not take that change.", title(CommunityActRefusal("invite", null, null, 404)))
    }
}
