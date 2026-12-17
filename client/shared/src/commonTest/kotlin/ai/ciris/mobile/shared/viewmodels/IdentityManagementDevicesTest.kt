package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.SelfDevicesApi
import ai.ciris.mobile.shared.api.SystemWarning
import ai.ciris.mobile.shared.models.federation.AssociateResponse
import ai.ciris.mobile.shared.models.federation.LabelOccurrenceResponse
import ai.ciris.mobile.shared.models.federation.OwnedNodeDto
import ai.ciris.mobile.shared.models.federation.OwnedNodesDto
import ai.ciris.mobile.shared.models.federation.ReleaseNodeResponse
import ai.ciris.mobile.shared.models.federation.RevokeOccurrenceResponse
import ai.ciris.mobile.shared.models.federation.EvictPart
import ai.ciris.mobile.shared.models.federation.HeldOccurrence
import ai.ciris.mobile.shared.models.federation.EvictionReport
import ai.ciris.mobile.shared.ui.screens.evictPartKey
import ai.ciris.mobile.shared.models.federation.SelfOccurrence
import ai.ciris.mobile.shared.models.federation.SelfOccurrencesResponse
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val OWNER = "owner-fed-id"
private const val THIS_NODE = "node-here"
private const val OTHER_NODE = "node-there"

/** A node that answers what it is told to, and records what it was asked. */
private class FakeDevices(
    var rows: List<SelfOccurrence> = emptyList(),
    var labelError: NodeRefusal? = null,
    /** Refusals keyed on force_self: what the node says to a release sent with/without force. */
    var releaseError: (nodeKeyId: String, force: Boolean) -> NodeRefusal? = { _, _ -> null },
) : SelfDevicesApi {
    val labels = mutableListOf<Pair<String, String>>()
    val releases = mutableListOf<Pair<String, Boolean>>()
    var nodes = listOf(OwnedNodeDto(THIS_NODE, isSelf = true), OwnedNodeDto(OTHER_NODE))

    /** When set, the owned-nodes read throws it (a lost answer, or a refusal). */
    var ownedError: Throwable? = null
    /** When set, a release throws it BEFORE answering (the node may have signed). */
    var releaseThrow: Throwable? = null
    /** When set, the NEXT owned-nodes read takes its answer now and returns it only when this completes. */
    var firstReadGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    /** How many times the owned devices were asked for. */
    var ownedReads = 0
    override suspend fun ownedNodes(): OwnedNodesDto {
        ownedReads += 1
        ownedError?.let { throw it }
        val answer = OwnedNodesDto(owner = OWNER, nodes = nodes)
        firstReadGate?.let { firstReadGate = null; it.await() }
        return answer
    }
    override suspend fun selfKeyId() = "node-signer"
    override suspend fun occurrences(identityKeyId: String) = SelfOccurrencesResponse(identityKeyId, rows)
    override suspend fun labelOccurrence(occurrenceKeyId: String, label: String): LabelOccurrenceResponse {
        labels += occurrenceKeyId to label
        labelError?.let { throw it }
        rows = rows.map { if (it.occurrenceKeyId == occurrenceKeyId) it.copy(label = label.trim()) else it }
        return LabelOccurrenceResponse(occurrenceKeyId, label.trim(), "att-1")
    }
    override suspend fun releaseNode(nodeKeyId: String, forceSelf: Boolean): ReleaseNodeResponse {
        releases += nodeKeyId to forceSelf
        releaseThrow?.let { throw it }
        releaseError(nodeKeyId, forceSelf)?.let { throw it }
        if (releaseHeld) {
            return ReleaseNodeResponse(
                nodeKeyId, released = false, held = true,
                occurrencesHeld = listOf(HeldOccurrence(nodeKeyId, "self_roster:proposal")),
            )
        }
        nodes = nodes.filterNot { it.keyId == nodeKeyId }
        return ReleaseNodeResponse(nodeKeyId, released = true, releasedSelf = nodeKeyId == THIS_NODE)
    }
    override suspend fun nodeWarnings(): List<SystemWarning> = emptyList()

    /** What the node says to a revoke of [occurrenceKeyId] sent with/without force (null = it completes). */
    var revokeError: (occurrenceKeyId: String, force: Boolean) -> NodeRefusal? = { _, _ -> null }
    val revokes = mutableListOf<Triple<String, String, Boolean>>()
    /** The self roster's door holds the eviction as a proposal (persist v59, CC 3.3.6.3). */
    var revokeHeld = false
    var releaseHeld = false
    override suspend fun revokeOccurrence(
        identityKeyId: String,
        occurrenceKeyId: String,
        reason: String?,
        forceSelf: Boolean,
    ): RevokeOccurrenceResponse {
        revokes += Triple(identityKeyId, occurrenceKeyId, forceSelf)
        revokeError(occurrenceKeyId, forceSelf)?.let { throw it }
        if (revokeHeld) {
            // CIRISServer#798 `src/self_devices.rs:880-893`: from a roster of two the door HOLDS it.
            return RevokeOccurrenceResponse(
                identityKeyId = identityKeyId, occurrenceKeyId = occurrenceKeyId, revoked = false, held = true,
                occurrencesHeld = listOf(HeldOccurrence(occurrenceKeyId, "self_roster:proposal")),
                history = "Already-shared history stays readable by the evicted device.",
            )
        }
        rows = rows.map { if (it.occurrenceKeyId == occurrenceKeyId) it.copy(revoked = true) else it }
        return RevokeOccurrenceResponse(
            identityKeyId = identityKeyId,
            occurrenceKeyId = occurrenceKeyId,
            revoked = true,
            releasedSelf = occurrenceKeyId == THIS_NODE,
            history = "Already-shared history stays readable by the evicted device.",
        )
    }

    /** What the node says to an associate asking for [device] custody (null = accept). */
    var associateError: (device: String?) -> NodeRefusal? = { null }
    val associations = mutableListOf<Pair<String, String?>>()
    override suspend fun associate(sourceDir: String, device: String?): AssociateResponse {
        associations += sourceDir to device
        associateError(device)?.let { throw it }
        return AssociateResponse(alias = "a", associatedKeyId = "k", deviceCustody = device ?: "software")
    }
}

