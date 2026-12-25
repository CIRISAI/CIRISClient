package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.ui.nav.LocalInsideShell
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.FedIdAdd
import ai.ciris.mobile.shared.viewmodels.NodeSwitcherViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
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
 * **Add Federation ID** (CSD-086) for an owner whose device has none, drawn and pressed, every request over a socket.
 * The stand-in answers as CIRISServer 0.7.8 does; its re-root takes any body for a binding staged elsewhere (CIRISClient#629).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AddFederationIdDrawnTest {

    private var savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL
    private val made = mutableListOf<ViewModel>()
    private val threads = Executors.newCachedThreadPool()
    private lateinit var server: HttpServer
    private lateinit var url: String

    private val asked = CopyOnWriteArrayList<String>()
    private val rootBodies = CopyOnWriteArrayList<String>()
    /** The owner the device reads once the re-root landed, null before. */
    @Volatile private var owner: String? = null
    /** What the list is answered with where it can't be read; null: it is read, and names [owner]. */
    @Volatile private var unread: Pair<Int, String>? = null
    // What each write is answered with; null closes the connection without a word.
    @Volatile private var mint: Pair<Int, String>? = 200 to MINTED
    @Volatile private var root: Pair<Int, String>? = 200 to """{"owner":"mira-v1","node_key_id":"this-device","owner_binding_attestation_id":"b-1"}"""
    @Volatile private var announce: Pair<Int, String>? = 200 to """{"owner":"mira-v1","node_key_id":"this-device","cohort_scope":"federation","announce_ownership":true,"announce_takes_effect":"next_boot"}"""
    @Volatile private var mintHeld = CountDownLatch(0)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = threads
            createContext("/") { ex ->
                val what = "${ex.requestMethod} ${ex.requestURI.path}"
                asked += what
                val body = ex.requestBody.readBytes().decodeToString()
                val answer: Pair<Int, String>? = when (what) {
                    "GET /v1/setup/owned-nodes" -> unread ?: 200 to """{"owner":${owner?.let { "\"$it\"" }},"nodes":[{"key_id":"this-device","is_self":true}]}"""
                    "POST /v1/self/identity" -> { mintHeld.await(20, TimeUnit.SECONDS); mint }
                    "POST /v1/self/upgrade-owner" -> {
                        rootBodies += body
                        if (body.isNotBlank()) 400 to """{"error":"a body must be the staged binding","reason_id":"upgrade_owner.bad_request"}"""
                        else root.also { if (it?.first == 200) owner = "mira-v1" }
                    }
                    "POST /v1/federation/announce" -> announce
                    else -> 404 to ""
                }
                if (answer != null) {
                    val bytes = answer.second.toByteArray()
                    ex.sendResponseHeaders(answer.first, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                    if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) }
                }
                ex.close()
            }
            start()
        }
        url = "http://127.0.0.1:${server.address.port}"
        CIRISApiClient.setLocalNodeUrl(url)
    }

    @AfterTest
    fun tearDown() {
        mintHeld.countDown()
        CIRISApiClient.setLocalNodeUrl(savedNodeUrl)
        stopViewModels(made)
        server.stop(0)
        threads.shutdownNow()
        Dispatchers.resetMain()
    }

    /** With the list it reads when it is made already answered. */
    private fun viewModel() = NodeSwitcherViewModel(CIRISApiClient(url, null)).also { vm ->
        made += vm
        runBlocking { withTimeout(20_000) { vm.ownerHasFedId.first { it != null } } }
    }
    private fun count(what: String) = asked.count { it == what }

    private var left = 0
    private var wentBack = 0

    /** The view model of the page that is drawn. */
    private lateinit var shown: NodeSwitcherViewModel

    private fun <T> page(vm: NodeSwitcherViewModel = viewModel(), words: Boolean = false, compact: Boolean = false, read: TaggedPage.() -> T): T {
        shown = vm
        left = 0
        wentBack = 0
        return TaggedPage.of(words = words, content = {
            CompositionLocalProvider(LocalInsideShell provides true, LocalIsCompactWindow provides compact) {
                AddFederationIdScreen(viewModel = vm, onBack = { wentBack++ }, onDone = { left++ })
            }
        }, read = read)
    }

    /** Name it, say whether to join, read the sheet, confirm. */
    private fun TaggedPage.add(join: Boolean = false, name: String = "mira-v1", sheet: TaggedPage.() -> Unit = {}) {
        type("input_fed_label", name)
        if (join) press("toggle_announce_ownership")
        press("btn_add_fedid_confirm")
        sheet()
        asked.clear()
        press("btn_fedid_confirm")
        if (mintHeld.count == 0L) toItsEnd()
    }

    /** Draw until the chain has ended, and what it came to stands there. */
    private fun TaggedPage.toItsEnd() {
        val until = System.currentTimeMillis() + 20_000
        while (shown.fedIdAdd.value == FedIdAdd.Running && System.currentTimeMillis() < until) settle()
        settle()
    }

    /** A reason id is looked up in the bundle; the page is drawn without words, so a sentence reads as its key. */
    private fun withEnglishBundle(run: () -> Unit) {
        LocalizationHelper.setManager(FirstRunKit.english)
        try { run() } finally { LocalizationHelper.setManager(null) }
    }

    // csd-case: CSD-086 mint=done
    // csd-case: CSD-086 root=done
    // csd-case: CSD-086 promote=done
    @Test
    fun theIdIsAddedAndTheReRootCarriesNoBody() {
        page {
            add(join = true)
            assertEquals(1, left, "drawn: ${tags["txt_fedid_error"]}")
        }
        assertEquals(listOf(""), rootBodies.toList(), "any body is read as a binding staged elsewhere, and refused")
        assertEquals(listOf("POST /v1/self/identity", "POST /v1/self/upgrade-owner", "POST /v1/federation/announce"), asked.filter { it.startsWith("POST") })
    }

    // csd-case: CSD-086 mint=refused
    // csd-case: CSD-086 root=refused
    // csd-case: CSD-086 add_result=refused
    @Test
    fun aRefusalIsSaidByItsReasonAndNeverInTheDevicesEnglish() {
        fun said(minted: Pair<Int, String>? = 200 to MINTED, rooted: Pair<Int, String>? = root): String? {
            mint = minted
            root = rooted
            return page {
                add()
                assertEquals(0, left)
                assertFalse("txt_fedid_unknown" in this, "a no is not an unknown")
                assertEquals(0, count("GET /v1/setup/owned-nodes"), "a no needs no second look")
                assertTrue(canPress("btn_add_fedid_confirm"), "the button is there again")
                tags["txt_fedid_error"]
            }
        }
        withEnglishBundle {
            assertEquals("self_identity.owner_held", said(minted = 409 to """{"error":"english","reason_id":"self_identity.owner_held","owner_key_id":"mira"}"""))
            assertEquals("self_identity.owner_unreadable", said(minted = 503 to """{"error":"english","reason_id":"self_identity.owner_unreadable"}"""))
            // The owner gate and the re-root name no reason (CIRISServer 0.7.8): the status says who, and nothing says why.
            assertEquals("auth.not_signed_in", said(minted = 401 to """{"error":"missing bearer session token"}"""))
            assertEquals("auth.not_the_owner", said(rooted = 403 to """{"error":"claim-remote requires the owner (SYSTEM_ADMIN) role"}"""))
            assertEquals("mobile.setup_apply_refused", said(rooted = 409 to """{"error":"upgrade-owner failed: owned by another"}"""))
        }
    }

    // csd-case: CSD-086 mint=failed
    // csd-case: CSD-086 root=failed
    // csd-case: CSD-086 add_result=unknown
    // csd-case: CSD-086 owned=ok
    @Test
    fun noAnswerIsNotKnownAndTheDeviceIsAskedOnceMore() {
        for ((silence, list) in listOf(null to null, (500 to """{"error":"store: disk"}""") to null, null to (503 to ""))) {
            mint = silence
            unread = null
            page {
                add(sheet = { unread = list })
                val held = if (list == null) "mobile.add_fedid_no_answer_none" else "mobile.add_fedid_no_answer_unread"
                assertEquals("mobile.add_fedid_no_answer $held", tags["txt_fedid_unknown"], "what the list held is said with it")
                assertFalse("txt_fedid_error" in this, "silence is no refusal")
                assertEquals(listOf("POST /v1/self/identity", "GET /v1/setup/owned-nodes"), asked.toList(), "asked once, and nothing sent twice")
                assertEquals(0, left)
            }
        }
        // The re-root landed and its answer was lost: the device says so, and the form goes.
        unread = null
        mint = 200 to MINTED
        root = null
        page {
            type("input_fed_label", "mira-v1")
            press("btn_add_fedid_confirm")
            owner = "mira-v1"
            press("btn_fedid_confirm")
            toItsEnd()
            assertTrue("txt_fedid_absent" in this, "drawn: ${tags.keys.sorted()}")
            assertFalse("input_fed_label" in this)
            assertFalse("txt_fedid_notice" in this, "no announcement was asked for")
        }
        assertEquals(1, rootBodies.size)
    }

    /** The chain stopped before the announcement the person had said yes to: that it was never sent is said, whatever the list holds. */
    @Test
    fun anAnnouncementThatWasNeverSentIsSaid() {
        mint = null
        page {
            add(join = true)
            assertEquals("mobile.add_fedid_no_answer mobile.add_fedid_no_answer_none mobile.add_fedid_announce_not_sent", tags["txt_fedid_unknown"])
            assertEquals(0, count("POST /v1/federation/announce"))
        }
        mint = 200 to MINTED
        root = null
        page(words = true) {
            add(join = true, sheet = { owner = "mira-v1" })
            assertEquals(
                "The announcement wasn't sent, so nothing was made known. To check, or to try again: People › Share my code.",
                tags["txt_fedid_notice"], "drawn: ${tags.keys.sorted()}",
            )
            assertTrue("txt_fedid_absent" in this, "the list says that the ID is there")
            assertFalse("txt_fedid_unknown" in this)
            assertEquals(0, count("POST /v1/federation/announce"))
        }
    }

    /** What Devices says after a clean end: the federation sees the device from now on; the next start is only the contact code's. */
    @Test
    fun aCleanEndSaysThatTheFederationSeesTheDeviceNow() = withEnglishBundle {
        fun said(join: Boolean, more: String = ""): String? {
            owner = null
            announce = 200 to """{"owner":"mira-v1","node_key_id":"this-device","cohort_scope":"federation","announce_ownership":true,"announce_takes_effect":"next_boot"$more}"""
            return page { add(join); assertEquals(1, left); shown.notice.value }
        }
        val now = "Your federation ID is added. The whole federation can now see that this device is yours."
        assertEquals("$now It doesn't go in a contact code yet.", said(join = true))
        assertEquals("$now It doesn't go in a contact code yet.", said(join = true, more = ""","next_start_announced":false"""))
        assertEquals("$now It goes in a contact code the next time CIRIS starts on it.", said(join = true, more = ""","next_start_announced":true"""))
        assertEquals("Your federation ID is added. This device stays private.", said(join = false))
    }

    /** The page, and once it is left the screen it returns to: Manage Nodes or another. The app's sheet is over both. */
    private fun <T> app(manageNodes: Boolean = false, read: TaggedPage.() -> T): T {
        val vm = viewModel()
        shown = vm
        onPage.value = true
        return TaggedPage.of(words = true, content = {
            CompositionLocalProvider(LocalInsideShell provides true, LocalIsCompactWindow provides false) {
                if (onPage.value) AddFederationIdScreen(viewModel = vm, onBack = { onPage.value = false }, onDone = { onPage.value = false })
                FedIdResultSheet(vm, onItsPage = onPage.value, onManageNodes = manageNodes && !onPage.value)
            }
        }, read = read)
    }
    private val onPage = mutableStateOf(true)

    /** Opened from sign-in or by the catch-up at start, the page left on a clean end and nothing said what had come of it. */
    @Test
    fun whatItCameToIsSaidOnceOverTheScreenThePersonIsOn() = withEnglishBundle {
        val ends = listOf(
            true to "Your federation ID is added. The whole federation can now see that this device is yours. It doesn't go in a contact code yet.",
            false to "Your federation ID is added. This device stays private.",
        )
        for ((join, sentence) in ends) {
            owner = null
            app {
                add(join)
                assertFalse(onPage.value, "a clean end leaves the page")
                until("what it came to") { tags["txt_fedid_result"] == sentence }
                press("btn_fedid_result_close")
                assertFalse("sheet_fedid_result" in this)
                assertNull(shown.notice.value, "Manage Nodes doesn't say it a second time")
            }
        }
        // Manage Nodes says a clean end itself, in its own notice.
        owner = null
        app(manageNodes = true) {
            add(join = true)
            until("the notice") { shown.notice.value != null && shown.fedIdAdd.value == FedIdAdd.Idle }
            assertFalse("sheet_fedid_result" in this)
        }
    }

    /** Back leaves the page while the chain is out: what had come of it was then said nowhere, not on the next visit either. */
    @Test
    fun whatComesAfterThePageWasLeftIsSaidAndWhatThePageSaidIsNotSaidAgain() {
        announce = 409 to """{"error":"english","reason_id":"federation.announce_refused"}"""
        for (manageNodes in listOf(false, true)) {
            owner = null
            mintHeld = CountDownLatch(1)
            app(manageNodes) {
                add(join = true)
                press("btn_add_fedid_back")
                assertFalse("sheet_fedid_result" in this, "it is still out")
                mintHeld.countDown()
                until("what the announce came to") { "txt_fedid_result" in this }
                val said = "Your federation ID is added. This device didn't accept the announcement, so nothing was made known. To check, or to try again: People › Share my code."
                assertEquals(said, tags["txt_fedid_result"], "manageNodes=$manageNodes")
                press("btn_fedid_result_close")
                assertFalse("sheet_fedid_result" in this)
            }
        }
        owner = null
        app {
            add(join = true)
            assertTrue(onPage.value && "txt_fedid_notice" in this && "sheet_fedid_result" !in this, "the page says it: ${tags.keys.sorted()}")
            press("btn_add_fedid_back")
            assertFalse("sheet_fedid_result" in this, "and it isn't said again: ${tags["txt_fedid_result"]}")
        }
    }

    /** CIRISApp has no Compose harness, so its source is read: the sheet is drawn before the app looks which screen it is on. */
    @Test
    fun theAppDrawsTheSheetOverWhateverScreenIsThere() {
        val roots = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin")
        val app = roots.map { File(it, "ai/ciris/mobile/shared/CIRISApp.kt") }.first { it.exists() }.readText()
        val overAll = app.substringAfter("val showSidebar =").substringBefore("val mainScreenContent:")
        assertTrue("FedIdResultSheet(" in overAll, "after its page nothing says what an add came to")
        assertTrue("onItsPage = currentScreen is Screen.AddFederationId, onManageNodes = currentScreen is Screen.ManageNodes" in overAll)
    }

    // csd-case: CSD-086 promote=refused
    // csd-case: CSD-086 promote=failed
    // csd-case: CSD-086 announce_result=refused
    // csd-case: CSD-086 announce_result=unknown
    @Test
    fun anAnnounceThatDidNotLandIsSaidHereBesideTheIdThatIsThere() {
        fun said(answer: Pair<Int, String>?, tag: String): String {
            owner = null
            announce = answer
            return page(words = true) {
                add(join = true)
                assertEquals(0, left, "the person leaves by Back")
                assertTrue("txt_fedid_absent" in this, "the list is read again and says that the ID is there")
                assertFalse("btn_add_fedid_confirm" in this)
                assertFalse("txt_fedid_error" in this)
                assertEquals(1, count("POST /v1/federation/announce"), "never sent twice")
                assertNotNull(tags[tag], "drawn: ${tags.keys.sorted()}").also { press("btn_add_fedid_back"); assertEquals(1, wentBack) }
            }
        }
        val added = "Your federation ID is added."
        val later = "To check, or to try again: People › Share my code."
        assertEquals(
            "$added This device didn't accept the announcement, so nothing was made known. $later",
            said(409 to """{"error":"english","reason_id":"federation.announce_refused"}""", "txt_fedid_notice"),
        )
        assertEquals("$added Could not make this device reachable. $later", said(403 to """{"error":"english"}""", "txt_fedid_notice"))
        for (silence in listOf(null, 500 to """{"error":"english"}""")) {
            assertEquals(
                "$added No answer came back, so it isn't known yet whether the federation can see this device. $later",
                said(silence, "txt_fedid_notice_unknown"),
            )
        }
    }

    @Test
    fun whileTheChainIsOutTheAnswerThatIsBeingSignedCannotBeChanged() {
        mintHeld = CountDownLatch(1)
        page {
            add(join = true)
            assertTrue("txt_fedid_progress" in this, "drawn: ${tags.keys.sorted()}")
            assertFalse(canPress("toggle_announce_ownership"), "what is signed is the answer the confirm stated")
            assertFalse(canPress("btn_add_fedid_confirm"))
            mintHeld.countDown()
            toItsEnd()
            assertEquals(1, left)
        }
        assertEquals(1, count("POST /v1/federation/announce"))
    }

    /** What stands on Manage Nodes, or stood here before, is not this visit's; and a chain that is still out is not started twice. */
    @Test
    fun everyVisitStartsWithNothingSaid() {
        val vm = viewModel()
        assertEquals(0, vm.importNodeListJson("not a list"))
        assertNotNull(vm.error.value, "Manage Nodes says that the file was no list")
        page(vm) { assertFalse("txt_fedid_error" in this, "it is not this page's: ${tags["txt_fedid_error"]}") }
        assertNotNull(vm.error.value, "and it stays Manage Nodes'")

        mint = 409 to """{"error":"english","reason_id":"self_identity.alias_held"}"""
        page(vm) { add(); assertTrue("txt_fedid_error" in this) }
        page(vm) { assertFalse("txt_fedid_error" in this) }

        mint = 200 to MINTED
        mintHeld = CountDownLatch(1)
        page(vm) { add(); assertTrue("txt_fedid_progress" in this) }
        page(vm) {
            assertTrue("txt_fedid_progress" in this, "it is still out")
            assertFalse(canPress("btn_add_fedid_confirm"))
            mintHeld.countDown()
            toItsEnd()
            assertEquals(1, left)
        }
        assertEquals(1, count("POST /v1/self/identity"), "sent once")
        owner = null
        page(vm) { assertEquals(0, left, "an ID added on an earlier visit doesn't end this one") }
    }

    @Test
    fun backIsThereInsideTheShellOnEveryWindow() {
        for (compact in listOf(true, false)) page(compact = compact) {
            press("btn_add_fedid_back")
            assertEquals(1, wentBack)
            assertEquals(0, left)
        }
    }

    @Test
    fun theSheetSaysWhatIsMadeWhoCanSeeItAndNothingAboutAnOldRoot() {
        page(words = true) {
            add(sheet = {
                val changes = assertNotNull(tags["fedid_fact_2"])
                assertTrue("This device stays private." in changes, changes)
                assertFalse("superseded" in changes, changes)
                assertFalse("fedid_note" in this)
            })
        }
        owner = null
        page(words = true) {
            assertTrue("syncs across your own devices" in tags["txt_fedid_join_cost"].orEmpty(), "off: ${tags["txt_fedid_join_cost"]}")
            add(join = true, sheet = {
                val changes = assertNotNull(tags["fedid_fact_2"])
                assertTrue("Everyone in the federation can then see that this device is yours" in changes, changes)
                assertFalse("superseded" in changes, changes)
                assertTrue("can't be taken back on its own" in tags["fedid_note"].orEmpty(), "note: ${tags["fedid_note"]}")
                assertTrue("can't be taken back on its own" in tags["txt_fedid_join_cost"].orEmpty(), "on: ${tags["txt_fedid_join_cost"]}")
            })
        }
    }

    private companion object {
        const val MINTED = """{"key_id":"mira-v1","fedcode":"CIRIS-V1-x","identity_type":"user","pubkey_ed25519_base64":"AA==","pubkey_ml_dsa_65_base64":"AA==","hardware_type":"software"}"""
    }
}
