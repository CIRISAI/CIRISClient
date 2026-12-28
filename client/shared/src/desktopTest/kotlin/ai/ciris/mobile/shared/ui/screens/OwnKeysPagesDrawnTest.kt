package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.AddDeviceOwnerApi
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.SelfDevicesApi
import ai.ciris.mobile.shared.api.SelfRosterApi
import ai.ciris.mobile.shared.models.SignInMethod
import ai.ciris.mobile.shared.models.federation.AddDeviceList
import ai.ciris.mobile.shared.models.federation.AssociateResponse
import ai.ciris.mobile.shared.models.federation.CloseAddDeviceResponse
import ai.ciris.mobile.shared.models.federation.ConfirmAddDeviceResponse
import ai.ciris.mobile.shared.models.federation.DenyAddDeviceResponse
import ai.ciris.mobile.shared.models.federation.LabelOccurrenceResponse
import ai.ciris.mobile.shared.models.federation.OpenAddDeviceResponse
import ai.ciris.mobile.shared.models.federation.OwnedNodeDto
import ai.ciris.mobile.shared.models.federation.OwnedNodesDto
import ai.ciris.mobile.shared.models.federation.ReleaseNodeResponse
import ai.ciris.mobile.shared.models.federation.RevokeOccurrenceResponse
import ai.ciris.mobile.shared.models.federation.RosterAnswerResponse
import ai.ciris.mobile.shared.models.federation.RosterProposalsResponse
import ai.ciris.mobile.shared.models.federation.SelfOccurrence
import ai.ciris.mobile.shared.models.federation.SelfOccurrencesResponse
import ai.ciris.mobile.shared.viewmodels.ApproveDeviceViewModel
import ai.ciris.mobile.shared.viewmodels.IdentityManagementViewModel
import ai.ciris.mobile.shared.viewmodels.SelfRosterViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **My keys (CSD-037) and AI assistants you own (CSD-132), drawn**: what a person reads when the list is empty, partial
 * or didn't come, that nothing is made known before a yes, and that a lost answer is said as that.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OwnKeysPagesDrawnTest {

    private val made = mutableListOf<ViewModel>()

    @BeforeTest
    fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined) }

    @AfterTest
    fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private class Device : SelfDevicesApi {
        var owner: String? = "mira"
        var ownedError: Throwable? = null
        var nodes = listOf(OwnedNodeDto("desk", label = "Study", announced = false, agents = listOf("scout")))
        var ownedReads = 0
        var roster: suspend () -> SelfOccurrencesResponse = { listing(row("laptop"), row("phone", "Mira's phone")) }
        var rosterReads = 0
        var act: suspend () -> Unit = {}
        val acts = mutableListOf<String>()

        override suspend fun ownedNodes(): OwnedNodesDto {
            ownedReads += 1
            ownedError?.let { throw it }
            return OwnedNodesDto(owner = owner, nodes = nodes)
        }
        override suspend fun occurrences(identityKeyId: String): SelfOccurrencesResponse { rosterReads += 1; return roster() }
        override suspend fun labelOccurrence(occurrenceKeyId: String, label: String): LabelOccurrenceResponse {
            acts += "label $occurrenceKeyId $label"; act()
            return LabelOccurrenceResponse(occurrenceKeyId, label, "a")
        }
        override suspend fun announceNode(nodeKeyId: String) { acts += "announce $nodeKeyId"; act() }
        override suspend fun revokeOccurrence(identityKeyId: String, occurrenceKeyId: String, reason: String?, forceSelf: Boolean): RevokeOccurrenceResponse {
            acts += "revoke $occurrenceKeyId"; act()
            return RevokeOccurrenceResponse(identityKeyId = identityKeyId, occurrenceKeyId = occurrenceKeyId, revoked = true)
        }
        override suspend fun releaseNode(nodeKeyId: String, forceSelf: Boolean): ReleaseNodeResponse = error("not asked")
        override suspend fun associate(sourceDir: String, device: String?): AssociateResponse {
            acts += "associate $sourceDir"; act()
            return AssociateResponse()
        }
    }

    private object NoWindow : AddDeviceOwnerApi {
        override suspend fun open(seconds: Long?): OpenAddDeviceResponse = error("not asked")
        override suspend fun list() = AddDeviceList()
        override suspend fun close(): CloseAddDeviceResponse = error("not asked")
        override suspend fun confirm(link: Long): ConfirmAddDeviceResponse = error("not asked")
        override suspend fun deny(link: Long): DenyAddDeviceResponse = error("not asked")
    }

    private object NoChanges : SelfRosterApi {
        override suspend fun proposals() = RosterProposalsResponse(identityKeyId = "mira")
        override suspend fun assent(proposalId: String): RosterAnswerResponse = error("not asked")
        override suspend fun objectTo(proposalId: String): RosterAnswerResponse = error("not asked")
    }

    private fun vm(device: Device) =
        IdentityManagementViewModel(CIRISApiClient(baseUrl = "http://127.0.0.1:9"), "http://127.0.0.1:9", device).also { made += it }

    private fun <T> myKeys(
        device: Device, vm: IdentityManagementViewModel = vm(device), signedInWith: SignInMethod? = null, words: Boolean = false,
        inHand: ai.ciris.mobile.shared.ui.shell.InHand = ai.ciris.mobile.shared.ui.shell.InHand.Connected, read: TaggedPage.() -> T,
    ): T {
        val approve = ApproveDeviceViewModel(NoWindow).also { made += it }
        val changes = SelfRosterViewModel(NoChanges).also { made += it }
        return TaggedPage.of(words = words, content = {
            IdentityManagementScreen(
                viewModel = vm, approveDeviceViewModel = approve, selfRosterViewModel = changes,
                onBack = {}, onLogout = {}, signInMethod = signedInWith, inHand = inHand,
            )
        }, read = read)
    }

    private fun <T> assistants(device: Device, vm: IdentityManagementViewModel = vm(device), words: Boolean = false, read: TaggedPage.() -> T): T =
        TaggedPage.of(words = words, content = { OwnedAgentsScreen(viewModel = vm, onClaim = {}, onVerify = {}) }, read = read)

    private val keys = "state_identity_management_keys"

    /** Under the strip that names the other device it said "Signed in on this device". */
    @Test
    fun at_another_device_the_sign_in_is_said_of_that_one() {
        val device = Device()
        myKeys(device, signedInWith = SignInMethod.PASSWORD, words = true, inHand = ai.ciris.mobile.shared.ui.shell.InHand.Elsewhere("Study") {}) {
            val said = tags["identity_signed_in_as"].orEmpty()
            assertTrue(said.startsWith("Signed in on Study as ") && "this device" !in said, said)
        }
        myKeys(device, signedInWith = SignInMethod.PASSWORD, words = true) { assertTrue(tags["identity_signed_in_as"].orEmpty().startsWith("Signed in on this device as ")) }
    }

    // ── My keys: the list ───────────────────────────────────────────────────────────────────────────────────────

    // csd-case: CSD-037 roster=ok
    @Test
    fun opening_my_keys_reads_and_draws_the_rows_of_the_owner() {
        val device = Device()
        val vm = vm(device)
        val before = device.rosterReads
        myKeys(device, vm) {
            assertTrue(device.rosterReads > before, "opening reads; the answer from the app's start is not what is drawn")
            assertEquals("populated", tags[keys])
            assertTrue("identity_row_laptop" in this)
            assertFalse("identity_error" in this)
        }
    }

    @Test
    fun a_list_with_no_rows_is_the_devices_answer_and_not_a_failure() = myKeys(Device().apply { roster = { listing() } }) {
        assertEquals("empty", tags[keys])
        assertTrue("${keys}__empty" in this)
        assertEquals("", tags["${keys}__empty"].orEmpty(), "nothing is said of a list that isn't there")
        assertFalse("${keys}__error" in this)
        assertFalse("identity_error" in this)
    }

    // csd-case: CSD-037 roster=failed
    @Test
    fun a_list_that_did_not_come_says_so_without_the_exceptions_words() =
        myKeys(Device().apply { roster = { throw IOException("Connection reset by 10.0.0.7:4243") } }) {
            assertEquals("error", tags[keys])
            assertEquals("mobile.identity_roster_unreadable", tags["${keys}__error"])
            assertEquals("mobile.state_read_failed\nmobile.state_read_failed_body", tags["identity_error"])
        }

    @Test
    fun a_second_read_that_is_out_draws_loading_and_never_the_old_rows() {
        val device = Device()
        val vm = vm(device)
        myKeys(device, vm) {
            assertTrue("identity_row_laptop" in this)
            val out = CompletableDeferred<Unit>()
            device.roster = { out.await(); throw IOException("gone") }
            press("btn_identity_refresh")
            assertEquals("loading", tags[keys])
            assertTrue("${keys}__loading" in this)
            assertFalse("identity_row_laptop" in this)
            out.complete(Unit)
            settle()
            assertEquals("error", tags[keys])
            assertFalse("identity_row_laptop" in this)
        }
    }

    // csd-case: CSD-037 owned=failed
    @Test
    fun without_an_owner_the_page_says_which_and_shows_no_key() {
        val cases = listOf(
            Device().apply { owner = null } to "mobile.identity_no_owner",
            Device().apply { ownedError = IOException("gone") } to "mobile.owned_nodes_read_failed\nmobile.owned_nodes_read_failed_body",
        )
        cases.forEach { (device, says) ->
            myKeys(device) {
                assertEquals("idle", tags[keys], says)
                assertEquals(says, tags["identity_error"])
                assertEquals(null, tags["identity_self_key_id"], "$says: this device's own key is not a person's")
                assertFalse("${keys}__empty" in this, "$says: nobody's keys were asked for")
                assertEquals("mobile.settings_authentication_unknown", tags["identity_signed_in_as"], "$says: no ID is named, and nobody is sent to sign in")
            }
        }
    }

    /** The owner isn't known and the person is signed in all the same: the line above Sign out says that, and how where that is known. */
    @Test
    fun without_an_owner_this_device_says_only_how_the_person_signed_in() {
        val reads = listOf<Device.() -> Unit>({ owner = null }, { ownedError = IOException("gone") }, { ownedError = NodeRefusal("auth.loopback_only", "english", 403) })
        val ways = mapOf(
            null to "You are signed in on this device.",
            SignInMethod.PASSWORD to "You signed in with a password on this device.",
            SignInMethod.GOOGLE to "Signed in with Google",
            SignInMethod.APPLE to "Signed in with Apple",
        )
        for (read in reads) for ((way, says) in ways) {
            myKeys(Device().apply(read), signedInWith = way, words = true) { assertEquals(says, tags["identity_signed_in_as"]) }
        }
        myKeys(Device(), signedInWith = SignInMethod.PASSWORD, words = true) {
            assertEquals("Signed in on this device as mira with a password", tags["identity_signed_in_as"])
        }
    }

    /** The device names no owner for an owner without a federation ID too, and when it couldn't read who owns it: only what is known is said. */
    @Test
    fun a_device_that_names_no_owner_is_not_said_to_have_none() = myKeys(Device().apply { owner = null }, words = true) {
        assertEquals("No federation ID is known to own this device, so there are no keys to show.", tags["identity_error"])
    }

    @Test
    fun what_anyone_may_see_is_said_to_be_that() {
        val device = Device().apply { roster = { listing(row("laptop")).copy(audience = "public") } }
        myKeys(device) {
            assertEquals("mobile.identity_roster_public_note", tags["txt_identity_management_public_note"])
            assertTrue("identity_row_laptop" in this)
            assertFalse(canPress("btn_identity_label_laptop"), "a name takes the owner's own session")
            assertFalse(canPress("btn_identity_revoke_laptop"))
            assertEquals("mobile.identity_name_not_shown", tags["identity_label_laptop"], "no name was sent, which says nothing about the device")
        }
        myKeys(Device().apply { roster = { listing(row("laptop")).copy(audience = "owner") } }) {
            assertFalse("txt_identity_management_public_note" in this)
            assertTrue(canPress("btn_identity_label_laptop"))
            assertEquals("mobile.device_unnamed_title", tags["identity_label_laptop"])
        }
    }

    // ── My keys: acts ───────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun a_revoke_without_an_answer_is_not_drawn_as_a_refusal() {
        val device = Device().apply { act = { throw IOException("Connection reset by 10.0.0.7:4243") } }
        myKeys(device) {
            val reads = device.rosterReads
            press("btn_identity_revoke_phone")
            assertTrue(device.acts.isEmpty(), "asked first")
            press("btn_identity_revoke_confirm")
            assertEquals("mobile.identity_revoke_no_answer", tags["identity_revoke_message"])
            assertEquals(listOf("revoke phone"), device.acts)
            assertEquals(reads + 1, device.rosterReads, "the list is read again")
        }
    }

    /** What an act of the last visit came to isn't this visit's; the answer to one that is still out is. */
    @Test
    fun a_refused_associate_goes_with_the_visit_that_asked_for_it() {
        val device = Device().apply { act = { throw NodeRefusal("self.portable_occurrence_awaits_persist", "english", 501) } }
        val vm = vm(device)
        fun TaggedPage.associate() { type("input_identity_associate_dir", "/media/stick"); press("btn_identity_associate_dir") }
        myKeys(device, vm) { associate(); assertTrue("txt_identity_associate_refusal" in this, "drawn: ${tags.keys.sorted()}") }
        myKeys(device, vm) { assertFalse("txt_identity_associate_refusal" in this, "the page opens with nothing said") }

        val out = CompletableDeferred<Unit>()
        device.act = { out.await(); throw NodeRefusal("self.portable_occurrence_awaits_persist", "english", 501) }
        myKeys(device, vm) { associate() }
        myKeys(device, vm) {
            assertFalse("txt_identity_associate_refusal" in this)
            out.complete(Unit)
            settle()
            assertTrue("txt_identity_associate_refusal" in this)
        }
        assertEquals(2, device.acts.size, "nothing is sent again: ${device.acts}")
    }

    // csd-case: CSD-037 label_result=unknown
    @Test
    fun a_name_with_nothing_in_it_says_why_it_cannot_be_saved_and_a_lost_answer_is_said() {
        val device = Device().apply { act = { throw NodeRefusal(null, null, 500) } }
        myKeys(device) {
            press("btn_identity_label_laptop")
            assertEquals("self.label_empty", tags["btn_identity_label_save__reason"])
            assertFalse(canPress("btn_identity_label_save"))
            type("input_identity_device_label", "Study")
            assertFalse("btn_identity_label_save__reason" in this)
            press("btn_identity_label_save")
            assertEquals("mobile.identity_label_not_known", tags["txt_identity_management_label_unknown"])
            assertFalse("identity_label_refusal" in this)
            assertEquals(listOf("label laptop Study"), device.acts)
        }
    }

    // ── AI assistants you own ───────────────────────────────────────────────────────────────────────────────────

    // csd-case: CSD-132 announce=done
    @Test
    fun nothing_is_made_known_before_a_yes_and_then_once() {
        val device = Device()
        assistants(device) {
            press("btn_owned_agent_announce_desk")
            assertTrue(device.acts.isEmpty(), "the press only asks")
            assertEquals("Study", tags["owned_agents_announce_sheet_fact_1"]?.substringAfterLast("\n"))
            assertTrue("mobile.announce_who_sees" in tags["owned_agents_announce_sheet_fact_2"].orEmpty(), "who can read it")
            assertTrue("owned_agents_announce_sheet_fact_3" in this)
            assertEquals("mobile.announce_take_back", tags["owned_agents_announce_sheet_note"], "whether it can be taken back")
            press("btn_owned_agents_announce_sheet_cancel")
            assertTrue(device.acts.isEmpty(), "No sends nothing")
            assertFalse("sheet_owned_agents_announce_sheet" in this)

            press("btn_owned_agent_announce_desk")
            press("btn_owned_agents_announce_sheet_confirm")
            assertEquals(listOf("announce desk"), device.acts)
            assertFalse("sheet_owned_agents_announce_sheet" in this)
        }
    }

    // csd-case: CSD-132 announce_result=unknown
    @Test
    fun a_refused_announce_is_a_sentence_and_a_lost_answer_is_no_refusal() {
        val device = Device().apply { act = { throw NodeRefusal("self.announce_refused", "announcing did not land (409)", 409) } }
        assistants(device) {
            press("btn_owned_agent_announce_desk")
            press("btn_owned_agents_announce_sheet_confirm")
            val refused = tags["owned_agents_announce_error"].orEmpty()
            assertFalse("409" in refused, refused)
            assertFalse("txt_owned_agents_announce_unknown" in this)

            device.act = { throw IOException("Connection reset by 10.0.0.7:4243") }
            val reads = device.ownedReads
            press("btn_owned_agent_announce_desk")
            press("btn_owned_agents_announce_sheet_confirm")
            assertEquals("network.peer_detail.write_no_answer", tags["txt_owned_agents_announce_unknown"])
            assertFalse("owned_agents_announce_error" in this)
            assertEquals(reads + 1, device.ownedReads)
            assertEquals(2, device.acts.size, "nothing is sent again by itself")
        }
    }

    @Test
    fun while_one_is_being_made_known_the_others_say_what_they_wait_for() {
        val out = CompletableDeferred<Unit>()
        val device = Device().apply {
            nodes = listOf(OwnedNodeDto("desk", agents = listOf("a")), OwnedNodeDto("rack", agents = listOf("b")))
            act = { out.await() }
        }
        assistants(device) {
            press("btn_owned_agent_announce_desk")
            press("btn_owned_agents_announce_sheet_confirm")
            assertFalse(canPress("btn_owned_agent_announce_rack"))
            until("why the other one is off") { "btn_owned_agent_announce_rack__reason" in this }
            assertEquals("mobile.common_loading", tags["btn_owned_agent_announce_rack__reason"])
            out.complete(Unit)
            settle()
            assertFalse("btn_owned_agent_announce_rack__reason" in this)
        }
    }

    // csd-case: CSD-132 label_result=unknown
    @Test
    fun a_rename_says_why_it_is_off_what_was_refused_and_what_is_not_known() {
        val device = Device().apply { nodes = listOf(OwnedNodeDto("desk", agents = listOf("scout"))); act = { throw NodeRefusal("self.label_empty", "raw words", 400) } }
        assistants(device, words = true) {
            press("btn_owned_agent_rename_desk")
            val length = "A device name must be between 1 and 64 characters."
            assertEquals(length, tags["btn_owned_agent_rename_save__reason"])
            type("input_owned_agent_name", "Study")
            assertFalse("btn_owned_agent_rename_save__reason" in this)
            press("btn_owned_agent_rename_save")
            assertEquals(length, tags["txt_owned_agents_label_refusal"], "the sentence of its id, not what the device wrote")
            device.act = { throw IOException("gone") }
            press("btn_owned_agent_rename_save")
            assertEquals(
                "No answer came back, so it isn't known whether the name was saved. Your list is read again.",
                tags["txt_owned_agents_label_unknown"],
            )
            assertFalse("txt_owned_agents_label_refusal" in this)
        }
    }
}

private fun row(id: String, label: String? = null) = SelfOccurrence(occurrenceKeyId = id, revoked = false, label = label)
private fun listing(vararg rows: SelfOccurrence) = SelfOccurrencesResponse("mira", rows.toList(), audience = "owner")