private fun row(id: String, revoked: Boolean? = false, label: String? = null) =
    SelfOccurrence(occurrenceKeyId = id, revoked = revoked, label = label)

/** The real client, pointed at a port nothing listens on. The fake must answer every call. */
private fun deadClient() = CIRISApiClient(baseUrl = "http://127.0.0.1:9")

class IdentityManagementDevicesTest {
    private val dispatcher = UnconfinedTestDispatcher()
    /** Every view model a test makes: stopped AND joined before Main is reset (see [stopViewModels]). */
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private fun vm(devices: FakeDevices) = IdentityManagementViewModel(deadClient(), "http://127.0.0.1:9", devices).also { made += it }

    // ── The wire ──────────────────────────────────────────────────────────

    @Test
    fun anOlderNodesRowStillParsesAndSaysNothingAboutRevocation() {
        val json = Json { ignoreUnknownKeys = true }
        val old = json.decodeFromString(
            SelfOccurrencesResponse.serializer(),
            """{"identity_key_id":"o","occurrences":[{"occurrence_key_id":"a","device_class":"phone","has_encryption_pubkeys":true,"asserted_at":"t"}]}""",
        )
        assertNull(old.occurrences.single().revoked, "an older node's row must not read as active")
        assertNull(old.occurrences.single().label)

        val new = json.decodeFromString(
            SelfOccurrencesResponse.serializer(),
            """{"identity_key_id":"o","occurrences":[{"occurrence_key_id":"a","device_class":"phone","has_encryption_pubkeys":true,"asserted_at":"t","revoked":true,"label":"Mira's phone"}]}""",
        )
        assertEquals(true, new.occurrences.single().revoked)
        assertEquals("Mira's phone", new.occurrences.single().label)
    }

