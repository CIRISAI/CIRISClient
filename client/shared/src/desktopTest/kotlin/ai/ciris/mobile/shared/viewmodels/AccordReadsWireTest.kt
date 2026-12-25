package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.capability.NodeEdition
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The Accord screen's reads against a socket shaped as a 0.6 node answers
 * (CSD-067, CSD-003): the halt is asked first and alone; a read the node does
 * not serve is "not on this node", never "none"; a failed read never keeps the
 * last answer; the earlier mesh's lists are read on edition 1 only.
 */
class AccordReadsWireTest {

    private class Node(private val routes: MutableMap<String, Pair<Int, String>>) {
        val asked: MutableList<String> = CopyOnWriteArrayList()
        /** The last request body per path (dummy values only in tests). */
        val posted: MutableMap<String, String> = ConcurrentHashMap()
        /** A path held until its latch is released, to catch the screen mid-read. */
        val held: MutableMap<String, CountDownLatch> = ConcurrentHashMap()
        val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                posted[ex.requestURI.path] = ex.requestBody.use { it.readBytes() }.decodeToString()
                asked += ex.requestURI.path
                held[ex.requestURI.path]?.await(10, TimeUnit.SECONDS)
                // Unrouted is axum's bare 404: empty body, no id.
                val (status, out) = routes[ex.requestURI.path] ?: (404 to "")
                val bytes = out.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) } else ex.close()
            }
            start()
        }
        val url get() = "http://127.0.0.1:${server.address.port}"
        fun answer(path: String, status: Int, body: String) { routes[path] = status to body }
    }

    private var savedLocal = CIRISApiClient.LOCAL_NODE_URL
    private val made = mutableListOf<ViewModel>()

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedLocal = CIRISApiClient.LOCAL_NODE_URL
    }

    @AfterTest fun tearDown() {
        CIRISApiClient.setLocalNodeUrl(savedLocal)
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    private val halted =
        """{"halted":true,"lapsed":false,"halt":{"invocation_id":"halt-held","received_at":"2026-12-04T00:00:00Z","confirmed":false,"lapses_at":"2026-12-05T00:00:00Z"},"record":{"invocation_id":"halt-old"}}"""
    private val notHalted = """{"halted":false,"lapsed":false,"halt":null,"record":null}"""

    private fun vm(node: Node, edition: NodeEdition = NodeEdition.EDITION_1): AccordViewModel {
        CIRISApiClient.setLocalNodeUrl(node.url)
        return AccordViewModel(CIRISApiClient(node.url, null), edition = { edition }).also { made += it }
    }

    private suspend fun AccordViewModel.settled() = withContext(Dispatchers.Default) {
        withTimeout(15_000) { loading.first { !it } }
    }

    @Test
    fun theHaltIsAskedFirstAndDrawnWhenTheRosterIsNotServed() = runBlocking {
        val node = Node(mutableMapOf("/v1/accord/halt-status" to (200 to halted)))
        try {
            val vm = vm(node)
            vm.settled()
            assertEquals("/v1/accord/halt-status", node.asked.first())
            assertEquals(AccordRead.ANSWERED, vm.haltRead.value)
            assertEquals(true, vm.haltStatus.value?.halted)
            // The held halt's own id, not the disk latch's `record`.
            assertEquals("halt-held", vm.haltStatus.value?.halt?.get("invocation_id")?.toString()?.trim('"'))
            assertEquals(AccordRead.NOT_ON_NODE, vm.rosterRead.value)
            assertEquals(AccordRead.NOT_ON_NODE, vm.pendingRead.value)
            assertEquals(AccordRead.ANSWERED, vm.familyRead.value) // a bare 404 family is an answer: none
            assertTrue(vm.holders.value.isEmpty())
            assertNull(vm.holderThreshold.value)
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun aFailedHaltReReadDoesNotKeepTheLastAnswer() = runBlocking {
        val node = Node(mutableMapOf("/v1/accord/halt-status" to (200 to notHalted)))
        try {
            val vm = vm(node)
            vm.settled()
            assertEquals(AccordRead.ANSWERED, vm.haltRead.value)
            assertNotNull(vm.haltStatus.value)

            node.answer("/v1/accord/halt-status", 500, """{"error":"unreadable"}""")
            vm.refresh()
            vm.settled()
            assertEquals(AccordRead.FAILED, vm.haltRead.value)
            assertNull(vm.haltStatus.value, "a failed read is never drawn as the last answer")
            assertTrue(vm.error.value != null, "the failure still reaches the error banner")
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun aRosterThatWasNotReadIsNotEmptyAndStopsNothingElse() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord-holders" to (500 to """{"error":"store"}"""),
                "/v1/accord/invocations" to (200 to """{"invocations":[]}"""),
            ),
        )
        try {
            val vm = vm(node)
            vm.settled()
            // The answer names no reason: a read that failed, not a no.
            assertEquals(AccordRead.FAILED, vm.rosterRead.value)
            assertEquals(AccordRead.ANSWERED, vm.pendingRead.value)
            assertEquals(AccordRead.ANSWERED, vm.haltRead.value)
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun theEarlierMeshListsAreReadOnEditionOneOnly() = runBlocking {
        val lists = listOf(
            "/v1/accord/canonical/servers",
            "/v1/accord/canonical/withdrawals",
            "/v1/accord/canonical/pending",
        )
        val two = Node(mutableMapOf("/v1/accord/halt-status" to (200 to notHalted)))
        val one = Node(mutableMapOf("/v1/accord/halt-status" to (200 to notHalted)))
        try {
            vm(two, NodeEdition.EDITION_2).settled()
            assertTrue(two.asked.none { it in lists }, "edition 2 asked ${two.asked}")
            vm(one, NodeEdition.EDITION_1).settled()
            assertTrue(lists.all { it in one.asked }, "edition 1 asked ${one.asked}")
        } finally {
            two.server.stop(0)
            one.server.stop(0)
        }
    }

    @Test
    fun anUnknownEditionAlsoSkipsTheEarlierMeshLists() = runBlocking {
        val node = Node(mutableMapOf("/v1/accord/halt-status" to (200 to notHalted)))
        try {
            vm(node, NodeEdition.UNKNOWN).settled()
            assertTrue(node.asked.none { it.startsWith("/v1/accord/canonical/") }, "asked ${node.asked}")
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun aRosterThatAnswers200WithNoHoldersIsAnsweredNone() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord-holders" to (200 to "{}"),
            ),
        )
        try {
            val vm = vm(node)
            vm.settled()
            assertEquals(AccordRead.ANSWERED, vm.rosterRead.value)
            assertTrue(vm.holders.value.isEmpty())
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun aRefusedRosterIsRefusedNotFailedNorEmpty() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord-holders" to (403 to """{"error":"no","reason_id":"auth.forbidden"}"""),
            ),
        )
        try {
            val vm = vm(node)
            vm.settled()
            assertEquals(AccordRead.REFUSED, vm.rosterRead.value)
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun aFailedFamilyAndRosterReReadClearTheLastAnswers() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord/family" to (200 to """{"family_name":"HUMANITY_ACCORD","family_key_id":"k","consensus_protocol":"quorum"}"""),
                "/v1/accord-holders" to (200 to """{"threshold":2,"holder_count":1,"holders":[{"key_id":"h1","pubkey_ed25519_base64":"AA"}]}"""),
            ),
        )
        try {
            val vm = vm(node)
            vm.settled()
            assertNotNull(vm.family.value)
            assertEquals(1, vm.holders.value.size)
            assertEquals(2, vm.holderThreshold.value)

            node.answer("/v1/accord/family", 500, "boom")
            node.answer("/v1/accord-holders", 500, "boom")
            vm.refresh()
            vm.settled()
            assertNull(vm.family.value)
            assertTrue(vm.holders.value.isEmpty())
            assertNull(vm.holderThreshold.value)
            assertEquals(AccordRead.REFUSED, vm.familyRead.value)
            assertEquals(AccordRead.FAILED, vm.rosterRead.value)
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun theHaltIsAskedEvenWhenTheFamilyIsRefused() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to halted),
                "/v1/accord/family" to (500 to """{"error":"store"}"""),
            ),
        )
        try {
            val vm = vm(node)
            vm.settled()
            assertEquals("/v1/accord/halt-status", node.asked.first())
            assertEquals(AccordRead.ANSWERED, vm.haltRead.value)
            assertEquals(AccordRead.REFUSED, vm.familyRead.value)
            assertEquals(true, vm.haltStatus.value?.halted)
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun aHaltReReadInFlightIsAskingWithNoValue() = runBlocking {
        val node = Node(mutableMapOf("/v1/accord/halt-status" to (200 to halted)))
        try {
            val vm = vm(node)
            vm.settled()
            assertNotNull(vm.haltStatus.value)

            val latch = CountDownLatch(1)
            node.held["/v1/accord/halt-status"] = latch
            vm.refresh()
            assertEquals(AccordRead.ASKING, vm.haltRead.value)
            assertNull(vm.haltStatus.value, "the last answer is not drawn while the node is asked again")
            latch.countDown()
            vm.settled()
            assertEquals(AccordRead.ANSWERED, vm.haltRead.value)
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun raisingAHaltSaysItTakesEffectAndNamesNoCount() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord/halt" to (200 to """{"invocation_kind":"constitutional","invocation_id":"h1","quorum_met":false,"valid_signers":["a"]}"""),
            ),
        )
        try {
            val vm = vm(node)
            vm.settled()
            vm.initiateHalt("holder-key", "/usb", "123456", invocationId = "h1")
            withContext(Dispatchers.Default) { withTimeout(15_000) { vm.notice.first { it != null } } }
            // The 0.5 body is unchanged: the id, the key and the USB path; nothing of the 0.6 body.
            val sent = Json.parseToJsonElement(node.bodyOf("/v1/accord/halt")).jsonObject.keys
            assertTrue("invocation_id" in sent && "mldsa_usb_path" in sent && "key_id" in sent, "$sent")
            assertTrue("usb" !in sent && "identity_ref" !in sent, "$sent")
            // No localization manager in a unit test: the notice is its key, the raised one.
            assertEquals("mobile.accord_halt_raised_notice", vm.notice.value)

            val en = javaClass.classLoader.getResource("localization/en.json")!!.readText()
            val strings = kotlinx.serialization.json.Json.parseToJsonElement(en) as kotlinx.serialization.json.JsonObject
            val flat = (strings["mobile"] as? kotlinx.serialization.json.JsonObject) ?: strings
            for ((k, v) in flat) {
                if (k.startsWith("accord_halt_") && v is kotlinx.serialization.json.JsonPrimitive && v.isString) {
                    assertFalse(v.content.any { it.isDigit() } && k != "accord_halt_raise_desc", "$k carries a number: ${v.content}")
                }
            }
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun aRoster404WithABodyIsNotTakenForNotServed() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord-holders" to (404 to """{"error":"gone"}"""),
            ),
        )
        try {
            val vm = vm(node)
            vm.settled()
            assertEquals(AccordRead.FAILED, vm.rosterRead.value)
        } finally {
            node.server.stop(0)
        }
    }

    private suspend fun AccordViewModel.idle() = withContext(Dispatchers.Default) {
        withTimeout(15_000) { busy.first { !it } }
    }

    private val noAnswerHalt = "mobile.accord_halt_no_answer"

    @Test
    fun aHaltWithNoAnswerIsUnknownRereadsTheHaltAndIsNeverDrawnAsNotRaised() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord/halt" to (502 to ""),
            ),
        )
        try {
            val vm = vm(node)
            vm.settled()
            val before = node.asked.count { it == "/v1/accord/halt-status" }
            // The halt actually latched on the node, but the answer never came.
            node.answer("/v1/accord/halt-status", 200, halted)
            vm.initiateHalt("holder-key", "/usb", "dummy-pin", invocationId = "h1")
            vm.idle()
            assertEquals(noAnswerHalt, vm.error.value, "no answer is not 'Couldn't raise a halt'")
            assertEquals(before + 1, node.asked.count { it == "/v1/accord/halt-status" }, "the halt is re-read")
            assertEquals(true, vm.haltStatus.value?.halted, "what the node says is drawn")
            assertFalse(vm.haltOutcomeUnknown.value, "the re-read answered")
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun aHaltIsNotOfferedAgainUntilTheReReadHasAnswered() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord/halt" to (502 to ""),
            ),
        )
        try {
            val vm = vm(node)
            vm.settled()
            node.answer("/v1/accord/halt-status", 500, "")
            vm.initiateHalt("holder-key", "/usb", "dummy-pin", invocationId = "h1")
            vm.idle()
            assertTrue(vm.haltOutcomeUnknown.value)
            assertEquals(AccordRead.FAILED, vm.haltRead.value)
            // Try again is refused while the outcome is unknown, for a halt and for a drill.
            vm.initiateHalt("holder-key", "/usb", "dummy-pin", invocationId = "h2")
            vm.initiateDrill("d1", "holder-key", "/usb", "dummy-pin")
            vm.idle()
            assertEquals(1, node.asked.count { it == "/v1/accord/halt" })
            assertEquals(0, node.asked.count { it == "/v1/accord/drill" })

            node.answer("/v1/accord/halt-status", 200, notHalted)
            vm.refresh()
            vm.settled()
            assertFalse(vm.haltOutcomeUnknown.value)
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun aHaltRefusedWithAnIdIsARefusalNotAnUnknown() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord/halt" to (409 to """{"error":"not a registered holder","reason_id":"accord.waiting"}"""),
            ),
        )
        try {
            val vm = vm(node)
            vm.settled()
            val before = node.asked.count { it == "/v1/accord/halt-status" }
            vm.initiateHalt("holder-key", "/usb", "dummy-pin", invocationId = "h1")
            vm.idle()
            assertTrue(vm.error.value != null && vm.error.value != noAnswerHalt, vm.error.value)
            assertFalse(vm.haltOutcomeUnknown.value)
            assertEquals(before, node.asked.count { it == "/v1/accord/halt-status" }, "a refusal is not re-read")
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun aSignFailureWithAnIdStaysARefusal() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord/drill" to (502 to """{"error":"x","reason_id":"accord.invoke.sign_failed","detail":"token missing"}"""),
            ),
        )
        try {
            val vm = vm(node)
            vm.settled()
            vm.initiateDrill("d1", "holder-key", "/usb", "dummy-pin")
            vm.idle()
            assertTrue(vm.error.value != "mobile.accord_drill_no_answer")
            assertFalse(vm.haltOutcomeUnknown.value)
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun aDrillWith200UnreadableBodyIsAcceptedOnEditionOne() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord/drill" to (200 to "{not json"),
            ),
        )
        try {
            val vm = vm(node)
            vm.settled()
            vm.initiateDrill("d1", "holder-key", "/usb", "dummy-pin")
            vm.idle()
            assertEquals(null, vm.error.value, "an accepted drill is not 'no answer'")
            assertEquals("mobile.accord_drill_sent_notice", vm.notice.value)
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun anAnnounceWithNoAnswerRereadsTheLists() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord/announce" to (504 to ""),
            ),
        )
        try {
            val vm = vm(node)
            vm.settled()
            val before = node.asked.count { it == "/v1/accord/events" }
            vm.initiateAnnounce("hello", "holder-key", "/usb", "dummy-pin")
            vm.idle()
            assertEquals("mobile.accord_announce_no_answer", vm.error.value)
            assertEquals(before + 1, node.asked.count { it == "/v1/accord/events" })
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun aConcurWithNoAnswerRereadsTheRoster() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord/invocation/concur" to (503 to ""),
            ),
        )
        try {
            val vm = vm(node)
            vm.settled()
            val before = node.asked.count { it == "/v1/accord/invocations" }
            vm.concur("constitutional", "h1", "holder-key", "/usb", "dummy-pin")
            vm.idle()
            assertEquals("mobile.accord_concur_no_answer", vm.error.value)
            assertEquals(before + 1, node.asked.count { it == "/v1/accord/invocations" })
        } finally {
            node.server.stop(0)
        }
    }

    // ---- 0.6: roster, halt and drill (CIRISServer accord_invoke.rs) ----

    private val roster62 =
        """{"holders":[{"identity_ref":"urn:ckt:sha-256:AAAA","hardware_class":"yubikey","pq_custody":"usb","record":"00ff"}]}"""

    private val invoked62 =
        """{"family":"invocation","new":true,"latched":true,"held":false,"kind":"halt","holder":"urn:ckt:sha-256:AAAA","invocation_id":"inv-1","statement_hex":"00"}"""

    private fun Node.bodyOf(path: String): String = posted[path].orEmpty()

    @Test
    fun anEdition2RosterIsReadFromTheNewRouteAndKeyedByIdentityRef() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord/holders" to (200 to roster62),
            ),
        )
        try {
            val vm = vm(node, NodeEdition.EDITION_2)
            vm.settled()
            assertEquals(AccordRead.ANSWERED, vm.rosterRead.value)
            assertEquals(listOf("urn:ckt:sha-256:AAAA"), vm.holders.value.map { it.keyId })
            assertEquals("yubikey", vm.holders.value.single().hardwareClass)
            assertTrue("/v1/accord-holders" !in node.asked, "the 0.5.x roster route is not asked on 0.6")
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun aRosterNotJudgedIsNotJudgedNeverNone() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord/holders" to (503 to """{"error":"accord.holders_not_judged","reason_id":"accord.holders_not_judged","detail":"root lane"}"""),
            ),
        )
        try {
            val vm = vm(node, NodeEdition.EDITION_2)
            vm.settled()
            assertEquals(AccordRead.NOT_JUDGED, vm.rosterRead.value)
            assertTrue(vm.holders.value.isEmpty())
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun anEdition1NodeKeepsTheOldRosterRoute() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord-holders" to (200 to """{"threshold":2,"holders":[{"key_id":"h1","pubkey_ed25519_base64":"AA"}]}"""),
            ),
        )
        try {
            val vm = vm(node, NodeEdition.EDITION_1)
            vm.settled()
            assertEquals(listOf("h1"), vm.holders.value.map { it.keyId })
            assertTrue("/v1/accord/holders" !in node.asked)
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun aHaltOn06SendsTheNewBodyAndNoInvocationIdAndIsNeverNoAnswer() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord/halt" to (200 to invoked62),
            ),
        )
        try {
            val vm = vm(node, NodeEdition.EDITION_2)
            vm.settled()
            vm.setHolderKeyLabel("A1")
            vm.initiateHalt("urn:ckt:sha-256:AAAA", "/usb", "dummy-pin")
            vm.idle()
            val body = Json.parseToJsonElement(node.bodyOf("/v1/accord/halt")).jsonObject
            assertEquals(setOf("key_id", "usb", "identity_ref", "pkcs11"), body.keys)
            assertEquals("A1", body["key_id"]?.jsonPrimitive?.content)
            assertEquals("/usb", body["usb"]?.jsonPrimitive?.content)
            assertEquals("urn:ckt:sha-256:AAAA", body["identity_ref"]?.jsonPrimitive?.content)
            assertTrue("invocation_id" !in body && "mldsa_usb_path" !in body && "mldsa_seed" !in body)
            assertEquals(null, vm.error.value, "a 200 is a success, never 'no answer'")
            assertEquals("mobile.accord_halt_raised_notice", vm.notice.value)
            assertFalse(vm.haltOutcomeUnknown.value)
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun a06DrillWith200UnreadableBodyIsAccepted() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord/drill" to (200 to "not json at all"),
            ),
        )
        try {
            val vm = vm(node, NodeEdition.EDITION_2)
            vm.settled()
            vm.setHolderKeyLabel("A1")
            vm.initiateDrill("", "urn:ckt:sha-256:AAAA", "/usb", "dummy-pin")
            vm.idle()
            assertEquals(null, vm.error.value)
            assertEquals("mobile.accord_drill_sent_notice", vm.notice.value)
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun a06HaltRecordedButNotLatchedIsNotDrawnAsInForce() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord/halt" to (200 to """{"family":"invocation","new":false,"latched":false,"held":false,"invocation_id":"inv-1"}"""),
            ),
        )
        try {
            val vm = vm(node, NodeEdition.EDITION_2)
            vm.settled()
            vm.setHolderKeyLabel("A1")
            vm.initiateHalt("urn:ckt:sha-256:AAAA", "/usb", "dummy-pin")
            vm.idle()
            assertEquals("mobile.accord_halt_recorded_not_in_force", vm.notice.value)
            assertFalse(vm.haltOutcomeUnknown.value)
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun aHalt200WithNoLatchedMemberOrAnUnreadableBodyLocksAndRereadsOnBothEditions() = runBlocking {
        for ((edition, body) in listOf(
            NodeEdition.EDITION_2 to """{"kind":"halt","invocation_id":"inv-1"}""",
            NodeEdition.EDITION_2 to "not json",
            NodeEdition.EDITION_1 to "not json",
        )) {
            val node = Node(
                mutableMapOf(
                    "/v1/accord/halt-status" to (200 to notHalted),
                    "/v1/accord/halt" to (200 to body),
                ),
            )
            try {
                val vm = vm(node, edition)
                vm.settled()
                vm.setHolderKeyLabel("A1")
                val before = node.asked.count { it == "/v1/accord/halt-status" }
                node.answer("/v1/accord/halt-status", 500, "")
                vm.initiateHalt("holder-key", "/usb", "dummy-pin")
                vm.idle()
                assertEquals(null, vm.error.value, "$edition: accepted, not 'no answer'")
                assertEquals("mobile.accord_halt_accepted_reading", vm.notice.value, "$edition")
                assertTrue(vm.haltOutcomeUnknown.value, "$edition: locked until the halt read answers")
                assertEquals(before + 1, node.asked.count { it == "/v1/accord/halt-status" }, "$edition")
            } finally {
                node.server.stop(0)
            }
        }
    }

    @Test
    fun aRosterWithNoHoldersMemberOn06IsFailedNotAnsweredEmpty() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord/holders" to (200 to "{}"),
            ),
        )
        try {
            val vm = vm(node, NodeEdition.EDITION_2)
            vm.settled()
            assertEquals(AccordRead.FAILED, vm.rosterRead.value)
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun aNotJudgedRosterIsReadAgainWhenAskedAndAnAnsweredOneIsNot() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord/holders" to (503 to """{"error":"accord.holders_not_judged","reason_id":"accord.holders_not_judged"}"""),
            ),
        )
        try {
            val vm = vm(node, NodeEdition.EDITION_2)
            vm.settled()
            assertEquals(AccordRead.NOT_JUDGED, vm.rosterRead.value)
            node.answer("/v1/accord/holders", 200, roster62)
            vm.rereadRoster()
            withContext(Dispatchers.Default) { withTimeout(15_000) { vm.rosterRead.first { it == AccordRead.ANSWERED } } }
            assertEquals(1, vm.holders.value.size)
            val asked = node.asked.count { it == "/v1/accord/holders" }
            vm.rereadRoster()
            assertEquals(asked, node.asked.count { it == "/v1/accord/holders" }, "an answered roster is not asked again")
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun the06RefusalsAreRefusalsAndALoopbackJson403IsRead() = runBlocking {
        for ((status, id) in listOf(
            409 to "accord.waiting", 400 to "accord.invoke.bad_request", 409 to "accord.invoke.wrong_key",
            502 to "accord.invoke.sign_failed", 403 to "auth.loopback_only",
        )) {
            val node = Node(
                mutableMapOf(
                    "/v1/accord/halt-status" to (200 to notHalted),
                    "/v1/accord/drill" to (status to """{"error":"$id","reason_id":"$id","detail":"d"}"""),
                ),
            )
            try {
                val vm = vm(node, NodeEdition.EDITION_2)
                vm.settled()
                vm.setHolderKeyLabel("A1")
                vm.initiateDrill("", "urn:ckt:sha-256:AAAA", "/usb", "dummy-pin")
                vm.idle()
                assertTrue(vm.error.value != null && vm.error.value != "mobile.accord_drill_no_answer", "$id: ${vm.error.value}")
                assertFalse(vm.haltOutcomeUnknown.value, id)
            } finally {
                node.server.stop(0)
            }
        }
    }

    @Test
    fun a06HaltWithNoAnswerRereadsTheHaltAndTheKeyLabelIsRequired() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord/halt" to (502 to ""),
            ),
        )
        try {
            val vm = vm(node, NodeEdition.EDITION_2)
            vm.settled()
            vm.initiateHalt("urn:ckt:sha-256:AAAA", "/usb", "dummy-pin")
            assertEquals(0, node.asked.count { it == "/v1/accord/halt" }, "no label, nothing sent")
            vm.setHolderKeyLabel("A1")
            val before = node.asked.count { it == "/v1/accord/halt-status" }
            vm.initiateHalt("urn:ckt:sha-256:AAAA", "/usb", "dummy-pin")
            vm.idle()
            assertEquals("mobile.accord_halt_no_answer", vm.error.value)
            assertEquals(before + 1, node.asked.count { it == "/v1/accord/halt-status" })
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun anUnknownEditionIsNotAskedToHaltOrDrill() = runBlocking {
        val node = Node(mutableMapOf("/v1/accord/halt-status" to (200 to notHalted)))
        try {
            val vm = vm(node, NodeEdition.UNKNOWN)
            vm.settled()
            vm.setHolderKeyLabel("A1")
            vm.initiateHalt("k", "/usb", "dummy-pin")
            vm.initiateDrill("d", "k", "/usb", "dummy-pin")
            assertTrue(node.asked.none { it == "/v1/accord/halt" || it == "/v1/accord/drill" })
        } finally {
            node.server.stop(0)
        }
    }

    // ---- the history, and what is an error (CIRISServer 0.7.8 accord_waiting.rs) ----

    private val halt78 = """{"row_id":"r1","kind":"halt","invocation_kind":"CONSTITUTIONAL","signer":"urn:h1","signer_holder":true,"asserted_at_ms":1,"asserted_at":"2026-12-20T07:00:00+00:00","accord_root":"humanity-accord","withdrawn":false,"in_force_here":false,"standing_reading":"this_node"}"""
    private val drill78 = """{"row_id":"r2","kind":"drill","invocation_kind":"drill","signer":"urn:h1","signer_holder":true,"asserted_at_ms":2,"asserted_at":"2026-12-21T07:00:00+00:00","accord_root":"humanity-accord","withdrawn":null}"""
    private fun events78(vararg rows: String) = """{"since_ms":0,"events":[${rows.joinToString(",")}],"drills":[],"announcements":[],"halt_standing":"…"}"""

    private fun node78(vararg more: Pair<String, Pair<Int, String>>) = Node(
        mutableMapOf(
            "/v1/accord/halt-status" to (200 to notHalted),
            "/v1/accord/holders" to (200 to roster62),
            "/v1/accord/invocations" to (200 to """{"invocations":[],"halt_standing":"…"}"""),
            "/v1/accord/events" to (200 to events78()),
            *more,
        ),
    )

    // csd-case: CSD-067 lists=ok
    @Test
    fun theHistoryIsEveryRowTheDeviceListsNewestFirst() = runBlocking {
        val node = node78("/v1/accord/events" to (200 to events78(halt78, drill78)))
        try {
            val vm = vm(node, NodeEdition.EDITION_2)
            vm.settled()
            assertEquals(AccordRead.ANSWERED, vm.historyRead.value)
            assertEquals(listOf("r2", "r1"), vm.history.value.map { it.rowId })
            val halt = vm.history.value.last()
            assertEquals("CONSTITUTIONAL", halt.invocationKind)
            assertEquals(false, halt.inForceHere)
            // What the device can't tell stays untold.
            assertNull(vm.history.value.first().withdrawn)
            assertNull(vm.history.value.first().inForceHere)
            assertNull(vm.error.value)

            // Asked again, the last answer is not kept beside a failure.
            node.answer("/v1/accord/events", 500, "")
            vm.refresh()
            vm.settled()
            assertEquals(AccordRead.FAILED, vm.historyRead.value)
            assertTrue(vm.history.value.isEmpty())
            assertEquals("mobile.accord_read_partly_failed", vm.error.value)
        } finally {
            node.server.stop(0)
        }
    }

    /** The reads go one after another, and the first can take its time: nothing of the last load stands meanwhile. */
    @Test
    fun aPageOpenedAgainDrawsNothingOfTheLastLoadWhileTheFirstReadIsOut() = runBlocking {
        val node = node78("/v1/accord/events" to (200 to events78(halt78, drill78)))
        val held = CountDownLatch(1)
        try {
            val vm = vm(node, NodeEdition.EDITION_2)
            fun reads() = listOf(vm.haltRead, vm.familyRead, vm.rosterRead, vm.pendingRead, vm.historyRead).map { it.value }
            vm.settled()
            assertTrue(AccordRead.ASKING !in reads(), "${reads()}")
            assertTrue(vm.history.value.isNotEmpty())
            node.held["/v1/accord/halt-status"] = held
            vm.refresh()
            assertEquals(List(5) { AccordRead.ASKING }, reads())
            assertTrue(vm.holders.value.isEmpty() && vm.invocations.value.isEmpty() && vm.history.value.isEmpty())
            held.countDown()
            vm.settled()
            assertTrue(AccordRead.ASKING !in reads(), "${reads()}")
            assertEquals(listOf("r2", "r1"), vm.history.value.map { it.rowId })
        } finally {
            held.countDown()
            node.server.stop(0)
        }
    }

    // csd-case: CSD-067 lists=failed
    @Test
    fun aHistoryThatIsNoneIsToldFromOneThatWasNotRead() = runBlocking {
        for ((answer, read) in listOf(
            (200 to events78()) to AccordRead.ANSWERED,
            (404 to "") to AccordRead.NOT_ON_NODE, // 0.6.0 to 0.7.6: no such route
            (409 to """{"error":"accord.history_waiting","reason_id":"accord.history_waiting","waits_on":"r9"}""") to AccordRead.REFUSED,
            (503 to """{"error":"accord.history_not_read","reason_id":"accord.history_not_read"}""") to AccordRead.REFUSED,
            (500 to """{"error":"store"}""") to AccordRead.FAILED,
            (200 to """{"drills":[],"announcements":[]}""") to AccordRead.FAILED, // an answer, and not one about the history
            (200 to events78("""{"row_id":"r1","invocation_kind":"drill"}""")) to AccordRead.FAILED, // no word on who signed: no count to draw
        )) {
            val node = node78("/v1/accord/events" to answer)
            try {
                val vm = vm(node, NodeEdition.EDITION_2)
                vm.settled()
                assertEquals(read, vm.historyRead.value, "$answer")
                assertTrue(vm.history.value.isEmpty(), "$answer")
                assertEquals(if (read == AccordRead.FAILED) "mobile.accord_read_partly_failed" else null, vm.error.value, "$answer")
            } finally {
                node.server.stop(0)
            }
        }
    }

    // csd-case: CSD-067 invocations=ok
    // csd-case: CSD-067 invocations.kind=refused
    @Test
    fun whatTheDeviceRefusesOrHasNotJudgedIsNoError() = runBlocking {
        val node = node78(
            "/v1/accord/holders" to (503 to """{"error":"accord.holders_not_judged","reason_id":"accord.holders_not_judged","detail":"root lane"}"""),
            "/v1/accord/invocations" to (409 to """{"error":"accord.history_waiting","reason_id":"accord.history_waiting","waits_on":"r9"}"""),
            "/v1/accord/events" to (503 to """{"error":"accord.history_not_read","reason_id":"accord.history_not_read"}"""),
        )
        try {
            val vm = vm(node, NodeEdition.EDITION_2)
            vm.settled()
            assertEquals(AccordRead.NOT_JUDGED, vm.rosterRead.value)
            assertEquals(AccordRead.REFUSED, vm.pendingRead.value)
            assertEquals(AccordRead.REFUSED, vm.historyRead.value)
            assertNull(vm.error.value, "each section says its own; nothing failed")
        } finally {
            node.server.stop(0)
        }
    }

    // csd-case: CSD-067 invocations=failed
    // csd-case: CSD-067 halt=failed
    @Test
    fun aReadThatFailedIsSaidWithoutTheServersWords() = runBlocking {
        val node = node78("/v1/accord/invocations" to (500 to """{"error":"store: database is locked"}"""))
        try {
            val vm = vm(node, NodeEdition.EDITION_2)
            vm.settled()
            assertEquals(AccordRead.FAILED, vm.pendingRead.value)
            // The halt was read, so nothing is said about a halt.
            assertEquals("mobile.accord_read_partly_failed", vm.error.value)

            node.answer("/v1/accord/halt-status", 500, "")
            vm.refresh()
            vm.settled()
            assertEquals("mobile.accord_read_failed", vm.error.value)
        } finally {
            node.server.stop(0)
        }
    }

    /** The earlier mesh sends two lists and no rows: that is its whole answer, not a failure. */
    @Test
    fun theEarlierMeshesListsStayAsTheyAre() = runBlocking {
        val node = Node(
            mutableMapOf(
                "/v1/accord/halt-status" to (200 to notHalted),
                "/v1/accord-holders" to (200 to "{}"),
                "/v1/accord/invocations" to (200 to """{"invocations":[]}"""),
                "/v1/accord/events" to (200 to """{"drills":[{"event_type":"drill","invocation_id":"d1","recorded_at":"2026-09-01T07:00:00Z"}],"announcements":[]}"""),
            ),
        )
        try {
            val vm = vm(node)
            vm.settled()
            assertEquals(listOf("d1"), vm.drills.value.map { it.invocationId })
            assertNull(vm.error.value)
            node.answer("/v1/accord/events", 500, "")
            vm.refresh()
            vm.settled()
            assertEquals(listOf("d1"), vm.drills.value.map { it.invocationId })
            assertNull(vm.error.value)
        } finally {
            node.server.stop(0)
        }
    }

    // csd-case: CSD-067 drill_node=refused
    @Test
    fun aDeclinedActIsSaidByItsReasonAndNeverByItsStatus() = runBlocking {
        for ((answer, said) in listOf(
            (409 to """{"error":"accord.invoke.wrong_key","reason_id":"accord.invoke.wrong_key","detail":"the token holds another key"}""") to "the token holds another key",
            (422 to "") to "mobile.accord_declined_no_reason",
            (501 to "") to "mobile.provision_holder_err_pkcs11",
        )) {
            val node = node78("/v1/accord/drill" to answer)
            try {
                val vm = vm(node, NodeEdition.EDITION_2)
                vm.settled()
                vm.setHolderKeyLabel("A1")
                vm.initiateDrill("", "urn:ckt:sha-256:AAAA", "/usb", "dummy-pin")
                vm.idle()
                assertEquals(said, vm.error.value, "$answer")
                assertEquals(1, node.asked.count { it == "/v1/accord/drill" }, "a declined act is not sent again")
            } finally {
                node.server.stop(0)
            }
        }
    }

    @Test
    fun the06RefusalIdsHaveEnglish() {
        val en = javaClass.classLoader.getResource("localization/en.json")!!.readText()
        val root = Json.parseToJsonElement(en).jsonObject
        fun at(path: String): String? {
            var cur: kotlinx.serialization.json.JsonElement = root
            for (part in path.split(".")) cur = (cur as? kotlinx.serialization.json.JsonObject)?.get(part) ?: return null
            return (cur as? kotlinx.serialization.json.JsonPrimitive)?.content
        }
        for (id in listOf(
            "accord.waiting", "accord.invoke.bad_request", "accord.invoke.wrong_key", "accord.invoke.sign_failed",
            "accord.holders_not_judged", "auth.loopback_only",
        )) assertTrue(!at(id).isNullOrBlank(), id)
    }
}
