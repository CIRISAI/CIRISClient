package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AgentRateGovernor
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.AgentRead
import ai.ciris.mobile.shared.models.PartnershipOptionsDto
import ai.ciris.mobile.shared.models.PartnershipRequestsInMemory
import ai.ciris.mobile.shared.ui.screens.PartnershipAnswer
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * **What a consent change came to** (CSD-054; CIRISClient#687, #629, #727, #701), over a real socket and in the bodies
 * CIRISAgent sends (`routes/consent.py`, `routes/partnership.py`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ConsentOutcomesTest {

    /** The view model's thread is this test's own: what it does happens while a test waits ([pump]), and nowhere else. */
    private val main = StandardTestDispatcher()
    private val made = mutableListOf<ViewModel>()
    private val threads = Executors.newCachedThreadPool()

    @Volatile private var person = "u"
    private val kept = PartnershipRequestsInMemory()

    private val status = "GET /v1/consent/status"
    private val waiting = "GET /v1/consent/partnership/status"
    private val options = "GET /v1/partnership/options"
    private val grant = "POST /v1/consent/grant"

    private fun record(stream: String) = """{"has_consent":true,"user_id":"u","stream":"$stream","granted_at":"2026-12-20T07:00:00+00:00","expires_at":null}"""
    private fun request(word: String) = """{"current_stream":"anonymous","partnership_status":"$word","message":"-"}"""

    /** The AI assistant, as each test changes it. An answer is made when it is asked for, so that it can wait or change. */
    private val answers = ConcurrentHashMap<String, () -> Pair<Int, String>>(
        mapOf(
            status to { 200 to record("anonymous") },
            "GET /v1/consent/streams" to {
                200 to """{"streams":{"temporary":{"name":"Temporary","description":"d","duration_days":14,"auto_forget":true,"learning_enabled":false},"partnered":{"name":"Partnered","description":"d","learning_enabled":true,"requires_categories":true}},"default":"temporary"}"""
            },
            waiting to { 200 to request("none") },
            "GET /v1/consent/impact" to { 404 to """{"detail":"No consent data found"}""" },
            "GET /v1/consent/audit" to { 200 to "[]" },
            "GET /v1/auth/me" to { 200 to """{"user_id":"$person"}""" },
            options to {
                200 to """{"success":true,"data":{"required_categories":["interaction","preference","improvement"],"optional_categories":["research","sharing"],"revocation":"Can be revoked at any time"}}"""
            },
            grant to { 200 to """{"user_id":"u","stream":"temporary","categories":[],"granted_at":"2026-12-24T07:00:00Z","expires_at":null,"last_modified":"2026-12-24T07:00:00Z","impact_score":0.0,"attribution_count":0}""" },
        )
    )
    private val asked = CopyOnWriteArrayList<String>()
    private val granted = CopyOnWriteArrayList<JsonObject>()

    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = threads
        createContext("/") { ex ->
            val name = "${ex.requestMethod} ${ex.requestURI.path}"
            val sent = ex.requestBody.use { it.readBytes() }.decodeToString()
            if (name == grant) granted += Json.parseToJsonElement(sent).jsonObject
            asked += name
            val (code, body) = answers[name]?.invoke() ?: (404 to "no such route on this node or its brain")
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(code, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        start()
    }

    @BeforeTest fun setUp() {
        noPause()
        Dispatchers.setMain(main)
    }

    // lint: test-scheduler-main -- Main is a StandardTestDispatcher: the cancelled view models are run to their end here, and stopViewModels() would wait forever.
    @AfterTest
    fun tearDown() {
        made.forEach { it.viewModelScope.cancel() }
        main.scheduler.runCurrent()
        Dispatchers.resetMain()
        server.stop(0)
        threads.shutdownNow()
        noPause()
    }

    /** After a 429 the client pauses for this host, process-wide, and on this test's clock that pause has no end. */
    private fun noPause() = runBlocking { AgentRateGovernor.resetForTests() }

    private fun page() = ConsentViewModel(CIRISApiClient("http://127.0.0.1:${server.address.port}", "tok"), requestsOut = kept).also { made += it }

    private fun awaitThat(what: String, met: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000L
        while (!met()) {
            if (System.nanoTime() > end) fail("timed out waiting for: $what; asked $asked")
            pump()
        }
    }

    private fun pump() {
        main.scheduler.runCurrent()
        Thread.sleep(10)
    }

    /** The page with everything of this visit answered. */
    private fun opened() = page().also { vm ->
        vm.startPolling()
        awaitThat("the visit's reads") { !vm.isLoading.value && vm.partnershipOptions.value != null }
    }

    private fun times(route: String) = asked.count { it == route }

    // ── the request, and what it names (#629) ────────────────────────────────

    // csd-case: CSD-054 request=done
    @Test
    fun aPartnershipRequestNamesTheCategoriesTheAssistantNamed() {
        answers[grant] = {
            // The answer of CIRISAgent 3.1.1 to a request that names none (services/governance/consent/service.py).
            if (granted.last()["categories"]!!.jsonArray.isEmpty()) 400 to """{"detail":"PARTNERED requires at least one category"}"""
            else { answers[waiting] = { 200 to request("pending") }; 200 to """{"user_id":"u","stream":"anonymous","categories":[],"granted_at":"2026-12-24T07:00:00Z","expires_at":null,"last_modified":"2026-12-24T07:00:00Z","impact_score":0.0,"attribution_count":0}""" }
        }
        val vm = opened()
        vm.requestPartnership()
        awaitThat("the request") { !vm.isLoading.value && granted.size == 1 }
        val sent = granted.single()
        assertEquals("partnered", sent["stream"]!!.jsonPrimitive.content)
        assertEquals(listOf("interaction", "preference", "improvement"), sent["categories"]!!.jsonArray.map { it.jsonPrimitive.content }, "the required ones, and none of the optional ones")
        assertFalse("reason" in sent, "the person gave no reason, so none is sent in their name")
        assertNull(vm.writeOutcome.value)
        assertEquals(PartnershipAnswer.PENDING, vm.consentData.value.partnership)
    }

    /** Assistant 3.1.3: being a partner is the person's own choice. For the owner nobody has to answer, and the record says it. */
    @Test
    fun anOwnersRequestIsAPartnershipAtOnceAndIsNoNewsOnTheNextVisit() {
        answers[grant] = {
            answers[status] = { 200 to record("partnered") }
            answers[waiting] = { 200 to request("partnered") }
            200 to "{}"
        }
        val vm = opened()
        vm.requestPartnership()
        awaitThat("the record after it") { !vm.isLoading.value && vm.consentData.value.currentStream == "partnered" }
        assertEquals(PartnershipAnswer.NONE, vm.consentData.value.partnership, "the stream says it; there is no request and no answer to one")
        vm.startPolling()
        awaitThat("the next visit") { !vm.isLoading.value }
        assertEquals(PartnershipAnswer.NONE, vm.consentData.value.partnership)
    }

    /** Somebody who isn't the owner waits for the owner, and the page changes by itself when the answer is yes. */
    @Test
    fun aRequestThatTheOwnerAcceptsBecomesThePartneredStream() {
        answers[waiting] = { 200 to request("pending") }
        val vm = opened()
        assertEquals(PartnershipAnswer.PENDING, vm.consentData.value.partnership)
        answers[status] = { 200 to record("partnered") }
        answers[waiting] = { 200 to request("partnered") }
        main.scheduler.advanceTimeBy(60_000)
        awaitThat("the partnered record") { !vm.isLoading.value && vm.consentData.value.currentStream == "partnered" }
        assertEquals(PartnershipAnswer.NONE, vm.consentData.value.partnership)
    }

    private fun saysOn(vm: ConsentViewModel, what: String): PartnershipAnswer {
        vm.startPolling()
        awaitThat(what) { !vm.isLoading.value }
        return vm.consentData.value.partnership
    }

    /** After an owner's no the AI assistant says `none`, as if nobody had asked. The app was closed in between. */
    @Test
    fun aRequestThatIsGoneWithNoYesIsSaidOnceAndOnlyToWhoeverAsked() {
        answers[waiting] = { 200 to request("pending") }
        assertEquals(PartnershipAnswer.PENDING, opened().consentData.value.partnership)

        answers[waiting] = { 200 to request("none") }
        person = "somebody else"
        assertEquals(PartnershipAnswer.NONE, opened().consentData.value.partnership, "they asked for nothing")
        person = "u"
        val vm = opened()
        assertEquals(PartnershipAnswer.NOT_ACCEPTED, vm.consentData.value.partnership)
        assertEquals("anonymous", vm.consentData.value.currentStream)
        assertEquals(PartnershipAnswer.NONE, saysOn(vm, "the next visit"), "once")
    }

    @Test
    fun aRequestThatGoesWhileThePageIsOpenIsSaidThere() {
        answers[waiting] = { 200 to request("pending") }
        val vm = opened()
        answers[waiting] = { 200 to request("none") }
        main.scheduler.advanceTimeBy(60_000)
        awaitThat("the no") { !vm.isLoading.value && vm.consentData.value.partnership == PartnershipAnswer.NOT_ACCEPTED }
    }

    /** Whoever chooses another stream meanwhile has no no to hear, and neither has whoever became a partner. */
    @Test
    fun aRequestThatEndedOtherwiseIsNoNo() {
        answers[waiting] = { 200 to request("pending") }
        val vm = opened()
        answers[grant] = { answers[waiting] = { 200 to request("none") }; 200 to "{}" }
        vm.changeStream("temporary")
        awaitThat("the change") { !vm.isLoading.value }
        assertEquals(PartnershipAnswer.NONE, vm.consentData.value.partnership)

        answers[waiting] = { 200 to request("pending") }
        saysOn(vm, "asked again")
        answers[waiting] = { 200 to request("partnered") }
        assertEquals(PartnershipAnswer.NONE, saysOn(vm, "accepted"))
        answers[waiting] = { 200 to request("none") }
        assertEquals(PartnershipAnswer.NONE, saysOn(vm, "ended later by the person"))
    }

    /** An assistant that says itself how the request ended is believed, on a device that never saw it wait too. Once. */
    @Test
    fun theAssistantsOwnWordForTheEndIsTaken() {
        fun ended(state: String, at: Int) = """{"current_stream":"anonymous","partnership_status":"none","message":"-","last_request":{"state":"$state","at":"$at"}}"""
        answers[waiting] = { 200 to ended("declined", 1) }
        val vm = opened()
        assertEquals(PartnershipAnswer.NOT_ACCEPTED, vm.consentData.value.partnership)
        assertEquals(PartnershipAnswer.NONE, saysOn(vm, "the next visit"))
        answers[waiting] = { 200 to ended("declined", 2) }
        assertEquals(PartnershipAnswer.NOT_ACCEPTED, saysOn(vm, "another request"))
        answers[waiting] = { 200 to request("pending") }
        saysOn(vm, "a third one")
        answers[waiting] = { 200 to ended("withdrawn", 3) }
        assertEquals(PartnershipAnswer.NONE, saysOn(vm, "taken back"))
        // It says that there was none: its word, and not the device's memory.
        answers[waiting] = { 200 to request("pending") }
        saysOn(vm, "a fourth one")
        answers[waiting] = { 200 to """{"current_stream":"anonymous","partnership_status":"none","message":"-","last_request":null}""" }
        assertEquals(PartnershipAnswer.NONE, saysOn(vm, "none was asked"))
    }

    /** 3.1.3 has none of these routes; on an older assistant they would list who else asked. */
    @Test
    fun nobodyElsesRequestIsAskedFor() {
        val vm = opened()
        vm.refresh()
        awaitThat("a refresh") { !vm.isLoading.value && vm.partnershipOptions.value != null }
        assertEquals(setOf(options), asked.filter { "/v1/partnership/" in it }.toSet())
    }

    // csd-case: CSD-054 options=failed
    @Test
    fun nothingIsSentWhileTheAssistantHasNotNamedTheCategories() {
        val out = CountDownLatch(1)
        answers[options] = { out.await(10, TimeUnit.SECONDS); 503 to "{}" }
        val vm = page()
        vm.startPolling()
        awaitThat("the record") { !vm.isLoading.value }
        vm.requestPartnership()
        assertFalse(vm.isLoading.value, "nothing was sent, so nothing is out")
        out.countDown()
        awaitThat("the failed options read") { vm.partnershipOptions.value is AgentRead.Failed }
        vm.requestPartnership()
        assertFalse(vm.isLoading.value)
        assertEquals(emptyList<JsonObject>(), granted.toList())

        assertNull(partnershipCategories(null))
        assertNull(partnershipCategories(AgentRead.AdminOnly))
        assertNull(partnershipCategories(AgentRead.Ok(PartnershipOptionsDto())), "an answer that names none is no list either")
    }

    // ── what a write came to (#687, #727) ────────────────────────────────────

    // csd-case: CSD-054 switch=refused
    @Test
    fun aRefusedChangeKeepsTheRecordAndSaysWhy() {
        val refusals = listOf(
            400 to """{"detail":"PARTNERED requires at least one category"}""",
            401 to """{"detail":"Invalid session token"}""",
            423 to """{"detail":{"kind":"stopped_by_owner","message":"This agent was stopped by its owner","since":"2026-12-24T07:00:00Z"}}""",
            429 to """{"detail":"Too many requests.","error":"rate_limit_exceeded","retry_after":1}""",
        )
        val vm = opened()
        val reads = times(status)
        for (refusal in refusals) {
            answers[grant] = { refusal }
            vm.changeStream("temporary")
            awaitThat("the refusal ${refusal.first}") { !vm.isLoading.value }
            val outcome = assertIs<ConsentWriteOutcome.Refused>(vm.writeOutcome.value, "HTTP ${refusal.first}")
            assertFalse(outcome.because.orEmpty().let { "HTTP" in it || refusal.first.toString() in it }, "a status is no reason: ${outcome.because}")
            assertEquals("anonymous", vm.consentData.value.currentStream)
        }
        assertEquals(reads, times(status), "a no changed nothing, so nothing is read again")
        answers[grant] = { 200 to "{}" }
        vm.changeStream("temporary")
        assertNull(vm.writeOutcome.value, "the last no is gone with the next press")
    }

    // csd-case: CSD-054 request=refused
    @Test
    fun aRefusedRequestIsNoRequestThatWaits() {
        answers[grant] = { 400 to """{"detail":"Partnership is closed"}""" }
        val vm = opened()
        vm.requestPartnership()
        awaitThat("the refusal") { !vm.isLoading.value }
        assertEquals(ConsentWriteOutcome.Refused("Partnership is closed"), vm.writeOutcome.value)
        assertEquals(PartnershipAnswer.NONE, vm.consentData.value.partnership)
    }

    // csd-case: CSD-054 switch=failed
    @Test
    fun noAnswerToAChangeIsNotANoAndTheRecordIsReadAgain() {
        val vm = opened()
        val reads = times(status)
        answers[grant] = { answers[status] = { 200 to record("temporary") }; 502 to "bad gateway" }   // it landed, and its answer was lost
        vm.changeStream("temporary")
        awaitThat("the record after it") { !vm.isLoading.value && times(status) == reads + 1 }
        assertEquals(ConsentWriteOutcome.NotKnown, vm.writeOutcome.value)
        assertEquals("temporary", vm.consentData.value.currentStream)
        vm.refresh()
        assertNull(vm.writeOutcome.value, "Refresh asks everything again, and the last outcome goes with it")
    }

    // csd-case: CSD-054 request=failed
    @Test
    fun noAnswerToARequestIsReadAgainToo() {
        val vm = opened()
        val reads = times(status)
        answers[grant] = { answers[waiting] = { 200 to request("pending") }; 504 to "" }
        vm.requestPartnership()
        awaitThat("the record after it") { !vm.isLoading.value && times(status) == reads + 1 }
        assertEquals(ConsentWriteOutcome.NotKnown, vm.writeOutcome.value)
        assertEquals(PartnershipAnswer.PENDING, vm.consentData.value.partnership)
    }

    @Test
    fun aSecondPressWhileOneIsOutSendsNothing() {
        val out = CountDownLatch(1)
        val vm = opened()
        val answer = answers.getValue(grant)
        answers[grant] = { out.await(10, TimeUnit.SECONDS); answer() }
        vm.changeStream("temporary")
        vm.changeStream("temporary")
        vm.requestPartnership()
        awaitThat("the first one") { granted.size == 1 }
        out.countDown()
        awaitThat("its end") { !vm.isLoading.value }
        assertEquals(1, granted.size)
    }

    // ── an answer that is said once (#727) ───────────────────────────────────

    // csd-case: CSD-054 record.answer=answered
    @Test
    fun theReadThatHearsTheAnswerDrawsIt() {
        for ((word, answer) in mapOf("rejected" to PartnershipAnswer.DECLINED, "deferred" to PartnershipAnswer.UNDECIDED, "failed" to PartnershipAnswer.UNDECIDED, "accepted" to PartnershipAnswer.ACCEPTED)) {
            var left = 1
            answers[waiting] = { 200 to request(if (left-- > 0) word else "none") }
            assertEquals(answer, opened().consentData.value.partnership, word)
        }
        assertEquals(PartnershipAnswer.NONE, partnershipAnswerOf("a word of tomorrow"))
    }

    @Test
    fun anAnswerThePollHearsIsDrawnWithTheRecordItAsksFor() {
        answers[waiting] = { 200 to request("pending") }
        val vm = opened()
        assertEquals(PartnershipAnswer.PENDING, vm.consentData.value.partnership)
        val before = times(waiting)
        answers[waiting] = { if (times(waiting) == before + 1) 200 to request("rejected") else 200 to request("none") }
        main.scheduler.advanceTimeBy(60_000)
        awaitThat("the answer") { !vm.isLoading.value && vm.consentData.value.partnership == PartnershipAnswer.DECLINED }
        assertEquals(before + 2, times(waiting), "heard once, and the record that draws it says `none` by then")
    }

    @Test
    fun anAnswerThatWasHeardIsNotDrawnBesideAQuestionThatFailed() {
        answers[waiting] = { 200 to request("pending") }
        val vm = opened()
        val before = times(waiting)
        answers[waiting] = { if (times(waiting) == before + 1) 200 to request("rejected") else 500 to "" }
        main.scheduler.advanceTimeBy(60_000)
        awaitThat("the answer") { !vm.isLoading.value && vm.consentData.value.partnership == PartnershipAnswer.DECLINED }
        assertNull(vm.consentData.value.partnershipUnread, "the page can't say both that it is known and that it isn't")
    }

    /** The page was left between the answer and the record that would have drawn it. It is said on the next visit. */
    @Test
    fun anAnswerHeardByAReadThatWasLeftIsNotLost() {
        val out = CountDownLatch(1)
        var left = 1
        answers[waiting] = { 200 to request(if (left-- > 0) "rejected" else "none") }
        answers["GET /v1/consent/audit"] = { out.await(10, TimeUnit.SECONDS); 200 to "[]" }
        val vm = page()
        vm.startPolling()
        awaitThat("the audit, asked after the answer") { times("GET /v1/consent/audit") == 1 }
        vm.stopPolling()
        answers["GET /v1/consent/audit"] = { 200 to "[]" }
        vm.startPolling()
        awaitThat("the next visit") { !vm.isLoading.value }
        assertEquals(PartnershipAnswer.DECLINED, vm.consentData.value.partnership)
        out.countDown()
        vm.refresh()
        awaitThat("a refresh") { !vm.isLoading.value }
        assertEquals(PartnershipAnswer.NONE, vm.consentData.value.partnership, "drawn once, and the AI assistant holds none")
    }

    /** The read that heard it ended with no page open: what it published nobody saw, so the next visit says it. */
    @Test
    fun anAnswerOfAReadThatEndedAfterThePageWasLeftIsSaidOnTheNextVisit() {
        val out = CountDownLatch(1)
        var left = 1
        answers[waiting] = { 200 to request(if (left-- > 0) "rejected" else "none") }
        answers["GET /v1/consent/audit"] = { out.await(10, TimeUnit.SECONDS); 200 to "[]" }
        val vm = page()
        vm.startPolling()
        awaitThat("the audit, asked after the answer") { times("GET /v1/consent/audit") == 1 }
        vm.stopPolling()
        out.countDown()
        awaitThat("the end of that read") { !vm.isLoading.value }
        vm.startPolling()
        awaitThat("the next visit") { !vm.isLoading.value }
        assertEquals(PartnershipAnswer.DECLINED, vm.consentData.value.partnership)
    }

    /** It is said once, so an ask that is out when the page is left, by the poll or by the read, is heard all the same. */
    @Test
    fun anAnswerOnItsWayWhenThePageIsLeftIsSaidLater() {
        val vm = page()
        fun lateNo(): CountDownLatch {
            val out = CountDownLatch(1)
            val before = times(waiting)
            answers[waiting] = { if (times(waiting) == before + 1) { out.await(10, TimeUnit.SECONDS); 200 to request("rejected") } else 200 to request("none") }
            return out
        }
        fun saidByAndBy(what: String) = awaitThat("the answer to $what") {
            when {
                vm.isLoading.value -> false
                vm.consentData.value.partnership == PartnershipAnswer.DECLINED -> true
                else -> { vm.refresh(); false }
            }
        }

        answers[waiting] = { 200 to request("pending") }
        vm.startPolling()
        awaitThat("a request that waits") { !vm.isLoading.value && vm.consentData.value.partnershipPending }
        var before = times(waiting)
        var out = lateNo()
        main.scheduler.advanceTimeBy(6_000)
        awaitThat("the poll's ask") { times(waiting) == before + 1 }
        vm.stopPolling()
        out.countDown()
        vm.startPolling()
        saidByAndBy("the poll")

        before = times(waiting)
        out = lateNo()
        vm.refresh()
        awaitThat("the read's ask") { times(waiting) == before + 1 }
        vm.stopPolling()
        vm.startPolling()
        out.countDown()
        saidByAndBy("the read")
    }

    @Test
    fun anAnswerOnItsWayWhenTheSessionEndsIsNotTheNextPersons() {
        val out = CountDownLatch(1)
        answers[waiting] = { if (times(waiting) == 1) { out.await(10, TimeUnit.SECONDS); 200 to request("rejected") } else 200 to request("none") }
        val vm = page()
        vm.startPolling()
        awaitThat("the ask") { times(waiting) == 1 }
        vm.stopPolling()
        vm.resetSession()
        out.countDown()
        repeat(30) { pump() }
        vm.startPolling()
        awaitThat("the next person's page") { !vm.isLoading.value }
        assertEquals(PartnershipAnswer.NONE, vm.consentData.value.partnership)
    }

    /** With no page open nobody would see the answer, and the AI assistant says it once. The next visit asks, and polls again. */
    @Test
    fun withNoPageOpenNothingPolls() {
        fun nothingAsks(vm: ConsentViewModel, what: String) {
            val asks = times(waiting)
            repeat(3) {
                main.scheduler.advanceTimeBy(20_000)
                repeat(10) { pump() }
            }
            assertEquals(asks, times(waiting), "$what: asked in the minute after the page was left")
            vm.startPolling()
            awaitThat("the next visit") { !vm.isLoading.value && times(waiting) == asks + 1 }
            assertEquals(PartnershipAnswer.PENDING, vm.consentData.value.partnership)
            main.scheduler.advanceTimeBy(6_000)
            awaitThat("the poll of the next visit") { times(waiting) == asks + 2 }
            vm.stopPolling()
        }

        answers[waiting] = { 200 to request("pending") }
        val read = CountDownLatch(1)
        answers["GET /v1/consent/audit"] = { read.await(10, TimeUnit.SECONDS); 200 to "[]" }
        val vm = page()
        vm.startPolling()
        awaitThat("the audit, asked after the answer") { times("GET /v1/consent/audit") == 1 }
        vm.stopPolling()
        read.countDown()
        awaitThat("the end of that read") { !vm.isLoading.value }
        nothingAsks(vm, "a read that said `pending`")

        answers[waiting] = { 200 to request("none") }
        val asking = opened()
        val sent = CountDownLatch(1)
        val answer = answers.getValue(grant)
        answers[grant] = { sent.await(10, TimeUnit.SECONDS); answer() }
        asking.requestPartnership()
        awaitThat("the request") { granted.size == 1 }
        asking.stopPolling()
        sent.countDown()
        awaitThat("its answer") { !asking.isLoading.value }
        answers[waiting] = { 200 to request("pending") }
        nothingAsks(asking, "a request")
    }

    // ── three more questions, each with an answer of its own (#727) ──────────

    @Test
    fun aQuestionThatWasNotAnsweredIsNotAnsweredWithNone() {
        answers[waiting] = { 503 to "{}" }
        answers["GET /v1/consent/impact"] = { 500 to "{}" }
        answers["GET /v1/consent/audit"] = { 403 to """{"detail":"Insufficient permissions"}""" }
        val unread = opened().consentData.value
        assertNull(unread.readFailure, "the record itself was read")
        assertIs<ReadFailure.Failed>(assertNotNull(unread.partnershipUnread))
        assertIs<ReadFailure.Failed>(assertNotNull(unread.impactUnread))
        assertIs<ReadFailure.Refused>(assertNotNull(unread.auditUnread))

        answers[waiting] = { 200 to request("none") }
        answers["GET /v1/consent/impact"] = { 404 to """{"detail":"No consent data found"}""" }
        answers["GET /v1/consent/audit"] = { 200 to "[]" }
        val none = opened().consentData.value
        assertEquals(listOf(null, null, null), listOf(none.partnershipUnread, none.impactUnread, none.auditUnread), "and a true none is no failure")
        assertNull(none.impactData)
    }

    // ── each visit asks anew (#701) ──────────────────────────────────────────

    /** A read that a newer one took the place of was not answered with a failure, and says nothing. */
    @Test
    fun whatIsAskedAgainIsStillBeingReadAndNotUnread() {
        val out = CountDownLatch(1)
        val answer = answers.getValue(options)
        answers[options] = { out.await(10, TimeUnit.SECONDS); answer() }
        val vm = page()
        vm.startPolling()
        val again = listOf<Pair<String, () -> Unit>>("Refresh" to { vm.refresh() }, "leaving and coming back" to { vm.stopPolling(); vm.startPolling() })
        for ((n, step) in again.withIndex()) {
            awaitThat("the ask that is out") { !vm.isLoading.value && times(options) == n + 1 }
            step.second()
            awaitThat("the new ask") { !vm.isLoading.value && times(options) == n + 2 }
            repeat(10) { pump() }
            assertNull(vm.partnershipOptions.value, step.first)
        }
        out.countDown()
        awaitThat("the answer") { vm.partnershipOptions.value is AgentRead.Ok }
    }

    @Test
    fun aVisitDrawsNothingOfTheLastOneAndNoneOfItsLateAnswers() {
        val vm = opened()
        assertEquals("anonymous", vm.consentData.value.currentStream)
        answers[grant] = { 400 to """{"detail":"no"}""" }
        vm.changeStream("temporary")
        awaitThat("a refusal to forget") { vm.writeOutcome.value != null && !vm.isLoading.value }
        vm.stopPolling()

        val first = CountDownLatch(1)
        answers[status] = { first.await(10, TimeUnit.SECONDS); 200 to record("partnered") }
        val reads = times(status)
        vm.startPolling()
        assertTrue(vm.isLoading.value)
        assertNull(vm.consentData.value.currentStream, "the last visit's record is gone before this one's is there")
        assertNull(vm.writeOutcome.value)
        assertNull(vm.partnershipOptions.value)
        awaitThat("the second visit's read") { times(status) == reads + 1 }

        vm.stopPolling()
        answers[status] = { 200 to record("temporary") }
        vm.startPolling()
        awaitThat("the third visit") { !vm.isLoading.value }
        first.countDown()
        repeat(30) { pump() }
        assertEquals("temporary", vm.consentData.value.currentStream, "the second visit's late answer is not this visit's")
    }
}