    // ── The roster ────────────────────────────────────────────────────────

    @Test
    fun revokedDevicesAreListedAsRevokedWithTheirLabels() {
        val vm = vm(FakeDevices(rows = listOf(row("a", label = "Laptop"), row("b", revoked = true, label = "Old phone"))))
        val listed = vm.occurrences.value
        assertEquals(listOf("a", "b"), listed.map { it.occurrenceKeyId }, "a revoked device is not hidden")
        assertEquals(listOf(false, true), listed.map { it.revoked })
        assertEquals(listOf("Laptop", "Old phone"), listed.map { it.label })
    }

    @Test
    fun aRowWithNoRevokedMemberIsListedAndSaysNothingAboutTheDevice() {
        val vm = vm(FakeDevices(rows = listOf(row("a", revoked = null))))
        assertEquals(listOf("a"), vm.occurrences.value.map { it.occurrenceKeyId })
        assertNull(vm.occurrences.value.single().revoked, "absent stays absent: it is not read as a version")
    }

    @Test
    fun anEmptyRosterIsAListThatCouldNotBeReadNotNoDevices() {
        // An owner's roster holds at least the device asking; server 0.7.1 answers an
        // unreadable one with 200 and no rows, and "No keys enrolled yet" was drawn under it.
        assertTrue(vm(FakeDevices(rows = emptyList())).rosterUnreadable.value)
        assertFalse(vm(FakeDevices(rows = listOf(row("a")))).rosterUnreadable.value)
    }

    // ── Naming a device ───────────────────────────────────────────────────

    @Test
    fun savingANameSendsItAndTheRosterShowsIt() {
        val devices = FakeDevices(rows = listOf(row("a")))
        val vm = vm(devices)
        vm.startLabel("a")
        vm.saveLabel("  Kitchen tablet ")
        assertEquals(listOf("a" to "  Kitchen tablet "), devices.labels)
        assertNull(vm.labelling.value, "the editor closes on success")
        assertEquals("Kitchen tablet", vm.occurrences.value.single().label)
    }

    @Test
    fun aLabelRefusalIsKeptByName() {
        val devices = FakeDevices(
            rows = listOf(row("a")),
            labelError = NodeRefusal("self.not_your_device", "that key is not one of your devices", 404),
        )
        val vm = vm(devices)
        vm.startLabel("a")
        vm.saveLabel("x")
        assertEquals("self.not_your_device", vm.labelRefusal.value?.reasonId)
        assertEquals("a", vm.labelling.value, "a refused save keeps the editor open")
    }

    @Test
    fun a404WithNoReasonIdOnLabelIsAFailedSaveAndTheEditorStaysOpen() {
        val vm = vm(FakeDevices(rows = listOf(row("a")), labelError = NodeRefusal(null, null, 404)))
        vm.startLabel("a")
        vm.saveLabel("x")
        val failed = assertNotNull(vm.labelRefusal.value, "said as a save that failed, never as a fact about the device")
        assertNull(failed.reasonId)
        assertEquals("a", vm.labelling.value)
    }

    // ── Releasing a node ──────────────────────────────────────────────────

    @Test
    fun releaseAsksFirstAndSendsNoForce() {
        val devices = FakeDevices()
        val vm = vm(devices)
        vm.askRelease(OTHER_NODE)
        assertIs<ReleaseState.Confirming>(vm.release.value)
        assertTrue(devices.releases.isEmpty(), "nothing is sent before the confirm")
        vm.confirmRelease()
        assertEquals(listOf(OTHER_NODE to false), devices.releases)
        assertEquals(ReleaseState.Released(OTHER_NODE, releasedSelf = false), vm.release.value)
        assertEquals(listOf(THIS_NODE), vm.ownedNodes.value.map { it.keyId }, "the list is re-read after a release")
    }

