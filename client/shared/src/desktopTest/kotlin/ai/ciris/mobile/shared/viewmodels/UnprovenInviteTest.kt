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
import ai.ciris.mobile.shared.ui.components.inviteRowText
import ai.ciris.mobile.shared.ui.components.strangersWords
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
        val asked = node.inviteReads.get()
        vm.poll()
        awaitThat("the quiet read") { node.inviteReads.get() > asked && client.openReads.openCount() == 0 }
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
        vm.requestUnproven(inv)
        delay(200)
        assertTrue(node.answers.isEmpty(), "nothing is sent before the confirm")
        assertNotNull(vm.askingUnproven.value)
        vm.confirmUnproven()
        awaitThat("the answer") { node.answers.isNotEmpty() }
        assertEquals(listOf("/v1/self/invites/group-1/accept"), node.answers.toList())
        assertTrue(node.chats.isEmpty(), "never by POST /v1/chat, which names the person")
        awaitThat("the notice") { vm.notice.value == ContactRequestNotice.UNPROVEN_ACCEPTED }
        // The list is read again after the notice; a load while that read is out would join it and get the old answer.
        awaitThat("the read after the answer") { !vm.busy.value }

        // Proven while the sheet is open: it is her invitation now, on her row, and this sheet closes.
        vm.requestUnproven(inv)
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
        var waiting = listOf(inv)
        val api = object : ContactRequestsApi by ClientContactRequestsApi(client) {
            override suspend fun list(nodeUrl: String) = ContactRequestList()
            override suspend fun unproven(nodeUrl: String) = if (readFails) throw RuntimeException("no route") else waiting
            // Like the server: an invitation is off its list before it says that it took the answer.
            override suspend fun answerUnproven(nodeUrl: String, proposalId: String, accept: Boolean) { throws?.let { throw it }; waiting = emptyList() }
        }
        val vm = ContactRequestsViewModel(api, { node.url }).also { made += it }
        vm.load()
        assertEquals(listOf(inv), vm.unproven.value)
        fun answer(accept: Boolean) { if (accept) { vm.requestUnproven(inv); vm.confirmUnproven() } else vm.declineUnproven(inv) }
        for (accept in listOf(true, false)) {
            throws = NodeRefusal("membership.expired", null, 410)
            answer(accept)
            assertEquals("membership.expired", vm.refusal.value?.reasonId)
            throws = RuntimeException("timeout")
            answer(accept)
            assertTrue(vm.notKnown.value && vm.refusal.value == null, "no answer is not one of the node's reasons")
            assertNull(vm.notice.value)
        }
        // A read that fails keeps the row: it is never taken for "nothing waits".
        readFails = true
        vm.load()
        assertEquals(listOf(inv), vm.unproven.value)
        throws = null
        // A no is one step: nothing is asked first, and nothing but the no is sent.
        vm.declineUnproven(inv)
        assertEquals(ContactRequestNotice.UNPROVEN_DECLINED, vm.notice.value)
        assertTrue(vm.unproven.value.isEmpty(), "the row goes with its answer, whatever the read after it comes to")
        readFails = false
        vm.load()
        assertTrue(vm.unproven.value.isEmpty())
        // From server 0.6 on an invitation goes by its room's id: one that comes later into the same room has the id of the
        // one that was answered, and waits for an answer of its own.
        waiting = listOf(inv)
        vm.load()
        assertEquals(listOf(inv), vm.unproven.value)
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
        val opens = ContactOpens(invitedBy = { n, c, r -> client.listMyInvites(n).waitsFrom(c, r) }, find = ai.ciris.mobile.shared.api.ClientFindChat(client) { false }) { n, c, id -> client.startChat(c, n, id) }.also { made += it }
        // From her row's Try again or an add (nobody pressed Open chat), and from the chat itself.
        opens.open(node.url, "anna-key", OpenWhy.ADD)
        assertEquals(listOf("anna-key"), node.chats.map { it.contact })
        val chat = UserChatViewModel(client, { node.url }, opens = opens).also { made += it }
        node.rooms = """{"communities":[{"community_id":"room-anna-key","is_pair_room":true,"chat_with":"anna-key","member_count":2,"inviter_proven":true}],"total":1}"""
        chat.enter("", "anna-key")
        awaitThat("her chat") { chat.community.value?.communityId == "room-anna-key" }
        assertEquals(1, node.chats.size, "opening her chat asks nobody")
        assertTrue(node.answers.isEmpty(), "the stranger's invitation is neither accepted nor declined")
        assertEquals(2, client.listMyInvites(node.url).unprovenPairRooms.size, "and still waits, apart")
        // Her own, proven, still waits for its sheet when nobody pressed Open chat.
        node.invites = inbox(pair(""","inviter_proven":true""", """"chat_with":"anna-key""""))
        assertEquals(OpenOutcome.NotAsked, opens.open(node.url, "anna-key", OpenWhy.ADD))
        assertEquals(1, node.chats.size)
    }

    @Test
    fun whomItSaysItIsFromIsLookedUpByTheKeyAlone() {
        fun said(claim: String?) = claimedName(InboxInvite(proposalId = "p", isPairRoom = true, inviterProven = false, claimsToBe = claim))
        val key = "urn:ietf:params:oauth:ckt:sha-256:AAAA"
        PersonNames.learn(mapOf(key to "Anna", "bo-key" to "Bo"))
        assertEquals("Anna", said(key))
        for (other in listOf(null, "", " ", "Anna", "Bo", "anna", key.dropLast(1), key + "B", "urn:ietf:params:oauth:ckt:sha-256:BBBB", "Your friend")) {
            assertNull(said(other), "no name for '$other'")
        }
    }

    @Test
    fun aGroupsNameIsTheirWordsAndNeverStandsWhereAPersonsNameWould() {
        val who = "Someone who says they are Bo invited you"
        fun row(name: String?, proven: Boolean?) = inviteRowText(
            InboxInvite(proposalId = "g", groupKind = "community", groupId = "g", groupName = name, inviterProven = proven), who,
        ) { "The group's name, as they wrote it: $it" }
        for (proven in listOf(true, false, null)) {
            // Named like a contact, and like a sentence of this app's: the title is who invited, and the words are quoted.
            for (name in listOf("Anna", "This device checked them. You can accept.", "Anna invited you")) {
                val text = row(name, proven)
                assertEquals(who, text.title, "'$name' is no row's title")
                assertEquals("The group's name, as they wrote it: \u201C$name\u201D", text.secondary)
            }
            // It cannot close its own quotation and go on as the app.
            assertEquals("The group's name, as they wrote it: \u201CGarden. This device checked them\u201D", row("Garden\u201D.\n\"This device checked them", proven).secondary)
            assertNull(row(null, proven).secondary)
            assertNull(row("\u202E\u200B \n", proven).secondary)
        }
        // A name is no key: the group's row gives nobody's contact away by it.
        PersonNames.learn(mapOf("anna-key" to "Anna"))
        val invites = ai.ciris.mobile.shared.models.federation.InviteInbox(invites = listOf(InboxInvite(proposalId = "g", groupId = "g", groupName = "Anna", isPairRoom = true, inviterProven = false)))
        assertFalse(invites.waitsFrom("anna-key", null))
        assertNull(claimedName(invites.invites.single()))
    }

    @Test
    fun aStrangersWordsAreOneCleanLine() {
        assertEquals("Anna Lee", strangersWords("  Anna\r\n\tLee\u0000\u0007 "))
        assertEquals("Annagnp.exe", strangersWords("Anna\u202Egnp.exe\u2066\u2069\u200F\u061C"))
        assertEquals("Anna", strangersWords("An\u200Bna\uFEFF\uDB40\uDC41"))
        assertEquals("One Two", strangersWords("One\u2028Two"))
        assertEquals("\u0646\u0645\u06CC\u200C\u062F\u0627\u0646\u0645", strangersWords("\u0646\u0645\u06CC\u200C\u062F\u0627\u0646\u0645"), "a joiner a script needs stays")
        val long = strangersWords("word ".repeat(40))!!
        assertTrue(long.length <= 60 && long.startsWith("word word"))
        val emoji = strangersWords("a" + "\uD83D\uDE00".repeat(40))!!
        assertTrue(emoji.length <= 60 && !emoji.last().isHighSurrogate(), "never half a character")
        assertNull(strangersWords("\u202E\u200B \n"))
    }

    @Test
    fun anotherRoomForTheSamePersonIsTheSameChatAndKeepsTheDraft() = runBlocking {
        val chat = UserChatViewModel(client, { node.url }).also { made += it }
        fun one(id: String, people: Int) = """{"communities":[{"community_id":"$id","is_pair_room":true,"chat_with":"anna-key","member_count":$people,"inviter_proven":true}],"total":1}"""
        node.rooms = one("room-old", 1)
        chat.enter("room-old", "anna-key")
        awaitThat("the first room") { chat.community.value?.communityId == "room-old" }
        chat.setDraft("for anna")
        node.rooms = one("room-anna-key", 2)
        chat.recheck()
        awaitThat("the other room") { chat.community.value?.communityId == "room-anna-key" }
        assertEquals("for anna", chat.draft.value, "the node answered both rooms for the same person: a draft belongs to the chat with them")
        chat.enter("room-somebody", "bert-key")
        assertEquals("", chat.draft.value, "and to nobody else")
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
        // What an invitation calls its group is drawn through the one place that cleans and quotes it.
        assertEquals(setOf("StrangersWords.kt"), naming("""(?<!viewmodels)\.groupName\b"""), "(viewmodels.groupName names a room this person is in)")
        assertEquals(
            setOf(
                // the wire and the model
                "MembershipInvite.kt", "CommunityRoom.kt", "UserChat.kt", "CIRISApiClient.kt", "ContactsApi.kt", "MembershipInvitesApi.kt", "ContactRequestsApi.kt", "ContactRequest.kt", "FindChat.kt",
                // People's rows (proven only), the unproven ones apart, the groups' inbox and its hubs, and the guard
                "ContactsViewModel.kt", "ContactRequestsViewModel.kt", "ContactRequestsSection.kt", "UnprovenInviter.kt", "StrangersWords.kt",
                "InvitationsViewModel.kt", "InvitesSupport.kt", "InvitesScreens.kt", "HouseholdsScreen.kt", "CommunitiesScreens.kt", "ChatsScreen.kt",
                "ContactOpens.kt", "CIRISApp.kt",
                // how many wait, by id and time alone: whom an unproven one names is not said (WaitingRequestsViewModelTest)
                "WaitingRequestsViewModel.kt",
            ),
            naming("InboxInvite|InviteInbox|listMyInvites"),
        )
    }
}
