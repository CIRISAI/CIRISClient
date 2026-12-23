package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ClientContactRequestsApi
import ai.ciris.mobile.shared.api.ClientContactsApi
import ai.ciris.mobile.shared.api.ContactRequestsApi
import ai.ciris.mobile.shared.api.ContactsApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.models.chat.pairRooms
import ai.ciris.mobile.shared.models.chat.unprovenPairRooms
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.ContactRequestList
import ai.ciris.mobile.shared.models.federation.FederationPeerListResponse
import ai.ciris.mobile.shared.models.federation.InboxInvite
import ai.ciris.mobile.shared.models.federation.withChatsFrom
import ai.ciris.mobile.shared.ui.components.claimedName
import ai.ciris.mobile.shared.ui.screens.inboxFor
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **AN INVITATION THAT ONLY SAYS IT IS FROM A CONTACT IS NEVER SHOWN AS THAT CONTACT** (CIRISClient#646). Anybody can
 * name another person in an invitation; the node says with `inviter_proven` whether it proved them. Every way an
 * invitation reaches a person is held here: People, the groups' inbox (People and Chats), Chats and New chat, and the
 * sources that could notify or link to one.
 */
class UnprovenInviteTest {
    private val node = PersonRequestNode()
    private val client = CIRISApiClient(node.url)
    private val made = mutableListOf<ViewModel>()
    private val anna = Contact(keyId = "anna-key", aliasOverride = "Anna", chatCommunityId = "chat:pair:v1:anna")

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        PersonNames.learn(mapOf("anna-key" to "Anna"))
        node.contacts = """{"contacts":[{"key_id":"anna-key","alias_override":"Anna","contact":true,"chat_community_id":"chat:pair:v1:anna","chat_started":false}],"total":1}"""
    }
    @AfterTest fun tearDown() { stopViewModels(made); node.stop(); PersonNames.learn(emptyMap()); Dispatchers.resetMain() }

    private fun pair(proven: String, person: String = """"claims_to_be":"anna-key"""", group: String = "group-1") =
        """{"proposal_id":"group-1","group_id":"$group","group_kind":"community","group_name":"chat","is_pair_room":true,"proposer_key_id":"room-key",$person$proven}"""
    private fun inbox(vararg rows: String) = 200 to """{"invites":[${rows.joinToString(",")}]}"""

    private suspend fun read(proven: String, person: String = """"claims_to_be":"anna-key""""): InboxInvite {
        node.invites = inbox(pair(proven, person))
        return client.listMyInvites(node.url).invites.single()
    }

    @Test
    fun onlyTrueAndAbsentAreProvenAndNullIsFalse() = runBlocking {
        val named = """"chat_with":"anna-key""""
        assertTrue(read("", named).proven, "a node that does not say is read as today")
        assertTrue(read(""","inviter_proven":true""", named).proven)
        assertFalse(read(""","inviter_proven":false""").proven)
        assertFalse(read(""","inviter_proven":null""").proven, "an explicit null is not the absent member")
        // Even a row that names the person outright gives no path their key.
        val lying = read(""","inviter_proven":null""", named)
        assertNull(lying.chatWith)
        assertNull(lying.proposerKeyId)
        assertNull(claimedName(lying), "only claims_to_be names whom it says it is")
        assertEquals("Anna", claimedName(read(""","inviter_proven":false""")))
        assertNull(claimedName(read(""","inviter_proven":false""", """"claims_to_be":null""")))
        assertNull(claimedName(read(""","inviter_proven":false""", """"claims_to_be":"urn:ietf:params:oauth:ckt:sha-256:zzz"""")), "a key is not a name")
    }

    private fun people(): ContactsViewModel {
        val real = ClientContactsApi(client)
        val api = object : ContactsApi by real { override suspend fun listPeers() = FederationPeerListResponse() }
        return ContactsViewModel(client, { node.url }, api).also { made += it }
    }

    @Test
    fun peopleNeverPutsItOnTheContactsRow() = runBlocking {
        // By the claim, by an outright chat_with, and by the contact's own derived room id.
        node.invites = inbox(
            pair(""","inviter_proven":null"""),
            pair(""","inviter_proven":false""", """"chat_with":"anna-key""""),
            pair(""","inviter_proven":false""", group = "chat:pair:v1:anna"),
        )
        val vm = people()
        vm.load().join()
        assertEquals(1, vm.contacts.value.size)
        assertTrue(vm.pairInvites.value.isEmpty(), "not on her row after the first read")
        vm.poll()
        delay(300)
        assertTrue(vm.pairInvites.value.isEmpty(), "nor after the quiet one")
        // The same invitation, proven, is hers.
        node.invites = inbox(pair(""","inviter_proven":true""", """"chat_with":"anna-key""""))
        vm.poll()
        awaitThat("the proven one on her row") { "anna-key" in vm.pairInvites.value }
    }

    @Test
    fun itStandsApartWithItsOwnConfirmAndIsAnsweredByItsOwnRoute() = runBlocking {
        // csd-case: CSD-109 unproven=ok
        // csd-case: CSD-109 accept_unproven=done
        // csd-case: CSD-109 result=unproven_accepted
        node.invites = inbox(pair(""","inviter_proven":null"""))
        val real = ClientContactRequestsApi(client)
        val api = object : ContactRequestsApi by real { override suspend fun list(nodeUrl: String) = ContactRequestList() }
        val vm = ContactRequestsViewModel(api, { node.url }).also { made += it }
        vm.load()
        awaitThat("the row") { vm.unproven.value.size == 1 }
        val inv = vm.unproven.value.single()
        vm.requestUnproven(inv, accept = true)
        delay(200)
        assertTrue(node.answers.isEmpty(), "nothing is sent before the confirm")
        assertNotNull(vm.askingUnproven.value)
        vm.confirmUnproven()
        awaitThat("the answer") { node.answers.isNotEmpty() }
        assertEquals(listOf("/v1/self/invites/group-1/accept"), node.answers.toList())
        assertTrue(node.chats.isEmpty(), "never by POST /v1/chat, which names the person")
        awaitThat("the notice") { vm.notice.value == ContactRequestNotice.UNPROVEN_ACCEPTED }

        // Proven while the sheet is open: it is her invitation now, on her row, and this sheet closes.
        vm.requestUnproven(inv, accept = true)
        node.invites = inbox(pair(""","inviter_proven":true""", """"chat_with":"anna-key""""))
        vm.load()
        awaitThat("the sheet to close") { vm.askingUnproven.value == null && vm.unproven.value.isEmpty() }
    }

    @Test
    fun anAnswerTheNodeRefusesOrNeverGivesIsSaidAndTheRowStays() = runBlocking {
        // csd-case: CSD-109 accept_unproven=refused
        // csd-case: CSD-109 decline_unproven=refused
        // csd-case: CSD-109 result=unproven_refused
        // csd-case: CSD-109 accept_unproven=failed
        // csd-case: CSD-109 decline_unproven=failed
        // csd-case: CSD-109 result=unproven_failed
        // csd-case: CSD-109 decline_unproven=done
        // csd-case: CSD-109 result=unproven_declined
        // csd-case: CSD-109 unproven=failed
        val inv = InboxInvite(proposalId = "p", isPairRoom = true, inviterProven = null, claimsToBe = "anna-key")
        var throws: Exception? = null
        var readFails = false
        val api = object : ContactRequestsApi by ClientContactRequestsApi(client) {
            override suspend fun list(nodeUrl: String) = ContactRequestList()
            override suspend fun unproven(nodeUrl: String) = if (readFails) throw RuntimeException("no route") else listOf(inv)
            override suspend fun answerUnproven(nodeUrl: String, proposalId: String, accept: Boolean) { throws?.let { throw it } }
        }
        val vm = ContactRequestsViewModel(api, { node.url }).also { made += it }
        vm.load()
        assertEquals(listOf(inv), vm.unproven.value)
        for (accept in listOf(true, false)) {
            throws = NodeRefusal("membership.expired", null, 410)
            vm.requestUnproven(inv, accept); vm.confirmUnproven()
            assertEquals("membership.expired", vm.refusal.value?.reasonId)
            throws = RuntimeException("timeout")
            vm.requestUnproven(inv, accept); vm.confirmUnproven()
            assertNull(vm.refusal.value!!.reasonId, "no answer is not one of the node's reasons")
            assertNull(vm.notice.value)
        }
        // A read that fails keeps the row: it is never taken for "nothing waits".
        readFails = true
        vm.load()
        assertEquals(listOf(inv), vm.unproven.value)
        throws = null
        vm.requestUnproven(inv, accept = false); vm.confirmUnproven()
        assertEquals(ContactRequestNotice.UNPROVEN_DECLINED, vm.notice.value)
    }

    @Test
    fun aGroupsInvitationNamesNobodyItCannotProve() = runBlocking {
        node.invites = 200 to """{"invites":[{"proposal_id":"g","group_id":"g","group_kind":"community","group_name":"Garden","proposer_key_id":"anna-key","claims_to_be":"anna-key","inviter_proven":false}]}"""
        val all = client.listMyInvites(node.url)
        val row = inboxFor(all.invites, InboxInvite.KIND_COMMUNITY).single()
        assertNull(row.proposerKeyId, "the inbox on People and Chats has no key to look her name up by")
        assertTrue(all.pairRooms.isEmpty() && all.unprovenPairRooms.isEmpty())
    }

    @Test
    fun aRoomFromItIsNotHerChatUntilItIsProvenAndThenItIs() = runBlocking {
        fun rooms(member: String) = """{"communities":[{"community_id":"group-1","name":"chat","display_name":"Anna","member_count":2,"members":[{"key_id":"m1","person":"anna-key","display_name":"Anna"}],$member}],"total":1}"""
        node.rooms = rooms(""""is_pair_room":true,"chat_with":"anna-key","inviter_proven":null""")
        val claimed = client.listCommunities(node.url).communities
        // Chats: no contact, no name, and New chat does not take it for the chat with her.
        assertNull(CommunitiesViewModel.chatContact(claimed.single(), listOf(anna.copy(chatCommunityId = "group-1"))))
        assertNull(CommunitiesViewModel.chatRowTitle(claimed.single(), null))
        assertNull(ChatsList.chatWith(anna, claimed, listOf(anna)))
        val row = ChatsList.roomRows(claimed, listOf(anna), null, "Nobody named", "Room").single()
        assertNull(row.contact)
        assertFalse("Anna" in row.title)
        assertNull(listOf(anna.copy(chatStarted = null, chatCommunityId = "group-1")).withChatsFrom(claimed).single().chatStarted)
        // The next read says it is proven: the same room is hers.
        node.rooms = rooms(""""is_pair_room":true,"chat_with":"anna-key"""")
        assertEquals("anna-key", ChatsList.chatWith(anna, client.listCommunities(node.url).communities, listOf(anna))?.chatWith)
    }

    @Test
    fun aStrangersInvitationInHerNameDoesNotStopARequestToHer() = runBlocking {
        node.invites = inbox(pair(""","inviter_proven":null"""), pair(""","inviter_proven":false""", """"chat_with":"anna-key""""))
        val opens = ContactOpens(invitedBy = { n, c, r -> client.listMyInvites(n).waitsFrom(c, r) }) { n, c, id -> client.startChat(c, n, id) }.also { made += it }
        // From her row's Try again or an add (nobody pressed Open chat), and from the chat itself.
        opens.open(node.url, "anna-key", OpenWhy.ADD)
        assertEquals(listOf("anna-key"), node.chats.map { it.contact })
        val chat = UserChatViewModel(client, { node.url }, opens = opens).also { made += it }
        chat.enter("", "anna-key")
        awaitThat("her chat") { chat.community.value?.communityId == "room-anna-key" }
        assertEquals(2, node.chats.size)
        assertTrue(node.answers.isEmpty(), "the stranger's invitation is neither accepted nor declined")
        assertEquals(2, client.listMyInvites(node.url).unprovenPairRooms.size, "and still waits, apart")
        // Her own, proven, still waits for its sheet when nobody pressed Open chat.
        node.invites = inbox(pair(""","inviter_proven":true""", """"chat_with":"anna-key""""))
        assertEquals(OpenOutcome.Dropped, opens.open(node.url, "anna-key", OpenWhy.ADD))
        assertEquals(2, node.chats.size)
    }

    @Test
    fun aClaimInAStrangersWordsIsShownPlainAndMatchesNobody() = runBlocking {
        fun said(claim: String) = claimedName(InboxInvite(proposalId = "p", isPairRoom = true, inviterProven = false, claimsToBe = claim))
        // One line, no control or direction characters, no hidden ones, sixty at most.
        assertEquals("Anna Lee", said("  Anna\r\n\tLee\u0000\u0007 "))
        assertEquals("Annagnp.exe", said("Anna\u202Egnp.exe\u2066\u2069\u200F\u061C"))
        assertEquals("Anna", said("An\u200Bna\uFEFF\uDB40\uDC41"))
        assertEquals("One Two", said("One\u2028Two"))
        assertEquals("\u0646\u0645\u06CC\u200C\u062F\u0627\u0646\u0645", said("\u0646\u0645\u06CC\u200C\u062F\u0627\u0646\u0645"), "a joiner a script needs stays")
        val long = said("word ".repeat(40))!!
        assertTrue(long.length <= 60 && long.startsWith("word word"))
        val emoji = said("a " + "\uD83D\uDE00".repeat(20) + " " + "\uD83D\uDE00".repeat(20))!!
        assertTrue(emoji.length <= 60 && !emoji.last().isHighSurrogate(), "never half a character")
        assertNull(said("\u202E\u200B \n"))
        assertNull(said("x".repeat(43)), "a key with no name here is not a name")

        // A name chosen to read like a contact's is words: it finds no contact on any path.
        node.invites = inbox(pair(""","inviter_proven":false""", """"claims_to_be":"Anna""""))
        val invites = client.listMyInvites(node.url)
        assertEquals("Anna", claimedName(invites.invites.single()))
        assertFalse(invites.waitsFrom("anna-key", null) || invites.waitsFrom("Anna", null))
        val vm = people()
        vm.load().join()
        assertTrue(vm.pairInvites.value.isEmpty())
        assertEquals(1, invites.unprovenPairRooms.size)
        // The key is looked up as a key, and only so.
        PersonNames.learn(mapOf("anna-key" to "Anna", "bo-key" to "anna-key-2"))
        assertEquals("Anna", said("anna-key"))
        assertEquals("anna-key-2", said("anna-key-2"), "a contact's NAME is never looked up as a key")
    }

    @Test
    fun anotherRoomForTheSamePersonCarriesNothingOver() = runBlocking {
        val chat = UserChatViewModel(client, { node.url }).also { made += it }
        node.answer = { c, n -> 200 to if (n == 1) """{"community_id":"room-old","member_key_ids":["me"],"state":"invited"}""" else PersonRequestNode.room(c) }
        chat.enter("room-old", "anna-key")
        awaitThat("the first room") { chat.community.value?.communityId == "room-old" }
        chat.setDraft("for the old room")
        chat.recheck()
        awaitThat("the other room") { chat.community.value?.communityId == "room-anna-key" }
        assertEquals("", chat.draft.value, "a draft belongs to the room it was written in")
    }

    /**
     * THE SOURCES THAT READ AN INVITATION, by name. A notification, a deep link or a new screen that starts to read one
     * fails here until it is held to the rule above; and only the model and the one that words it may read what an unproven one claims.
     */
    @Test
    fun nothingElseReadsAnInvitationOrItsClaim() {
        val roots = listOf("src/commonMain", "src/androidMain", "src/iosMain", "src/desktopMain", "src/wasmJsMain", "../androidApp/src/main", "../desktopApp/src/main", "../iosApp/iosApp").map(::File)
        val files = roots.filter { it.exists() }.flatMap { r -> r.walkTopDown().filter { it.extension == "kt" || it.extension == "swift" }.toList() }
        assertTrue(files.size > 300, "the scan read only ${files.size} files")
        fun naming(rx: String) = files.filter { Regex(rx).containsMatchIn(it.readText()) }.map { it.name }.toSet()
        assertEquals(
            setOf("MembershipInvite.kt", "UnprovenInviter.kt"), naming("claimedChatWith|claimedProposerKeyId|claimsToBe"),
        )
        assertEquals(
            setOf(
                // the wire and the model
                "MembershipInvite.kt", "CommunityRoom.kt", "UserChat.kt", "CIRISApiClient.kt", "ContactsApi.kt", "MembershipInvitesApi.kt", "ContactRequestsApi.kt", "ContactRequest.kt",
                // People's rows (proven only), the unproven ones apart, the groups' inbox and its hubs, and the guard
                "ContactsViewModel.kt", "ContactRequestsViewModel.kt", "ContactRequestsSection.kt", "UnprovenInviter.kt",
                "InvitationsViewModel.kt", "InvitesSupport.kt", "InvitesScreens.kt", "HouseholdsScreen.kt", "CommunitiesScreens.kt", "ChatsScreen.kt",
                "ContactOpens.kt", "CIRISApp.kt",
            ),
            naming("InboxInvite|InviteInbox|listMyInvites"),
        )
    }
}