    @Test
    fun releasingThisNodeExplainsAndForcesOnlyAfterASecondConfirm() {
        val devices = FakeDevices(releaseError = { node, force ->
            if (node == THIS_NODE && !force) {
                NodeRefusal("self.release_self_requires_force", "that is the node you are talking to", 409)
            } else {
                null
            }
        })
        val vm = vm(devices)
        vm.askRelease(THIS_NODE)
        vm.confirmRelease()
        val needs = assertIs<ReleaseState.NeedsForce>(vm.release.value)
        assertEquals("self.release_self_requires_force", needs.refusal.reasonId)
        assertEquals(listOf(THIS_NODE to false), devices.releases, "the refusal did not trigger a forced retry")

        // Confirming again from here does nothing: only the explicit second confirm forces.
        vm.confirmRelease()
        vm.confirmForceRelease()
        assertEquals(1, devices.releases.size)

        vm.askForceRelease()
        assertIs<ReleaseState.ConfirmingForce>(vm.release.value)
        assertEquals(1, devices.releases.size, "asking for force is not yet forcing")
        vm.confirmForceRelease()
        assertEquals(listOf(THIS_NODE to false, THIS_NODE to true), devices.releases)
        assertEquals(ReleaseState.Released(THIS_NODE, releasedSelf = true), vm.release.value)
    }

    @Test
    fun cancellingTheSecondConfirmForcesNothing() {
        val devices = FakeDevices(releaseError = { _, force ->
            if (!force) NodeRefusal("self.release_self_requires_force", null, 409) else null
        })
        val vm = vm(devices)
        vm.askRelease(THIS_NODE)
        vm.confirmRelease()
        vm.askForceRelease()
        vm.cancelRelease()
        vm.confirmForceRelease()
        assertEquals(listOf(THIS_NODE to false), devices.releases)
        assertEquals(ReleaseState.Idle, vm.release.value)
    }

    @Test
    fun anIncompleteReleaseIsARefusalByNameAndTheListIsReRead() {
        val devices = FakeDevices(releaseError = { _, _ ->
            NodeRefusal("self.release_incomplete", "the release was signed but the node is still listed", 500)
        })
        val vm = vm(devices)
        devices.nodes = listOf(OwnedNodeDto(OTHER_NODE))
        vm.askRelease(OTHER_NODE)
        vm.confirmRelease()
        val refused = assertIs<ReleaseState.Refused>(vm.release.value)
        assertEquals("self.release_incomplete", refused.refusal.reasonId)
        assertEquals(listOf(OTHER_NODE), vm.ownedNodes.value.map { it.keyId }, "what the node now lists is shown, not assumed")
    }

    @Test
    fun a404WithNoReasonIdOnReleaseIsNoAnswerAndTheDevicesAreReadAgain() {
        // The device signs before it answers, so the release may have happened: not a
        // refusal, Release stays on every row, and the list is read again.
        val devices = FakeDevices(releaseError = { _, _ -> NodeRefusal(null, null, 404) })
        val vm = vm(devices)
        val readsBefore = devices.ownedReads
        vm.askRelease(OTHER_NODE)
        vm.confirmRelease()
        assertIs<ReleaseState.NoAnswer>(vm.release.value)
        assertTrue(devices.ownedReads > readsBefore, "after no answer the devices are read again")
    }

    // ── 0.5.218: evicting a device (CIRISServer#700) ──────────────────────

