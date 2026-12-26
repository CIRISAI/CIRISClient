package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.AccordHaltStatusResponse
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.ui.screens.federation.ConstitutionalScreen
import ai.ciris.mobile.shared.viewmodels.AccordRead
import ai.ciris.mobile.shared.viewmodels.AccordViewModel
import ai.ciris.mobile.shared.viewmodels.FinalGenesisViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * **The accord page over a device that answers as CIRISServer 0.7.8 does** (CSD-067, `src/accord_waiting.rs`): what waits
 * for another holder and what is history, a refusal beside a failure, and why a holder's button is off. No act is ever
 * sent: a halt and a drill need a security key, and nothing here presses their button while it is on.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AccordPageDrawnTest {
    private val answers = ConcurrentHashMap<String, Pair<Int, String>>()
    private val asked = CopyOnWriteArrayList<String>()
    private val made = mutableListOf<ViewModel>()
    private val threads = Executors.newCachedThreadPool()
    private val device = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = threads
        createContext("/") { exchange ->
            val call = "${exchange.requestMethod} ${exchange.requestURI.rawPath}"
            asked += call
            exchange.requestBody.readBytes()
            val (status, body) = answers[call] ?: (404 to "")
            val bytes = body.toByteArray()
            exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        start()
    }
    private val before = CIRISApiClient.LOCAL_NODE_URL
    private val wordsBefore = LocalizationHelper.getManager()

    private val one = "urn:ietf:params:oauth:ckt:sha-256:lu4E9zfCraWxZAUp6akry3PzMJjGSAX9xvv-iktfqjk"
    private val two = "urn:ietf:params:oauth:ckt:sha-256:mkABfy3E4WaNxm51g02c43ZODhR3EAxaPxpnZGSpMt0"

    /** A row as both lists name it; [more] is what its kind adds. */
    private fun event(id: String, kind: String, wire: String, at: String, more: String = "") =
        """"row_id":"$id","kind":"$kind","invocation_kind":"$wire","signer":"$one","signer_holder":true,"asserted_at_ms":1,"asserted_at":"$at","accord_root":"humanity-accord","withdrawn":false$more"""

    private val halt = event(HALT, "halt", "CONSTITUTIONAL", "2026-12-20T07:00:00+00:00", ""","in_force_here":false,"standing_reading":"this_node"""")
    private val drill = event(DRILL, "drill", "drill", "2026-12-21T07:00:00+00:00")
    private val confirming = event(VOICE, "confirmed", "lifecycle:confirmed", "2026-12-22T07:00:00+00:00")

    private fun events(vararg rows: String) =
        200 to """{"since_ms":0,"events":[${rows.joinToString(",") { "{$it}" }}],"drills":[],"announcements":[],"halt_standing":"…"}"""

    private fun counted(row: String, id: String, met: Boolean, signers: String, threshold: Int) =
        """{$row,"invocation_id":"$id","quorum_met":$met,"valid_signers":[$signers],"quorum_threshold":$threshold,"roster_member_ids":["$one","$two"]}"""

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(PageThread)
        FirstRunKit.arm()
        LocalizationHelper.setManager(FirstRunKit.english)
        CIRISApiClient.setLocalNodeUrl("http://127.0.0.1:${device.address.port}")
        answers["GET /v1/accord/halt-status"] = 200 to """{"halted":false,"lapsed":false,"halt":null,"record":null}"""
        answers["GET /v1/accord/holders"] = 200 to """{"holders":[{"identity_ref":"$one","hardware_class":"YubiKey_5_FIPS","pq_custody":"removable_offline","record":"00"}]}"""
        answers["GET /v1/accord/invocations"] = 200 to """{"invocations":[],"halt_standing":"…"}"""
        answers["GET /v1/accord/events"] = events()
    }

    @AfterTest
    fun tearDown() {
        FirstRunKit.disarm()
        LocalizationHelper.setManager(wordsBefore)
        stopViewModels(made)
        CIRISApiClient.setLocalNodeUrl(before)
        device.stop(0)
        threads.shutdownNow()
        Dispatchers.resetMain()
    }

    private fun text(tag: String) = FirstRunKit.registered[tag]?.text
    private fun has(tag: String) = tag in FirstRunKit.registered

    /** The sentence of the bundle; a key it doesn't hold is a line no person can read. */
    private fun words(key: String, vararg params: Pair<String, String>) = FirstRunKit.english.getString("mobile.$key", params.toMap())
        .also { assertNotEquals("mobile.$key", it, "no such sentence") }

    private fun FirstRunKit.Scene.until(what: String, holds: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000L
        while (!holds()) {
            assertTrue(System.nanoTime() < end, "$what; drawn: ${FirstRunKit.registered.mapValues { it.value.text }}; asked: $asked")
            frames(1)
            Thread.sleep(10)
        }
    }

    /** One press, once the control takes one: what turns it on again can be drawn a frame before it is on. */
    private fun FirstRunKit.Scene.press(tag: String) = until("$tag takes no press") { TestAutomation.triggerClick(tag) }

    private fun page(edition: NodeEdition = NodeEdition.EDITION_2, inHand: ai.ciris.mobile.shared.ui.shell.InHand = ai.ciris.mobile.shared.ui.shell.InHand.Connected, use: (FirstRunKit.Scene, AccordViewModel) -> Unit) {
        val api = CIRISApiClient(CIRISApiClient.LOCAL_NODE_URL, "owner-token")
        val vm = AccordViewModel(api, edition = { edition }).also { made += it }
        val genesis = FinalGenesisViewModel(api).also { made += it }
        FirstRunKit.Scene(1000, 2600, 1f) {
            FirstRunKit.Themed { AccordScreen(vm, genesis, onBack = {}, nodeEdition = edition, inHand = inHand) }
        }.use { scene ->
            if (inHand == ai.ciris.mobile.shared.ui.shell.InHand.Connected) scene.until("the page still loads") {
                !vm.loading.value && listOf("state_accord_pending", "state_accord_history").none { text(it) in listOf(null, "loading") }
            }
            scene.frames(3)
            use(scene, vm)
        }
    }

    /** The halt is never hidden (CSD-067 section 2.0): connected to another device it is the one act left, and says where it goes from. */
    @Test
    fun connectedToAnotherDeviceTheHaltStaysAndSaysWhereItGoesFrom() {
        var back = 0
        page(inHand = ai.ciris.mobile.shared.ui.shell.InHand.Elsewhere("Study") { back++ }) { scene, _ ->
            assertEquals(words("accord_halts_here"), text("note_accord_elsewhere"))
            assertTrue(has("state_accord_halt"), "what stands in force is drawn")
            assertTrue(!has("state_accord_family") && !has("state_accord_history"))
            scene.press("btn_accord_new")
            scene.until("the halt") { has("mi_new_halt") }
            assertTrue(FirstRunKit.registered.keys.none { it.startsWith("mi_new_") && it != "mi_new_halt" }, FirstRunKit.registered.keys.toString())
            scene.press("mi_new_halt"); scene.until("its sheet") { has("btn_scrub_submit_halt") }
            assertEquals(0, back, "no step back is asked for first")
        }
    }

    // csd-case: CSD-067 invocations.kind=listed
    // csd-case: CSD-067 lists=ok
    @Test
    fun whatWaitsForAVoiceStandsApartFromWhatIsHistory() {
        answers["GET /v1/accord/invocations"] = 200 to """{"invocations":[${counted(halt, HALT, true, "\"$one\"", 1)},${counted(drill, DRILL, true, "\"$one\"", 1)},${counted(confirming, VOICE, false, "\"$one\"", 2)}],"halt_standing":"…"}"""
        answers["GET /v1/accord/events"] = events(halt, drill, confirming)
        page { scene, _ ->
            assertEquals("populated", text("state_accord_pending"))
            assertTrue(has("row_accord_invocation.$VOICE"))
            assertFalse(has("row_accord_invocation.$HALT") || has("row_accord_invocation.$DRILL"), "one holder's act waits for nobody")
            val waits = words("accord_voice_waiting", "signed" to "1", "threshold" to "2")
            assertEquals(waits, text("txt_invocation_binding_$VOICE"), "nothing is confirmed by a voice alone")

            assertEquals("populated", text("state_accord_history"))
            for ((row, badge) in listOf(HALT to "accord_kind_constitutional", DRILL to "accord_kind_drill", VOICE to "accord_kind_confirmed")) {
                assertEquals(words(badge), text("row_accord_history_row.$row"), row)
            }
            // The newest stands first.
            val heights = listOf(VOICE, DRILL, HALT).map { FirstRunKit.registered.getValue("row_accord_history_row.$it").y }
            assertEquals(heights.sorted(), heights)
            assertEquals(words("accord_history_halt_not_in_force"), text("txt_accord_history_standing.$HALT"))
            assertEquals(waits, text("txt_accord_history_standing.$VOICE"))
            assertFalse(has("txt_accord_history_standing.$DRILL"), "a drill has nothing to add")
            assertFalse(has("accord_error"), text("accord_error"))
        }
    }

    /** Opened, a halt stands as its card says. A device that didn't say whether it is in force leaves the line out: signed is not in force. */
    // csd-case: CSD-067 lists=ok
    @Test
    fun theDetailsOfAHaltSayWhatItsCardSays() {
        val over = """"in_force_here":false"""
        for ((row, card, said) in listOf(
            Triple(halt, "accord_history_halt_not_in_force", "accord_history_halt_not_in_force"),
            Triple(halt.replace(over, """"in_force_here":true"""), "accord_history_halt_in_force", "accord_history_halt_in_force"),
            Triple(halt.replace("$over,", ""), null, null),
            Triple(halt.replace(""""withdrawn":false""", """"withdrawn":true"""), "accord_history_halt_not_in_force", "accord_badge_withdrawn"),
        )) {
            answers["GET /v1/accord/events"] = events(row)
            FirstRunKit.registered.clear()
            page { scene, _ ->
                assertEquals(card?.let { words(it) }, text("txt_accord_history_standing.$HALT"), row)
                scene.press("card_menu_$HALT")
                scene.until("no menu") { has("mi_op_view_$HALT") }
                scene.press("mi_op_view_$HALT")
                scene.until("no details") { has("accord_details_$HALT") }
                assertEquals(said?.let { words(it) }, text("accord_details_$HALT"), row)
            }
        }
    }

    /** A device without the family's versions says that, and nothing about its trust root, which it reports on a page of its own. */
    @Test
    fun noFamilyVersionsIsNoWordAboutTheTrustRoot() = page { scene, _ ->
        scene.until("the family versions still load") { has("accord_family_history_not_on_this_node") }
        assertEquals(words("accord_family_history_empty"), text("accord_family_history_not_on_this_node"))
    }

    /**
     * No device of today takes a second voice from here, so none is asked for. A voice that waits is drawn in both lists and its
     * two menus have one name, so each list is opened alone; the menu's last act is waited for before one is said to be missing.
     */
    // csd-case: CSD-067 invocations.kind=listed
    @Test
    fun coSignIsNotOfferedWhereNoRouteTakesAVoice() {
        val waiting = """{"invocations":[${counted(confirming, VOICE, false, "\"$one\"", 2)}],"halt_standing":"…"}"""
        for ((list, invocations, listed) in listOf(
            Triple("state_accord_pending", waiting, events()),
            Triple("state_accord_history", """{"invocations":[],"halt_standing":"…"}""", events(confirming)),
        )) {
            answers["GET /v1/accord/invocations"] = 200 to invocations
            answers["GET /v1/accord/events"] = listed
            FirstRunKit.registered.clear()
            page { scene, _ ->
                assertEquals("populated", text(list))
                assertEquals("empty", text(if (list == "state_accord_pending") "state_accord_history" else "state_accord_pending"))
                scene.press("card_menu_$VOICE")
                scene.until("$list: the row's menu isn't whole") { has("mi_op_view_$VOICE") && has("mi_op_recant_$VOICE") }
                assertFalse(has("mi_op_cosign_$VOICE"), "$list offers a voice nobody takes")
            }
        }
    }

    // csd-case: CSD-067 invocations.kind=listed
    @Test
    fun theEarlierMeshStillOffersCoSign() {
        answers["GET /v1/accord-holders"] = 200 to """{"threshold":2,"holders":[{"key_id":"h1","pubkey_ed25519_base64":"AA"}]}"""
        answers["GET /v1/accord/invocations"] = 200 to """{"invocations":[{"invocation_kind":"drill","invocation_id":"d1","quorum_met":false,"valid_signers":["h1"],"quorum_threshold":2}]}"""
        page(NodeEdition.EDITION_1) { scene, _ ->
            assertTrue(has("row_accord_invocation.d1"))
            scene.press("card_menu_d1")
            scene.until("the row has no menu") { has("mi_op_cosign_d1") }
        }
    }

    // csd-case: CSD-067 lists=ok
    // csd-case: CSD-067 invocations.kind=not_mounted
    @Test
    fun aHistoryOfNothingIsToldFromOneThatIsNotThere() {
        page { _, _ ->
            assertEquals("empty", text("state_accord_history"))
            assertTrue(has("txt_accord_history_empty") && has("txt_accord_pending_empty"))
        }
        answers.remove("GET /v1/accord/events")
        answers.remove("GET /v1/accord/invocations")
        FirstRunKit.registered.clear()
        page { _, _ ->
            assertEquals("not_on_this_node", text("state_accord_history"))
            assertTrue(has("txt_accord_history_not_here"))
            assertEquals("not_on_this_node", text("state_accord_pending"))
            assertFalse(has("txt_accord_history_empty") || has("accord_error"))
        }
    }

    // csd-case: CSD-067 invocations.kind=refused
    // csd-case: CSD-067 invocations=failed
    // csd-case: CSD-067 lists=failed
    // csd-case: CSD-067 halt=failed
    @Test
    fun aRefusalIsItsSectionsAndTheErrorIsForWhatFailed() {
        answers["GET /v1/accord/invocations"] = 409 to """{"error":"accord.history_waiting","reason_id":"accord.history_waiting","waits_on":"r9"}"""
        answers["GET /v1/accord/events"] = 503 to """{"error":"accord.history_not_read","reason_id":"accord.history_not_read"}"""
        page { scene, vm ->
            assertEquals("refused", text("state_accord_pending"))
            assertEquals("refused", text("state_accord_history"))
            assertTrue(has("txt_accord_pending_error") && has("txt_accord_history_error"))
            assertFalse(has("accord_error"), "nothing failed: ${text("accord_error")}")

            answers["GET /v1/accord/invocations"] = 500 to """{"error":"store: database is locked"}"""
            answers["GET /v1/accord/events"] = 500 to ""
            vm.refresh()
            scene.until("a failure isn't said") { text("accord_error") == words("accord_read_partly_failed") }
            assertEquals("error", text("state_accord_pending"))
            assertEquals("error", text("state_accord_history"))

            answers["GET /v1/accord/halt-status"] = 500 to ""
            vm.refresh()
            scene.until("an unread halt isn't said") { text("accord_error") == words("accord_read_failed") }
        }
    }

    /** No sentence calls a device that isn't halted disarmed, or all of it nominal: the one that has the word says what an unread switch is not. */
    @Test
    fun noSentenceCallsADeviceThatIsNotHaltedDisarmed() {
        val bundles = File("src/desktopMain/resources/localization").listFiles { f -> f.extension == "json" }.orEmpty()
        assertTrue(bundles.size >= 29, "${bundles.size} bundles")
        assertEquals(emptyList(), bundles.filter { "\"constitutional_killswitch_disarmed\"" in it.readText() }.map { it.name })
        val english = Regex("""(?i)"([a-z0-9_]+)": "[^"]*(?:disarmed|nominal)[^"]*"""").findAll(bundles.first { it.name == "en.json" }.readText())
        assertEquals(listOf("constitutional_killswitch_unknown"), english.map { it.groupValues[1] }.toList())
    }

    /** The instant a lone halt ends is the person's own time of day, on both pages that say it, and never the wire's. */
    @Test
    fun theEndOfALoneHaltIsSaidInThePersonsOwnTime() {
        val wire = "2026-12-27T05:00:00+00:00"
        val body = """{"halted":true,"lapsed":false,"halt":{"invocation_id":"$HALT","received_at":"2026-12-20T07:00:00Z","confirmed":false,"lapses_at":"$wire"},"record":null}"""
        val said = words("constitutional_halt_lone_lapses", "time" to rosterTimeText(wire))
        assertFalse(wire in said || "T05" in said, said)
        answers["GET /v1/accord/halt-status"] = 200 to body
        page { _, _ -> assertEquals(said, text("txt_accord_halt_standing")) }
        FirstRunKit.registered.clear()
        val halted = Json { ignoreUnknownKeys = true }.decodeFromString(AccordHaltStatusResponse.serializer(), body)
        FirstRunKit.Scene(1000, 2600, 1f) { FirstRunKit.Themed { ConstitutionalScreen(haltStatus = halted) } }.use { scene ->
            scene.frames(5)
            assertEquals(said, text("txt_killswitch_halted")?.substringAfter("\n"))
        }
    }

    // csd-case: CSD-067 roster=ok
    @Test
    fun aHoldersButtonSaysWhyItIsOff() = page { scene, _ ->
        for (act in listOf("drill", "halt")) {
            scene.press("btn_accord_new")
            scene.until("no menu") { has("mi_new_$act") }
            scene.press("mi_new_$act")
            scene.until("no dialog") { has("btn_scrub_submit_$act") }
            assertEquals(words("accord_sign_as_holder_needed"), text("btn_scrub_submit_${act}__reason"))
            // The eye beside the PIN has a name in the person's language.
            assertEquals(words("settings_show"), text("btn_scrub_pin_toggle_$act"))
            scene.press("btn_scrub_pin_toggle_$act")
            scene.until("the eye keeps its name") { text("btn_scrub_pin_toggle_$act") == words("settings_hide") }

            // A holder and a folder are not enough: the PIN is typed by a person and by nothing else.
            scene.press("dd_scrub_holder_$act")
            scene.until("nobody to pick") { has("mi_scrub_holder_${act}_$one") }
            scene.press("mi_scrub_holder_${act}_$one")
            TestAutomation.requestTextInput("input_scrub_usb_$act", "/media/usb", clearFirst = true)
            scene.frames(20)
            assertEquals(words("accord_sign_as_holder_needed"), text("btn_scrub_submit_${act}__reason"))
            TestAutomation.triggerClick("btn_scrub_submit_$act")
            scene.press("btn_scrub_cancel_$act")
            scene.until("the dialog stays") { !has("btn_scrub_submit_$act") }
        }
        assertTrue(asked.none { it.startsWith("POST") }, "sent: $asked")
    }

    // csd-case: CSD-067 roster=ok
    @Test
    fun withNobodyToSignTheButtonNamesTheRoster() {
        for ((holders, said) in listOf(
            (200 to """{"holders":[]}""") to "accord_scrub_no_holders",
            (503 to """{"error":"accord.holders_not_judged","reason_id":"accord.holders_not_judged"}""") to "accord_holders_not_judged",
            (500 to "") to "accord_section_error",
        )) {
            answers["GET /v1/accord/holders"] = holders
            FirstRunKit.registered.clear()
            page { scene, _ ->
                scene.press("btn_accord_new")
                scene.until("no menu") { has("mi_new_halt") }
                scene.press("mi_new_halt")
                scene.until("no dialog") { has("btn_scrub_submit_halt__reason") }
                assertEquals(words(said), text("btn_scrub_submit_halt__reason"))
            }
        }
    }

    // csd-case: CSD-003 holders.kind=listed
    @Test
    fun whereTheTrustRootSeatsTheHoldersNobodyIsCalledUnregistered() {
        for ((edition, said) in listOf(
            NodeEdition.EDITION_2 to "constitutional_holders_none_seated",
            NodeEdition.EDITION_1 to "constitutional_holders_none",
        )) {
            FirstRunKit.registered.clear()
            FirstRunKit.Scene(1000, 2600, 1f) {
                FirstRunKit.Themed { ConstitutionalScreen(rosterRead = AccordRead.ANSWERED, nodeEdition = edition) }
            }.use { scene ->
                scene.frames(5)
                assertEquals(words(said), text("txt_constitutional_threshold"), "$edition")
            }
        }
    }

    private companion object {
        const val HALT = "2f7d90b1"
        const val DRILL = "9b2e41c0"
        const val VOICE = "5c1f0b7e"
    }
}
