package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.RouteNotOnThisHost
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.CommunityRoomMember
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.ui.screens.CommunityTags
import ai.ciris.mobile.shared.ui.screens.protocolFamily
import ai.ciris.mobile.shared.Screen
import ai.ciris.mobile.shared.screenToSurface
import ai.ciris.mobile.shared.ui.nav.CirclesNav
import ai.ciris.mobile.shared.ui.nav.CohortScope
import ai.ciris.mobile.shared.ui.nav.NavSurface
import ai.ciris.mobile.shared.ui.nav.Tab
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * The decisions the communities cards make without a socket (CSD-102, CSD-103):
 * which rooms a card of a tier shows, how a failure is read, who a pair room is
 * with, who joined late, and what a paste is.
 */
class CommunitiesLogicTest {

    /**
     * CIRISServer 0.5.246: a room holds two people for now, counting open
     * invitations. Invite is hidden only where the node has said so, on the room
     * or by its refusal; an older node's rooms keep it.
     */
    /**
     * The answers a ciris-server 0.5.246 node gave (release/0.5.246 `2bfb48a7`, two
     * nodes, 2026-11-12), read with this client's own models. A founder alone in a
     * room that holds two can invite; with one invitation open the room is full,
     * and the node refused the next one with 409 `community.two_people_only`
     * `{max_people: 2, members: 1, open_invitations: 1}`.
     */
    @Test
    fun theNodesOwnAnswersMakeARoomFullAtOneMemberAndOneOpenInvitation() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val room = json.decodeFromString<CommunityRoom>(
            """{"cohort_scope": "community", "community_id": "chat:room:v1:3ebf42a12c1743c68a6df2aeb8e47962", "consensus_protocol": "majority", "founded_at": "2026-11-12T12:28:32.158+00:00", "kind": "room", "max_people": 2, "member_count": 1, "members": [{"joined_at": "2026-11-12T12:28:32.158+00:00", "key_id": "ciris-mod-a-11f17ac6-user-ixydwigu22", "role": "founder"}], "moderators": ["ciris-mod-a-11f17ac6-user-ixydwigu22"], "my_role": "founder", "name": "two people", "revocations": 0, "roles": {"founder": ["ciris-mod-a-11f17ac6-user-ixydwigu22"]}, "tier": "community", "widenings": 0}""",
        )
        assertEquals(2, room.maxPeople, "the node says the limit on the room itself")
        assertFalse(CommunitiesViewModel.roomIsFull(room, openInvitations = 0, learnedLimit = null), "a founder alone may invite one person")
        val invites = json.decodeFromString<ai.ciris.mobile.shared.models.federation.GroupInviteList>(
            """{"community_id": "chat:room:v1:3ebf42a12c1743c68a6df2aeb8e47962", "invites": [{"expires_at": "2026-11-26T12:28:32.181+00:00", "invitee_key_id": "ciris-mod-b-9cb6cbe1-user-fhsce5njaz", "proposal_id": "f592ec06-8fc4-464e-8b11-c1eae86e0d2f", "proposed_at": "2026-11-12T12:28:32.182+00:00", "proposer_key_id": "ciris-mod-a-11f17ac6-user-ixydwigu22", "reply_id": null, "role": null, "state": "pending"}], "seated_now": []}""",
        )
        val open = invites.invites.count {
            it.state == ai.ciris.mobile.shared.models.federation.InviteState.PENDING ||
                it.state == ai.ciris.mobile.shared.models.federation.InviteState.ACCEPTED
        }
        assertEquals(1, open)
        assertTrue(CommunitiesViewModel.roomIsFull(room, open, learnedLimit = null), "one member plus one open invitation: where the node refused the next invite")
        // A pair room arrives with the same limit and both people in it.
        val pair = json.decodeFromString<CommunityRoom>("""{"community_id": "chat:pair:v1:ef3e5d77", "kind": "pair", "max_people": 2, "member_count": 2}""")
        assertTrue(CommunitiesViewModel.roomIsFull(pair, 0, null))
    }

    @Test
    fun aRoomIsFullOnlyWhereTheNodeSaysItsLimit() {
        fun members(n: Int) = (1..n).map { ai.ciris.mobile.shared.models.federation.CommunityRoomMember(keyId = "k$it") }
        val one = CommunityRoom(communityId = "r", members = members(1), memberCount = 1)
        val two = CommunityRoom(communityId = "r", members = members(2), memberCount = 2)
        // No limit said, on the room or by a refusal: never "full", whatever its size.
        assertFalse(CommunitiesViewModel.roomIsFull(two, openInvitations = 3, learnedLimit = null))
        // The room carries its limit.
        assertFalse(CommunitiesViewModel.roomIsFull(one.copy(maxPeople = 2), 0, null), "one person, nobody invited: room for one more")
        assertTrue(CommunitiesViewModel.roomIsFull(one.copy(maxPeople = 2), 1, null), "one member plus an open invitation is two")
        assertTrue(CommunitiesViewModel.roomIsFull(two.copy(maxPeople = 2), 0, null))
        // The node said so by refusing once.
        assertFalse(CommunitiesViewModel.roomIsFull(one, 0, CommunitiesViewModel.TWO_PEOPLE))
        assertTrue(CommunitiesViewModel.roomIsFull(one, 1, CommunitiesViewModel.TWO_PEOPLE))
        assertTrue(CommunitiesViewModel.roomIsFull(two, 0, CommunitiesViewModel.TWO_PEOPLE))
        // The room's own word wins over what was learned.
        assertFalse(CommunitiesViewModel.roomIsFull(two.copy(maxPeople = 5), 0, CommunitiesViewModel.TWO_PEOPLE))
        // A listing that carries only a count, not the roster.
        assertTrue(CommunitiesViewModel.roomIsFull(CommunityRoom(communityId = "r", memberCount = 2, maxPeople = 2), 0, null))
    }

    private fun room(id: String, tier: String, kind: String = "room", name: String = id) =
        CommunityRoom(communityId = id, name = name, kind = kind, tier = tier)

    private val rooms = listOf(
        room("chat:room:v1:b", "community", name = "Bakery"),
        room("chat:pair:v1:p", "community", kind = "pair"),
        room("chat:room:v1:a", "affiliations", name = "Clinic"),
        room("chat:room:v1:c", "community", name = "Allotment"),
    )

    /**
     * `GET /v1/communities` rows as a ciris-server 0.7.1 node writes them (`src/communities.rs` `room_json`,
     * read at tag v0.7.1): every row says `kind: room` and `tier: community`, and `is_pair_room` is this
     * device's own record of having opened the chat, so a two-person chat can arrive without it.
     */
    private fun served071(id: String, name: String, people: Int, pair: Boolean = false, with: String? = null): CommunityRoom {
        val members = (1..people).joinToString(",") { i ->
            """{"key_id":"rk-$id-$i","role":"${if (i == 1) "founder" else "member"}","joined_at":null,"is_me":${i == 1}}"""
        }
        return kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(
            CommunityRoom.serializer(),
            """{"community_id":"$id","name":"$name","display_name":null,"label":null,"kind":"room","is_pair_room":$pair,
                "chat_with":${with?.let { "\"$it\"" } ?: "null"},"tier":"community","cohort_scope":"community","private":true,
                "consensus_protocol":"majority","founded_at":"2026-12-16T10:00:00+00:00","member_count":$people,
                "max_people":null,"my_key_id":"rk-$id-1","my_role":"founder","members":[$members]}""",
        )
    }

    /** The owner's report (app 0.6.14, server 0.7.1): a chat between two people was listed with the communities. */
    @Test
    fun aRoomTheNodeCountsTwoPeopleInIsAChatAndIsNotListedWithTheCommunities() {
        val rooms = listOf(
            served071("r-three", "Allotment", people = 3),
            // A chat this device did not open: no pair marker, the founding name, two people.
            served071("r-two", "chat", people = 2),
            served071("r-pair", "chat", people = 2, pair = true, with = "person-b"),
            // The room the node founds for notes to self, and a community nobody has joined yet: both are rooms of one.
            served071("r-self", "self", people = 1),
            served071("r-new", "Book club", people = 1),
        )
        // "Your communities" (Rules) and the moderation picker: no chat between two people, marked or counted.
        assertEquals(
            listOf("r-three", "r-new", "r-self"),
            CommunitiesViewModel.roomsFor(rooms, "community", includePairs = false).map { it.communityId },
        )
        // Chats holds every room: the communities first, then the chats between two people.
        assertEquals(
            listOf("r-three", "r-new", "r-self", "r-pair", "r-two"),
            CommunitiesViewModel.roomsFor(rooms, "community", includePairs = true).map { it.communityId },
        )
    }

    /** The count is the node's, and a name decides nothing: a room of three named "chat" is a community. */
    @Test
    fun aNameNeverMakesARoomAChatAndACountOfTwoAlwaysDoes() {
        val rooms = listOf(served071("r-a", "chat", people = 3), served071("r-b", "Allotment", people = 2))
        assertEquals(listOf("r-a"), CommunitiesViewModel.roomsFor(rooms, "community", includePairs = false).map { it.communityId })
    }

    /** People keeps a room of two the node does not call a pair: it is where the third person is invited and seated. */
    @Test
    fun theRosterKeepsARoomOfTwoThatIsNotAPairAndLeavesOutOnlyThePair() {
        val rooms = listOf(
            served071("r-three", "Allotment", people = 3),
            served071("r-two", "chat", people = 2),
            served071("r-pair", "chat", people = 2, pair = true, with = "person-b"),
            served071("r-new", "Book club", people = 1),
        )
        assertEquals(
            listOf("r-three", "r-new", "r-two"),
            CommunitiesViewModel.rosterRoomsFor(rooms, "community").map { it.communityId },
        )
    }

    @Test
    fun aChatOfTwoIsWhatTheNodeMarkedOrCountedAndAnUncountedRoomIsNeither() {
        assertTrue(served071("a", "x", people = 2).isTwoPersonChat, "counted two")
        assertTrue(served071("b", "x", people = 1, pair = true).isTwoPersonChat, "marked a pair: the opener's room before the other person accepts")
        assertFalse(served071("c", "x", people = 1).isTwoPersonChat, "a room of one is not a chat of two")
        assertFalse(served071("d", "x", people = 3).isTwoPersonChat)
        // 0.5 says it as `kind: pair`.
        assertTrue(CommunityRoom(communityId = "e", kind = CommunityRoom.KIND_PAIR).isTwoPersonChat)
        // No count and no roster on the row: the node did not say, so nothing is concluded.
        assertFalse(CommunityRoom(communityId = "f").isTwoPersonChat)
        // A count absent and two members listed: the members are what the node said.
        assertTrue(CommunityRoom(communityId = "g", members = listOf(CommunityRoomMember("k1"), CommunityRoomMember("k2"))).isTwoPersonChat)
    }

    /**
     * Review of #515: the row was sorted by the count or the listed members, and its line read the count
     * alone, so a room with three members listed and no count said "Who is in it isn't known".
     */
    @Test
    fun aChatRowsLineReadsTheSameCountTheRowWasSortedBy() {
        fun listed(id: String, n: Int) =
            CommunityRoom(communityId = id, members = (1..n).map { CommunityRoomMember("k$it") })
        assertEquals(ChatPeople.Counted(3), CommunitiesViewModel.chatPeople(listed("three", 3)), "three listed, no count")
        assertEquals(ChatPeople.One, CommunitiesViewModel.chatPeople(listed("one", 1)), "one listed, no count")
        assertEquals(ChatPeople.Two, CommunitiesViewModel.chatPeople(listed("two", 2)), "two listed, no count")
        // A count larger than the members listed stands (a row may list fewer than it counts).
        assertEquals(ChatPeople.Counted(5), CommunitiesViewModel.chatPeople(listed("five", 3).copy(memberCount = 5)))
    }

    @Test
    fun aChatRowsLineIsWhatTheNodeCountedAndSaysSoWhenItCountedNothing() {
        assertEquals(ChatPeople.Two, CommunitiesViewModel.chatPeople(served071("a", "x", people = 2)))
        assertEquals(ChatPeople.Counted(3), CommunitiesViewModel.chatPeople(served071("b", "x", people = 3)))
        assertEquals(ChatPeople.One, CommunitiesViewModel.chatPeople(served071("c", "x", people = 1)))
        // The opener's pair before the other person accepts: a pair, and one person counted.
        assertEquals(ChatPeople.One, CommunitiesViewModel.chatPeople(served071("d", "x", people = 1, pair = true)))
        // A pair somebody widened is what it is now.
        assertEquals(ChatPeople.Counted(3), CommunitiesViewModel.chatPeople(served071("e", "x", people = 3, pair = true)))
        // No count and no members on the row: nothing is concluded, and a pair is not assumed to be two.
        assertEquals(ChatPeople.NotKnown, CommunitiesViewModel.chatPeople(CommunityRoom(communityId = "f")))
        assertEquals(ChatPeople.NotKnown, CommunitiesViewModel.chatPeople(CommunityRoom(communityId = "g", kind = CommunityRoom.KIND_PAIR)))
    }

    @Test
    fun rulesAndPeopleShowOnlyThisTiersRoomsOfMoreThanTwo() {
        assertEquals(
            listOf("chat:room:v1:c", "chat:room:v1:b"),
            CommunitiesViewModel.roomsFor(rooms, "community", includePairs = false).map { it.communityId },
        )
        assertEquals(
            listOf("chat:room:v1:a"),
            CommunitiesViewModel.roomsFor(rooms, "affiliations", includePairs = false).map { it.communityId },
        )
    }

    /** A pair room is `tier: community` on the wire, so it is a Neighbours chat — and never an affiliations one. */
    @Test
    fun chatsShowPairRoomsAtTheCommunityTierOnly() {
        val neighbours = CommunitiesViewModel.roomsFor(rooms, "community", includePairs = true).map { it.communityId }
        assertEquals(listOf("chat:room:v1:c", "chat:room:v1:b", "chat:pair:v1:p"), neighbours)
        assertEquals(listOf("chat:room:v1:a"), CommunitiesViewModel.roomsFor(rooms, "affiliations", includePairs = true).map { it.communityId })
    }

    @Test
    fun aBare404IsTheNodeAnIdIsARefusal() {
        assertEquals(CommunityReadFailure.NotOnThisNode, CommunitiesViewModel.classify(NodeRefusal(null, null, 404)))
        assertEquals(CommunityReadFailure.NotOnThisNode, CommunitiesViewModel.classify(RouteNotOnThisHost("/v1/communities")))
        val refused = assertIs<CommunityReadFailure.Refused>(
            CommunitiesViewModel.classify(NodeRefusal("community.not_found", "no community", 404)),
        )
        assertEquals("community.not_found", refused.reasonId)
        assertIs<CommunityReadFailure.Refused>(CommunitiesViewModel.classify(NodeRefusal(null, "boom", 500)))
    }

    @Test
    fun notFoundOnOneRoomIsItsOwnState() {
        assertEquals(CommunityDetailRead.NotFound, CommunitiesViewModel.detailFailure(NodeRefusal("community.not_found", null, 404)))
        assertIs<CommunityDetailRead.Failed>(CommunitiesViewModel.detailFailure(NodeRefusal(null, null, 404)))
    }

    @Test
    fun aPairRoomIsWithTheContactWhosePairIdItIs() {
        val ann = Contact(keyId = "k-ann", chatCommunityId = "chat:pair:v1:p")
        val bo = Contact(keyId = "k-bo", chatCommunityId = "chat:pair:v1:q")
        assertEquals(ann, CommunitiesViewModel.pairContact(rooms[1], listOf(bo, ann)))
        assertNull(CommunitiesViewModel.pairContact(rooms[1], listOf(bo)), "no contact, no guess")
        assertNull(CommunitiesViewModel.pairContact(rooms[0], listOf(ann)), "a room of more than two has no one contact")
    }

    @Test
    fun aMemberAddedAfterFoundingIsLate_andUnknownIsNotLate() {
        val r = CommunityRoom(communityId = "c", foundedAt = "2026-09-01T00:00:00Z")
        assertEquals(false, CommunitiesViewModel.addedAfterFounding(CommunityRoomMember("a", joinedAt = "2026-09-01T00:00:00Z"), r))
        assertEquals(true, CommunitiesViewModel.addedAfterFounding(CommunityRoomMember("b", joinedAt = "2026-09-03T10:00:00+00:00"), r))
        assertNull(CommunitiesViewModel.addedAfterFounding(CommunityRoomMember("c", joinedAt = null), r))
        assertNull(CommunitiesViewModel.addedAfterFounding(CommunityRoomMember("d", joinedAt = "yesterday"), r))
    }

    @Test
    fun aQuorumsNIsTheFoundingRoster() {
        assertNull(CommunitiesViewModel.protocolFor("founder_only", null, 3), "the node's default is sent as nothing")
        assertEquals("majority", CommunitiesViewModel.protocolFor("majority", null, 3))
        assertEquals("quorum:2/3", CommunitiesViewModel.protocolFor("quorum", 2, 2))
        assertNull(CommunitiesViewModel.protocolFor("quorum", null, 2), "a quorum with no M is not a rule")
    }

    @Test
    fun aPasteIsReadAsWhatWasSent() {
        val env = CommunitiesViewModel.parseEnvelope("""{"change_envelope":{"op":"add","key_id":"k"},"valid":1}""")
        assertEquals("add", env?.get("op")?.toString()?.trim('"'))
        assertEquals("k", CommunitiesViewModel.parseEnvelope("""{"op":"remove","key_id":"k"}""")?.get("key_id")?.toString()?.trim('"'))
        assertNull(CommunitiesViewModel.parseEnvelope("not json"))
        assertNull(CommunitiesViewModel.parseEnvelope("{}"))
        val sig = CommunitiesViewModel.parseSignature("""{"community_id":"c","op":"add","signature":{"signer":"k-ann"}}""")
        assertEquals("""{"signer":"k-ann"}""", sig.toString())
        assertEquals("""{"signer":"k-bo"}""", CommunitiesViewModel.parseSignature("""{"signer":"k-bo"}""").toString())
        assertNull(CommunitiesViewModel.parseSignature("[1,2]"))
    }

    @Test
    fun theRuleSentenceIsChosenByFamily() {
        assertEquals("quorum", protocolFamily("quorum:3/5"))
        assertEquals("founder_only", protocolFamily("founder_only"))
        assertEquals("other", protocolFamily("weighted:x"))
    }

    @Test
    fun tagsUseTheRoomsOwnSuffix() {
        assertEquals("community_row_abc", CommunityTags.row("chat:room:v1:abc"))
        assertEquals("row_community_member_abc_k1", CommunityTags.member("chat:room:v1:abc", "k1"))
    }

    /**
     * `tier: community` is Neighbours and `tier: affiliations` is Communities
     * and Businesses (CohortScope's fold); who is in it is People, the rooms
     * are Chats, and the community itself is on that circle's Rules hub.
     */
    @Test
    fun eachTierLivesInItsOwnCircle() {
        val expected = mapOf(
            NavSurface.CommunityRoster to (Tab.PEOPLE to CohortScope.GLOBAL_COMMUNITIES),
            NavSurface.AffiliationsRoster to (Tab.PEOPLE to CohortScope.GLOBAL_COMMUNITIES),
            NavSurface.CommunityChats to (Tab.CHATS to CohortScope.GLOBAL_COMMUNITIES),
            NavSurface.AffiliationsChats to (Tab.CHATS to CohortScope.GLOBAL_COMMUNITIES),
        )
        for ((surface, where) in expected) {
            val p = CirclesNav.placementOf(surface) ?: error("${surface.id} is not placed")
            assertEquals(where.first, p.tab, surface.id)
            assertEquals(setOf(where.second), p.circles, surface.id)
            assertEquals(false, p.agentOnly, "${surface.id} calls the node only; a bare node must see it")
        }
        assertEquals(CohortScope.GLOBAL_COMMUNITIES.cegScope, "community")
        assertEquals(null, CohortScope.LOCAL_COMMUNITY.cegScope, "no wire token is geographic yet, so no room lands in Local community")
        // The governance half is on the hub that already stands for the circle, not a second Rules card.
        assertEquals(
            listOf(NavSurface.LayerGlobalCommunities, NavSurface.LayerAffiliations),
            CirclesNav.cards(CohortScope.GLOBAL_COMMUNITIES, Tab.RULES, hasAgent = false).take(2),
        )
        assertEquals(listOf(NavSurface.LayerLocalCommunity), CirclesNav.cards(CohortScope.LOCAL_COMMUNITY, Tab.RULES, hasAgent = false).take(1))
        assertEquals(Tab.CHATS, CirclesNav.landingTab(CohortScope.GLOBAL_COMMUNITIES), "the circle opens on its lists")
    }

    @Test
    fun theScreensLightTheirOwnSurfaces() {
        assertEquals(NavSurface.CommunityRoster, screenToSurface(Screen.CommunityRoster))
        assertEquals(NavSurface.AffiliationsRoster, screenToSurface(Screen.AffiliationsRoster))
        assertEquals(NavSurface.CommunityChats, screenToSurface(Screen.CommunityChats))
        assertEquals(NavSurface.AffiliationsChats, screenToSurface(Screen.AffiliationsChats))
    }

    // ── Local community: not available yet, and chat is in Communities (CSD-102 section 1) ──

    @Test
    fun aGeographicRoomIsListedUnderCommunitiesLikeAnyOther() {
        val rooms = listOf(
            room("plain", "community"),
            room("served", "community").copy(cohortSubkind = CommunityRoom.SUBKIND_GEOGRAPHIC),
            room("work", "affiliations"),
        )
        assertEquals(listOf("plain", "served"), CommunitiesViewModel.roomsFor(rooms, "community", includePairs = true).map { it.communityId })
        assertEquals(listOf("work"), CommunitiesViewModel.roomsFor(rooms, "affiliations", includePairs = true).map { it.communityId })
    }

    @Test
    fun aRoomReadsItsSubkindAndAnOlderNodeSendsNone() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val served = json.decodeFromString(
            CommunityRoom.serializer(),
            """{"community_id":"x","tier":"community","cohort_subkind":"geographic"}""",
        )
        assertEquals("geographic", served.cohortSubkind)
        assertNull(json.decodeFromString(CommunityRoom.serializer(), """{"community_id":"x"}""").cohortSubkind)
    }

    @Test
    fun localCommunityHasNoRoomsRosterOrChatsAndOpensOnItsHub() {
        assertNull(CirclesNav.landingTab(CohortScope.LOCAL_COMMUNITY), "the circle opens on its hub in Rules, not on a list")
        assertEquals(emptyList(), CirclesNav.cards(CohortScope.LOCAL_COMMUNITY, Tab.CHATS, hasAgent = false))
        // People is the constituent of every circle (the locked spec, pinned by CirclesNavTest): it holds the person's own
        // Contacts here and nothing else, no local roster.
        assertEquals(listOf(NavSurface.Contacts), CirclesNav.cards(CohortScope.LOCAL_COMMUNITY, Tab.PEOPLE, hasAgent = false))
        assertEquals("nav.empty.local", CirclesNav.emptyKey(CohortScope.LOCAL_COMMUNITY, Tab.CHATS))
        assertEquals("nav.empty.local", CirclesNav.emptyKey(CohortScope.LOCAL_COMMUNITY, Tab.FILES))
    }
}