    /** The 500 a 0.5.218 node answers when part of an eviction did not finish, body and all. */
    private val incompleteBody = """{"error":"Part of removing that device did not complete. What was done stays done; the answer names what was not.",""" +
        """"reason_id":"self.evict_incomplete","detail":"occurrence_witness laptop-key: list_identity_occurrences_active still lists it",""" +
        """"nodes":["node-there"],"withdrawn":[{"node_key_id":"node-there","binding":"b1","withdraws":"w1","cohort_scope":"federation"}],""" +
        """"occurrences_revoked":[{"occurrence_key_id":"laptop-key","attesting_key_id":"owner-fed-id","effective_at":"t"}],""" +
        """"occurrences_already_revoked":[],"failed":[{"part":"occurrence_witness","target":"laptop-key","error":"list_identity_occurrences_active still lists it"}],""" +
        """"replication_kicked":true,"nodes_owned_by":[],"history":"Already-shared history stays readable by the evicted device: nothing already granted to it is rotated or re-encrypted.","identity_key_id":"owner-fed-id",""" +
        """"occurrence_key_id":"laptop-key","revoked":false,"revoked_by":"owner-fed-id","released_self":false}"""

    @Test
    fun revokeAsksFirstAndSendsNoForce() {
        val devices = FakeDevices(rows = listOf(row("laptop-key")))
        val vm = vm(devices)
        vm.askRevoke("laptop-key")
        assertIs<RevokeState.Confirming>(vm.revoke.value)
        assertTrue(devices.revokes.isEmpty(), "nothing is signed before the confirm")
        vm.confirmRevoke()
        assertEquals(listOf(Triple(OWNER, "laptop-key", false)), devices.revokes)
        val done = assertIs<RevokeState.Revoked>(vm.revoke.value)
        assertEquals(false, done.releasedSelf)
        assertEquals(listOf(true), vm.occurrences.value.map { it.revoked }, "the roster is re-read after an eviction")
    }

    @Test
    fun aHeldEvictionIsShownHeldNotDone() {
        val devices = FakeDevices(rows = listOf(row("laptop-key"))).apply { revokeHeld = true }
        val vm = vm(devices)
        vm.askRevoke("laptop-key")
        vm.confirmRevoke()
        val held = assertIs<RevokeState.Held>(vm.revoke.value)
        assertEquals("laptop-key", held.occurrenceKeyId)
        assertEquals(listOf(false), vm.occurrences.value.map { it.revoked }, "a held device stays in the self until the proposal lands")
    }

    @Test
    fun aHeldReleaseIsShownHeldNotReleased() {
        val devices = FakeDevices().apply { releaseHeld = true }
        val vm = vm(devices)
        vm.askRelease(OTHER_NODE)
        vm.confirmRelease()
        assertEquals(ReleaseState.Held(OTHER_NODE), vm.release.value)
    }

    @Test
    fun revokingThisDeviceSendsForceSelfOnlyAfterTheSecondConfirm() {
        val devices = FakeDevices(rows = listOf(row(THIS_NODE)))
        devices.revokeError = { occ, force ->
            if (occ == THIS_NODE && !force) {
                NodeRefusal("self.release_self_requires_force", "That is the node you are talking to.", 409)
            } else null
        }
        val vm = vm(devices)
        vm.askRevoke(THIS_NODE)
        vm.confirmRevoke()
        val needs = assertIs<RevokeState.NeedsForce>(vm.revoke.value)
        assertEquals("self.release_self_requires_force", needs.refusal.reasonId)
        assertEquals(listOf(Triple(OWNER, THIS_NODE, false)), devices.revokes, "the refusal did not trigger a forced retry")

        vm.confirmForceRevoke() // not reachable from NeedsForce
        assertEquals(1, devices.revokes.size)
        vm.askForceRevoke()
        assertIs<RevokeState.ConfirmingForce>(vm.revoke.value)
        assertEquals(1, devices.revokes.size, "asking for force is not yet forcing")
        vm.confirmForceRevoke()
        assertEquals(listOf(Triple(OWNER, THIS_NODE, false), Triple(OWNER, THIS_NODE, true)), devices.revokes)
        assertEquals(true, assertIs<RevokeState.Revoked>(vm.revoke.value).releasedSelf)
    }

