package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.federation.GenesisVoice
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.OneThread
import ai.ciris.mobile.shared.viewmodels.TrustRootRead
import ai.ciris.mobile.shared.viewmodels.TrustRootViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * **This device's trust root, drawn over a device that answers as CIRISServer 0.7.8 does** (CSD-105,
 * `src/trust_root_api.rs`): the listing of today, the genesis people compare, a seed of signed statements, un-trusting a
 * root and trusting it again.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TrustRootScreenTest {
    private val answers = ConcurrentHashMap<String, Pair<Int, String>>()
    private val asked = CopyOnWriteArrayList<Pair<String, String>>()
    private val made = mutableListOf<TrustRootViewModel>()
    private val main = OneThread()
    private val threads = Executors.newCachedThreadPool()

    /** The call that isn't answered until [answer] lets it. */
    @Volatile private var held: String? = null
    private val answer = Semaphore(0)
    private val device = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = threads
        createContext("/") { exchange ->
            val call = "${exchange.requestMethod} ${exchange.requestURI.rawPath}"
            asked += call to exchange.requestBody.readBytes().decodeToString()
            if (call == held) answer.acquire()
            val (status, body) = answers[call] ?: (404 to "")
            val bytes = body.toByteArray()
            exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        start()
    }
    private val before = CIRISApiClient.LOCAL_NODE_URL

    private fun listing(accepts: Boolean?) =
        200 to """{"owner":"urn:owner","roots":[{"root":"humanity-accord","bundle":"$HEAD","owner_accepts":$accepts}],"entrenched":true,"banner":null,"held":2,"valid":2,"has_head":true,"forks":0,"other_roots":[],"statements":12}"""

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(main)
        FirstRunKit.arm()
        CIRISApiClient.setLocalNodeUrl("http://127.0.0.1:${device.address.port}")
        answers[LIST] = listing(true)
        answers[LINEAGE] = 200 to """{"genesis":"$GENESIS","head":"$HEAD","heads":[{"object_id":"$GENESIS","version":1,"prev":null,"family_key_id":"humanity-accord","receipts":[]},{"object_id":"$HEAD","version":2,"prev":"$GENESIS","family_key_id":"humanity-accord","receipts":[]}],"served_by":"node-1"}"""
        // The registry's frozen body, which every device since 0.7 serves here whatever root it runs on.
        answers["GET /v1/trust-root/bundle"] = 200 to """{"bundle":{"version":4},"community":null,"bundle_fingerprint":"sha256:the-registrys","charter_root_key_id":"humanity-accord","served_by":{"node_key_id":"n","accepts_this_root":true}}"""
    }

    @AfterTest
    fun tearDown() {
        FirstRunKit.disarm()
        main.letGo()
        stopViewModels(made)
        CIRISApiClient.setLocalNodeUrl(before)
        device.stop(0)
        threads.shutdownNow()
        Dispatchers.resetMain()
    }

    private fun text(tag: String) = FirstRunKit.registered[tag]?.text
    private fun has(tag: String) = tag in FirstRunKit.registered
    private fun sent(call: String) = asked.filter { it.first == call }.map { it.second }

    /** The sentence of the bundle; a key it doesn't hold is a line no person can read. */
    private fun words(key: String, vararg params: Pair<String, String>) = FirstRunKit.english.getString("mobile.trust_root_$key", params.toMap())
        .also { assertNotEquals("mobile.trust_root_$key", it, "no such sentence") }

    private fun FirstRunKit.Scene.until(what: String, holds: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000L
        while (!holds()) {
            assertTrue(System.nanoTime() < end, "$what; drawn: ${FirstRunKit.registered.mapValues { it.value.text }}; asked: ${asked.map { it.first }}")
            frames(1)
            Thread.sleep(10)
        }
    }

    /** One press, once the control takes one: what turns it on again can be drawn a frame before it is on. */
    private fun FirstRunKit.Scene.press(tag: String) = until("$tag takes no press") { TestAutomation.triggerClick(tag) }

    private fun page(use: (FirstRunKit.Scene, TrustRootViewModel) -> Unit) {
        val vm = TrustRootViewModel(CIRISApiClient(CIRISApiClient.LOCAL_NODE_URL, "owner-token")).also { made += it }
        FirstRunKit.Scene(1000, 2600, 1f, main = main) { FirstRunKit.Themed { TrustRootScreen(vm, onBack = {}, nodeUrl = "http://this-device") } }.use { use(it, vm) }
    }

    private fun FirstRunKit.Scene.read(word: String) = until("the listing isn't $word") { text("state_trust_root_roots") == word }

    // csd-case: CSD-105 roots=ok
    // csd-case: CSD-105 roots.answer=listed
    // csd-case: CSD-105 bundle=ok
    // csd-case: CSD-105 bundle.answer=shown
    @Test
    fun todaysListingAndTheGenesisThisDeviceRunsOn() = page { scene, _ ->
        scene.read("populated")
        assertTrue(has("card_trust_root_humanity_accord"), "the root has no name")
        assertTrue(text("row_trust_root_accepted_humanity_accord").orEmpty().contains(words("accepted_yes")))
        assertTrue(text("txt_trust_posture_state").orEmpty().contains(words("state_entrenched")))
        // The device sent no verdict: "nothing expires" would be its word for something it didn't say.
        for (line in listOf("valid", "halt", "bounded")) {
            assertTrue(text("row_trust_root_${line}_humanity_accord").orEmpty().contains(words("unknown")), line)
        }
        scene.until("no genesis to compare") { has("card_trust_root_served_bundle") }
        assertTrue(text("txt_trust_root_bundle_fingerprint").orEmpty().contains(GENESIS), "the registry's fingerprint isn't this device's")
        assertTrue(text("txt_trust_root_bundle_charter_root").orEmpty().contains("humanity-accord"))
        assertTrue(text("txt_trust_root_bundle_head").orEmpty().contains(HEAD))
        assertEquals(0, sent("GET /v1/trust-root/bundle").size, "the older route, on a device that has the newer one")
        assertTrue(has("btn_trust_root_untrust_humanity_accord") && !has("btn_trust_root_accept.humanity_accord"))
    }

    // csd-case: CSD-105 withdraw=done
    // csd-case: CSD-105 accept=done
    @Test
    fun anUnTrustedRootCanBeTrustedAgain() = page { scene, _ ->
        scene.read("populated")
        answers["DELETE $ROOT"] = 200 to """{"root_key_id":"humanity-accord","withdrawn":true,"records_retained":true,"entrenched":true,"banner":null}"""
        scene.press("btn_trust_root_untrust_humanity_accord")
        scene.until("un-trust asks nothing first") { has("sheet_trust_root_untrust") }
        assertEquals(words("untrust_signs_only"), text("trust_root_untrust_fact_3"), "no way back is promised here")
        assertEquals(0, sent("DELETE $ROOT").size, "sent before it was confirmed")

        answers[LIST] = listing(false)
        scene.press("btn_trust_root_untrust_confirm")
        scene.until("the way back isn't offered") { has("btn_trust_root_accept.humanity_accord") }
        assertEquals(1, sent("DELETE $ROOT").size)
        assertTrue(text("row_trust_root_accepted_humanity_accord").orEmpty().contains(words("accepted_no")))
        assertFalse(has("btn_trust_root_untrust_humanity_accord"), "there is nothing to un-trust")

        answers["POST $ROOT/accept"] = 200 to """{"root_key_id":"humanity-accord","accepted":true,"entrenched":true,"banner":null}"""
        answers[LIST] = listing(true)
        scene.press("btn_trust_root_accept.humanity_accord")
        scene.until("the root isn't trusted again") { has("btn_trust_root_untrust_humanity_accord") && has("txt_trust_root_accept_result") }
        assertEquals(words("accept_done", "root" to "humanity-accord"), text("txt_trust_root_accept_result"))
        assertFalse(has("card_trust_root_untrust_result"), "the un-trust is no longer how it stands")
        assertEquals(1, sent("POST $ROOT/accept").size)
    }

    // csd-case: CSD-105 accept=refused
    // csd-case: CSD-105 accept=failed
    @Test
    fun aRootThatCannotBeTrustedAgainSaysWhy() {
        answers[LIST] = listing(false)
        page { scene, _ ->
            scene.read("populated")
            fun press(answer: Pair<Int, String>, says: String) {
                answers["POST $ROOT/accept"] = answer
                val lists = sent(LIST).size
                scene.press("btn_trust_root_accept.humanity_accord")
                scene.until("not said: $says") { text("txt_trust_root_accept_error") == words(says) }
                scene.until("the listing isn't read again") { sent(LIST).size > lists && has("btn_trust_root_accept.humanity_accord") }
            }
            val refusals = mapOf(
                "trust_root.owner_pen_unavailable" to "refused_owner_pen", "trust_root.no_owner" to "refused_no_owner",
                "trust_root.not_in_force" to "refused_not_in_force", "trust_root.not_held" to "refused_not_held", "trust_root.accept_failed" to "refused_accept_failed",
            )
            // While it is out, nothing else can be started, and each control says so.
            held = "POST $ROOT/accept"
            TestAutomation.requestTextInput("input_trust_root_seed", "{}", clearFirst = true)
            scene.press("btn_trust_root_accept.humanity_accord")
            val off = listOf("btn_trust_root_accept.humanity_accord", "btn_trust_root_import_review")
            scene.until("off without a word") { off.all { text("${it}__reason") == FirstRunKit.english.getString("mobile.change_being_sent") } }
            for (tag in off) assertFalse(TestAutomation.triggerClick(tag), "$tag while a change is out")
            assertTrue(has("txt_trust_root_accept_sending"))
            held = null
            answer.release()
            scene.until("not answered") { !has("txt_trust_root_accept_sending") && has("btn_trust_root_accept.humanity_accord") }
            assertEquals(1, sent("POST $ROOT/accept").size, "one press, one request")

            for ((id, key) in refusals) press(409 to """{"error":"English","reason_id":"$id","detail":"raw"}""", says = key)
            press(500 to "<html>", says = "no_answer") // it may have happened
            press(404 to "", says = "accept_not_here") // a server from before 0.7.7 has no such route
        }
    }

    // csd-case: CSD-105 roots.answer=refused
    @Test
    fun offThisDeviceTheAnswerIsAFactAboutPlace() {
        answers[LIST] = 403 to """{"error":"This can only be done on the device itself, not over the network.","reason_id":"auth.loopback_only"}"""
        page { scene, _ ->
            scene.read("refused")
            assertEquals(listOf(words("loopback_only"), words("only_here_body")).joinToString("\n"), text("trust_root_loopback_only"))
            assertFalse(has("trust_root_error") || has("trust_root_empty") || has("card_trust_posture"))

            // The device's own fault has its own sentence, and is no report about its roots either.
            answers[LIST] = 503 to """{"error":"This device couldn't read its genesis records.","reason_id":"trust_root.genesis_unreadable","detail":"disk"}"""
            scene.press("btn_trust_root_refresh")
            scene.until("the fault isn't named") { has("trust_root_error") }
            assertEquals(words("refused_genesis_unreadable"), text("trust_root_error"))
        }
    }

    // csd-case: CSD-105 roots=failed
    // csd-case: CSD-105 bundle.answer=not_in_force
    @Test
    fun aDeviceBeforeItsGenesisSaysSoAndNamesNoLegItWasNotTold() {
        answers[LIST] = 500 to ""
        answers[LINEAGE] = 409 to """{"error":"This device isn't running on the bundle it carries yet, so it serves none.","reason_id":"trust_root.bundle_not_in_force"}"""
        page { scene, _ ->
            scene.read("error")
            assertEquals(listOf(words("read_failed"), words("read_failed_body")).joinToString("\n"), text("trust_root_error"), "a status or an exception is for the log")
            answers[LIST] = 200 to """{"owner":null,"roots":[],"entrenched":false,"banner":"PRE-GENESIS","held":0,"valid":0,"has_head":false,"forks":0,"other_roots":[],"statements":0}"""
            scene.press("btn_trust_root_refresh")
            scene.read("empty")
            assertTrue(text("txt_trust_posture_state").orEmpty().contains(words("state_not_rooted")))
            scene.until("no word about its seed") { has("trust_root_bundle_not_in_force") }
        }
    }

    /** Before 0.7 there is no lineage to read, and the seed is served at the older route. */
    // csd-case: CSD-105 bundle.answer=not_here
    @Test
    fun anOlderServerIsStillAskedForItsSeedWhereItServesIt() {
        answers.remove(LINEAGE)
        answers["GET /v1/trust-root/bundle"] = 200 to """{"bundle":{"version":3},"community":null,"bundle_fingerprint":"sha256:its-own","charter_root_key_id":"humanity-accord","served_by":"node-1"}"""
        page { scene, _ ->
            scene.until("its seed isn't read") { has("card_trust_root_served_bundle") }
            assertTrue(text("txt_trust_root_bundle_fingerprint").orEmpty().contains("sha256:its-own"))
            assertFalse(has("txt_trust_root_bundle_head"), "it was told of no head")
        }
    }

    // csd-case: CSD-105 adopt_seed=done:placed
    // csd-case: CSD-105 adopt_seed=done:waiting
    // csd-case: CSD-105 adopt_seed=refused
    @Test
    fun aSeedIsSentAsItsStatementsAndItsConfirmSaysWhatThatDoes() = page { scene, _ ->
        scene.read("populated")
        fun paste(seed: String) {
            TestAutomation.requestTextInput("input_trust_root_seed", seed, clearFirst = true)
            scene.until("not typed") { TestAutomation.inputValue("input_trust_root_seed") == seed }
            scene.press("btn_trust_root_import_review")
        }

        // A bundle of the earlier form: it names a root, and this device can read nothing of it.
        paste("""{"version":3,"family_key_id":"humanity-accord"}""")
        scene.until("nothing said of a file that is no seed") { has("trust_root_import_not_json") }
        assertEquals(words("import_not_a_seed"), text("trust_root_import_not_json"))
        assertFalse(has("sheet_trust_root_import"))

        val voice = GenesisVoice.hex(GenesisVoice.of("humanity-accord"))
        paste("""{"statements":["$voice"],"served_by":"another-device"}""")
        scene.until("adopting asks nothing first") { has("sheet_trust_root_import") }
        assertEquals(words("import_adds", "root" to "humanity-accord"), text("trust_root_import_fact_2"), "the root the statements name")
        assertEquals(words("import_signed_by_holders"), text("trust_root_import_fact_3"))
        assertEquals(0, sent(IMPORT).size)

        fun adopt(answer: Pair<Int, String>, tag: String, said: String) {
            answers[IMPORT] = answer
            val sent = sent(IMPORT).size
            if (sent > 0) scene.press("btn_trust_root_import_review") // the first one is asked about already
            scene.until("no confirm") { has("sheet_trust_root_import") }
            scene.press("btn_trust_root_import_confirm")
            scene.until("not said: $said") { text(tag) == said }
            assertEquals(sent + 1, sent(IMPORT).size)
        }
        adopt(200 to """{"placed":2,"entrenched":true,"banner":null}""", "txt_trust_root_import_placed", words("import_placed", "count" to "2"))
        assertEquals("""{"statements":["$voice"]}""", sent(IMPORT).single(), "the device reads the statements and nothing else")
        assertFalse(has("txt_trust_root_import_accepted"), "an adopt trusts nothing")
        adopt(200 to """{"placed":0,"entrenched":true,"banner":null}""", "txt_trust_root_import_waiting", words("import_waiting"))
        adopt(
            409 to """{"error":"This device didn't accept those genesis statements.","reason_id":"trust_root.import_refused","detail":"genesis_bundle_not_anchored"}""",
            "trust_root_import_error", words("refused_import"),
        )
        adopt(
            400 to """{"error":"The request must list the genesis statements, each in base64.","reason_id":"trust_root.malformed_body"}""",
            "trust_root_import_error", words("refused_bad_bundle"),
        )
    }

    @Test
    fun whatAnEarlierVisitSaidIsNotSaidAgain() {
        answers["DELETE $ROOT"] = 422 to """{"error":"English","reason_id":"trust_root.withdraw_failed","detail":"raw"}"""
        val vm = TrustRootViewModel(CIRISApiClient(CIRISApiClient.LOCAL_NODE_URL, "owner-token")).also { made += it }
        fun visit(use: (FirstRunKit.Scene) -> Unit) {
            FirstRunKit.registered.clear()
            val lists = sent(LIST).size
            FirstRunKit.Scene(1000, 2600, 1f, main = main) { FirstRunKit.Themed { TrustRootScreen(vm, onBack = {}, nodeUrl = "n") } }.use { scene ->
                scene.until("the page doesn't ask anew") { sent(LIST).size > lists && vm.read.value is TrustRootRead.Loaded }
                scene.frames(5)
                scene.read("populated")
                use(scene)
            }
        }
        visit { scene ->
            scene.press("btn_trust_root_untrust_humanity_accord")
            scene.until("no confirm") { has("sheet_trust_root_untrust") }
            scene.press("btn_trust_root_untrust_confirm")
            scene.until("the no isn't said") { has("trust_root_untrust_error") }
            assertEquals(words("refused_withdraw_failed"), text("trust_root_untrust_error"))
        }
        visit { scene ->
            assertFalse(has("trust_root_untrust_error"), "the last visit's answer on a page just opened")
            scene.press("btn_trust_root_untrust_humanity_accord")
            scene.until("no confirm") { has("sheet_trust_root_untrust") }
        }
        visit { scene ->
            assertFalse(has("sheet_trust_root_untrust"), "a question nobody asked on this visit")
        }
    }

    private companion object {
        const val GENESIS = "9f3a11"
        const val HEAD = "77c0de"
        const val LIST = "GET /v1/trust-root"
        const val LINEAGE = "GET /v1/trust-root/lineage-head"
        const val ROOT = "/v1/trust-root/humanity-accord"
        const val IMPORT = "POST /v1/trust-root/import"
    }
}
