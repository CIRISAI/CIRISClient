package ai.ciris.mobile.shared.models.federation

import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Served names, the follow-ups (CIRISClient#380): what says a node serves names (a member on the row, never a
 * version string), who a ring is from, and two rows that share a name.
 */
class ServedNamesRenameTest {

    // csd-case: CSD-005 contacts=ok
    @Test
    fun aRowThatCarriesDisplayNameIsANodeThatServesNamesEvenWhenTheNameIsNull() {
        // 0.6.7+: every row has the member; null until the person states a name and it reaches a shared room.
        val served = """{"contacts":[{"key_id":"a","display_name":null,"alias":null,"given_name":null},{"key_id":"b","display_name":"Bea"}],"total":2}"""
        assertEquals(listOf(true, true), servedMember(served, "contacts", "display_name"))
        // 0.6.6: no such member at all.
        val older = """{"contacts":[{"key_id":"a","node":"n"}],"total":1}"""
        assertEquals(listOf(false), servedMember(older, "contacts", "display_name"))
        assertEquals(emptyList(), servedMember("not json", "contacts", "display_name"))
        assertEquals(emptyList(), servedMember("""{"total":0}""", "contacts", "display_name"))
        assertTrue(servedMemberOfObject("""{"community_id":"r","label":null}""", "label"))
        assertFalse(servedMemberOfObject("""{"community_id":"r"}""", "label"))
        assertFalse(servedMemberOfObject("[]", "label"))
    }

    // csd-case: CSD-110 rooms=ok
    @Test
    fun twoRowsWithOneNameCarryTheHeadOfTheirKeyAndTheOthersDoNot() {
        val phoneOld = "urn:ietf:params:oauth:ckt:sha-256:AAAAAAAA11111111111111111111111111111111111"
        val phoneNew = "urn:ietf:params:oauth:ckt:sha-256:BBBBBBBB22222222222222222222222222222222222"
        val out = CommunitiesViewModel.tellApart(listOf("Eric iPhone" to phoneOld, "Sam" to "k-sam", "Eric iPhone" to phoneNew))
        assertEquals(listOf("Eric iPhone · AAAAAAAA…", "Sam", "Eric iPhone · BBBBBBBB…"), out)
        assertFalse(out.any { it.contains("urn:") })
        assertEquals(listOf("Sam", "Kim"), CommunitiesViewModel.tellApart(listOf("Sam" to "a", "Kim" to "b")), "no shared name: no key in any title")
    }

    @Test
    fun aRingIsNamedFromTheContactTheRoomsMembersOrThePairItRingsIn() {
        val ada = Contact(keyId = "person-ada", servedName = "Ada", chatCommunityId = "room-ada")
        val contacts = listOf(ada, Contact(keyId = "person-sam", servedName = "Sam"))
        assertEquals("Ada", ringCallerName("person-ada", "room-x", contacts), "the caller is a contact by that key")
        // `call_ringing` carries the caller's key IN THE ROOM: a room key, no contact's key.
        assertEquals("Ada", ringCallerName("roomkey-1", "room-ada", contacts), "a two-person chat rings from the person it is with")
        assertNull(ringCallerName("roomkey-2", "room-of-five", contacts), "nothing known: the banner says Someone, never a key")
        // A room's own row named its member (members[].display_name): learned once, read here.
        PersonNames.learnRoomMembers(mapOf("roomkey-2" to "Kim", "roomkey-3" to "urn:ietf:not-a-name"))
        assertEquals("Kim", ringCallerName("roomkey-2", "room-of-five", contacts))
        assertNull(ringCallerName("roomkey-3", "room-of-five", contacts), "a urn is not a name")
        PersonNames.forgetRoomMembers()
        assertNull(ringCallerName("roomkey-2", "room-of-five", contacts), "forgotten at sign-out")
        assertNull(ringCallerName(null, "", contacts))
    }
}