    @Test
    fun cancellingTheSecondRevokeConfirmForcesNothing() {
        val devices = FakeDevices(rows = listOf(row(THIS_NODE)))
        devices.revokeError = { _, force -> if (!force) NodeRefusal("self.release_self_requires_force", null, 409) else null }
        val vm = vm(devices)
        vm.askRevoke(THIS_NODE)
        vm.confirmRevoke()
        vm.askForceRevoke()
        vm.cancelRevoke()
        vm.confirmForceRevoke()
        assertEquals(listOf(Triple(OWNER, THIS_NODE, false)), devices.revokes)
        assertEquals(RevokeState.Idle, vm.revoke.value)
    }

    @Test
    fun anIncompleteEvictionIsShownPartByPartAndTryAgainResendsTheSameAct() {
        val devices = FakeDevices(rows = listOf(row("laptop-key")))
        devices.revokeError = { _, _ -> NodeRefusal.fromBody(500, incompleteBody) }
        val vm = vm(devices)
        vm.askRevoke("laptop-key")
        vm.confirmRevoke()
        val incomplete = assertIs<RevokeState.Incomplete>(vm.revoke.value)
        assertEquals("self.evict_incomplete", incomplete.refusal.reasonId)
        val parts = incomplete.report.parts
        assertEquals(
            listOf(
                EvictPart(EvictPart.OWNER_BINDING_WITHDRAWAL, "node-there", done = true),
                EvictPart(EvictPart.OCCURRENCE_REVOCATION, "laptop-key", done = true),
                EvictPart(EvictPart.OCCURRENCE_WITNESS, "laptop-key", done = false, error = "list_identity_occurrences_active still lists it"),
            ),
            parts,
        )
        assertTrue(incomplete.report.history!!.startsWith("Already-shared history stays readable"))

        devices.revokeError = { _, _ -> null }
        vm.retryRevoke()
        assertEquals(listOf(false, false), devices.revokes.map { it.third }, "Try again is the same act, with the same force")
        assertIs<RevokeState.Revoked>(vm.revoke.value)
    }

    @Test
    fun anIncompleteReleaseWithTheReportIsShownPartByPart() {
        val devices = FakeDevices(releaseError = { _, _ -> NodeRefusal.fromBody(500, incompleteBody) })
        val vm = vm(devices)
        vm.askRelease(OTHER_NODE)
        vm.confirmRelease()
        val incomplete = assertIs<ReleaseState.Incomplete>(vm.release.value)
        assertEquals(1, incomplete.report.parts.count { !it.done })
        devices.releaseError = { _, _ -> null }
        vm.retryRelease()
        assertEquals(listOf(OTHER_NODE to false, OTHER_NODE to false), devices.releases)
        assertIs<ReleaseState.Released>(vm.release.value)
    }

    @Test
    fun aRefusalWithoutTheReportIsNotAReport() {
        assertEquals(null, EvictionReport.fromBody("""{"error":"x","reason_id":"self.not_your_device"}"""))
        assertEquals(null, EvictionReport.fromBody(null))
        assertEquals(null, EvictionReport.fromBody("<html>502</html>"))
    }

    @Test
    fun everyDocumentedPartHasItsOwnSentenceAndAnUnknownPartTheGenericOne() {
        EvictPart.KNOWN.forEach { assertEquals("mobile.evict_part_$it", evictPartKey(it)) }
        assertEquals("mobile.evict_part_other", evictPartKey("some_new_part"))
    }

    // ── 0.5.218: hardware custody is a requirement, and its refusal is the person's to answer ──

    @Test
    fun hardwareCustodyIsAskedForOnlyWhenChosen() {
        val devices = FakeDevices()
        val m = vm(devices)
        m.associateFedId("/media/usb/keyset")
        m.setSealInHardware(true)
        m.associateFedId("/media/usb/keyset")
        assertEquals(listOf("/media/usb/keyset" to null, "/media/usb/keyset" to "tpm"), devices.associations)
    }

    @Test
    fun aHostWithoutATpmRefusesByNameAndSoftwareIsAnExplicitSecondChoice() {
        val devices = FakeDevices()
        devices.associateError = { d ->
            if (d == "tpm") {
                NodeRefusal("self.associate.hardware_custody_unavailable", "this host cannot seal a key in hardware", 409)
            } else {
                null
            }
        }
        val m = vm(devices)
        m.setSealInHardware(true)
        m.associateFedId("/media/usb/keyset")
        assertEquals("self.associate.hardware_custody_unavailable", m.associateRefusal.value?.reasonId)
        assertNull(m.notice.value, "a refused associate must not read as done")
        m.associateFedId("/media/usb/keyset", softwareCustody = true)
        assertEquals("software", devices.associations.last().second, "the second try states software, not the default")
        assertNull(m.associateRefusal.value)
        assertFalse(m.sealInHardware.value)
        assertTrue(m.notice.value!!.contains("software"))
    }

    // ── CSD-133 / CSD-132: a read that failed is not "no devices" ──────────

    @Test
    fun aLostOwnedNodesReadIsFailedNeverEmpty() {
        val devices = FakeDevices().also { it.ownedError = RuntimeException("connection reset") }
        val vm = vm(devices)
        vm.load()
        assertIs<OwnedNodesRead.Failed>(vm.ownedNodesRead.value)
        assertTrue(vm.ownedNodes.value.isEmpty())
        assertEquals(DevicesListBody.FAILED, devicesListBody(vm.ownedNodesRead.value, vm.ownedNodes.value.size))
    }

    @Test
    fun aRefusedOwnedNodesReadIsRefusedWithItsReasonId() {
        val devices = FakeDevices().also { it.ownedError = NodeRefusal("auth.loopback_only", "off the device", 403) }
        val vm = vm(devices)
        vm.load()
        val read = assertIs<OwnedNodesRead.Refused>(vm.ownedNodesRead.value)
        assertEquals("auth.loopback_only", read.refusal.reasonId)
        assertEquals(DevicesListBody.REFUSED, devicesListBody(read, 0))
    }

    @Test
    fun aBare404OwnedNodesReadIsAFailedRead() {
        // csd-case: CSD-133 owned=failed
        // The node serves this route, so a 404 with no reason id is a read that failed,
        // never "this node does not list your devices" and never the empty sentence.
        val devices = FakeDevices().also { it.ownedError = NodeRefusal(null, null, 404) }
        val vm = vm(devices)
        vm.load()
        assertIs<OwnedNodesRead.Failed>(vm.ownedNodesRead.value)
        assertEquals(DevicesListBody.FAILED, devicesListBody(vm.ownedNodesRead.value, 0))
    }

    @Test
    fun onlyAnAnsweredReadWithNoRowsIsEmpty() {
        assertEquals(DevicesListBody.LOADING, devicesListBody(null, 0))
        assertEquals(DevicesListBody.LOADING, devicesListBody(OwnedNodesRead.Loading, 0))
        assertEquals(DevicesListBody.EMPTY, devicesListBody(OwnedNodesRead.Read, 0))
        assertEquals(DevicesListBody.LIST, devicesListBody(OwnedNodesRead.Read, 2))
    }

    @Test
    fun aReReadThatFailsAfterAReleaseDrawsFailedNotTheOldRowsNorEmpty() {
        val devices = FakeDevices()
        val vm = vm(devices)
        vm.load()
        assertEquals(DevicesListBody.LIST, devicesListBody(vm.ownedNodesRead.value, vm.ownedNodes.value.size))
        devices.ownedError = RuntimeException("connection reset")
        vm.askRelease(OTHER_NODE)
        vm.confirmRelease()
        assertIs<ReleaseState.Released>(vm.release.value)
        assertEquals(DevicesListBody.FAILED, devicesListBody(vm.ownedNodesRead.value, vm.ownedNodes.value.size))
        assertTrue(vm.ownedNodes.value.isEmpty(), "the old rows are not kept as if they were current")
    }

    // ── A release that got no answer ───────────────────────────────────────

    @Test
    fun aReleaseWithNoAnswerIsNoAnswerAndTheListIsReadAgain() {
        val devices = FakeDevices()
        val vm = vm(devices)
        vm.load()
        devices.releaseThrow = RuntimeException("timeout")
        // The node signed, then the answer was lost: the next read shows the truth.
        devices.nodes = devices.nodes.filterNot { it.keyId == OTHER_NODE }
        vm.askRelease(OTHER_NODE)
        vm.confirmRelease()
        val state = assertIs<ReleaseState.NoAnswer>(vm.release.value)
        assertEquals(OTHER_NODE, state.node.keyId)
        assertEquals(listOf(THIS_NODE), vm.ownedNodes.value.map { it.keyId }, "the list was read again")
        assertEquals(OwnedNodesRead.Read, vm.ownedNodesRead.value)
        assertEquals(1, devices.releases.size, "nothing is re-sent")
    }

    @Test
    fun anOlderReadThatAnswersLateDoesNotOverwriteANewerOne() {
        val devices = FakeDevices()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        devices.firstReadGate = gate
        val vm = vm(devices)
        vm.load() // read 1 takes its answer (both nodes) and waits
        vm.askRelease(OTHER_NODE)
        vm.confirmRelease() // read 2 answers at once with only this node
        assertEquals(listOf(THIS_NODE), vm.ownedNodes.value.map { it.keyId })
        gate.complete(Unit) // the older answer arrives late
        assertEquals(listOf(THIS_NODE), vm.ownedNodes.value.map { it.keyId }, "the older answer is dropped")
        assertEquals(OwnedNodesRead.Read, vm.ownedNodesRead.value)
    }

    @Test
    fun noAnswerThenAFailedReReadDrawsNoAnswerAndFailedWithNoRows() {
        val devices = FakeDevices()
        val vm = vm(devices)
        vm.load()
        devices.releaseThrow = RuntimeException("timeout")
        devices.ownedError = RuntimeException("connection reset")
        vm.askRelease(OTHER_NODE)
        vm.confirmRelease()
        assertIs<ReleaseState.NoAnswer>(vm.release.value)
        assertEquals(DevicesListBody.FAILED, devicesListBody(vm.ownedNodesRead.value, vm.ownedNodes.value.size))
        assertTrue(vm.ownedNodes.value.isEmpty())
    }

    @Test
    fun agentsYouOwnUsesItsOwnRowCountUnderAnAnsweredRead() {
        val devices = FakeDevices()
        val vm = vm(devices)
        vm.load()
        val agentRows = ai.ciris.mobile.shared.models.federation.ownedAgents(vm.ownedNodes.value).size
        assertEquals(DevicesListBody.LIST, devicesListBody(vm.ownedNodesRead.value, agentRows))
        devices.nodes = listOf(OwnedNodeDto(THIS_NODE, isSelf = true)) // only a device, no agent
        vm.askRelease(OTHER_NODE) // re-read through a release
        vm.confirmRelease()
        val none = ai.ciris.mobile.shared.models.federation.ownedAgents(vm.ownedNodes.value).size
        assertEquals(DevicesListBody.EMPTY, devicesListBody(vm.ownedNodesRead.value, none))
        devices.ownedError = RuntimeException("reset")
        vm.askRelease(OTHER_NODE)
        vm.confirmRelease()
        assertEquals(DevicesListBody.FAILED, devicesListBody(vm.ownedNodesRead.value, 0))
    }
}
