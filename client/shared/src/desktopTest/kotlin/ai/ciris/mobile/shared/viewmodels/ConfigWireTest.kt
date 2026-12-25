package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.ConfigScreenData
import ai.ciris.mobile.shared.ui.screens.ConfigWriteNote
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.configSettingsState
import ai.ciris.mobile.shared.ui.screens.meshPlaneState
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.BROKEN
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.NOBODY
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.SIGNED_OUT
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.STOPPED
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.awaitThat
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** This device's settings on a socket: what the list's read says, what a change or a delete came to, and a visit (CSD-023). */
@OptIn(ExperimentalCoroutinesApi::class)
class ConfigWireTest {
    private val device = StubbedDevice()
    private val made = mutableListOf<ViewModel>()
    private lateinit var vm: ConfigViewModel
    private var savedWords = LocalizationHelper.getManager()

    @Volatile private var list: Pair<Int, String>? = 200 to SETTINGS
    @Volatile private var writes: Pair<Int, String>? = 200 to """{"key":"net.radio.region","value":"EU","version":2,"updated_by":"owner","scope":"local"}"""

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        device.says = { if (it.call == LIST) list else writes }
        vm = ConfigViewModel(device.client, nodeUrl = { device.url }).also { made += it }
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(made)
        device.close()
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private val now get() = vm.configData.value
    private val word get() = configSettingsState(now, now.sections.orEmpty())
    private val reads get() = device.sent(LIST).size
    private val keys get() = now.sections.orEmpty().flatMap { s -> s.items.map { it.key } }

    private suspend fun settled() = awaitThat("the device's answer") { !now.loading }

    private suspend fun open() {
        vm.startPolling()
        settled()
    }

    /** What [act] presses gets no answer in between, however quick the device is, and then the one it came to. */
    private suspend fun press(act: () -> Unit) {
        device.keeps = { true }
        act()
        device.keeps = { false }
        settled()
    }

    // csd-case: CSD-023 list=ok
    // csd-case: CSD-023 list=failed
    // csd-case: CSD-023 list.kind=listed
    // csd-case: CSD-023 list.kind=refused
    // csd-case: CSD-023 list.kind=unreadable
    // csd-case: CSD-023 list.kind=not_served
    @Test
    fun each_answer_to_the_list_is_its_own() = runBlocking {
        suspend fun wordFor(answer: Pair<Int, String>?): String {
            list = answer
            vm.refresh()
            settled()
            return word
        }
        open()
        assertEquals("populated", word)
        assertEquals(listOf("auth.admin_key_ids", "llm.api_key", "net.radio.enabled", "net.radio.frequency_hz", "net.radio.region"), keys)
        assertEquals("empty", wordFor(200 to "{}"), "a device may have no setting")
        assertEquals("refused", wordFor(403 to """{"error":"owner only","reason_id":"config.not_owner"}"""))
        assertEquals("config.not_owner", assertIs<ReadFailure.Refused>(now.readFailure).textKey)
        assertEquals("refused", wordFor(403 to """{"error":"no owner","reason_id":"config.node_unowned"}"""))
        for (id in listOf("config.read_failed", "config.store_unavailable")) {
            assertEquals("unknown", wordFor((if (id.endsWith("failed")) 500 else 503) to """{"error":"store","reason_id":"$id"}"""), id)
            assertEquals("config.read_failed", assertIs<ReadFailure.Failed>(now.readFailure).because, "nothing was saved here, so nothing is said of saving")
        }
        assertEquals("not_on_this_node", wordFor(NOBODY))
        for (broken in listOf(BROKEN, null, 200 to "not json")) {
            assertEquals("error", wordFor(broken), "$broken")
            assertEquals(null, now.readFailure?.detail, "no English of an exception goes to the page")
        }
        assertEquals(null, now.sections)
    }

    // csd-case: CSD-023 edit=done
    // csd-case: CSD-023 delete=done
    @Test
    fun a_change_and_a_delete_are_sent_once_and_the_list_is_read_again() = runBlocking {
        open()
        device.forget()
        press { repeat(3) { vm.updateConfig("net.radio.region", "EU") } }
        press { repeat(3) { vm.deleteConfig("net.radio.region") } }
        assertEquals(listOf("PUT /v1/config/net.radio.region", "DELETE /v1/config/net.radio.region"), device.writes())
        assertEquals(2 to null, reads to now.writeNote)
        assertEquals("populated", word)
    }

    /** A number typed wrong went out as text, and whoever reads the setting on the device no longer found a number there. */
    @Test
    fun a_change_is_written_in_the_type_the_value_was_read_with_and_nothing_else_is_sent() = runBlocking {
        open()
        suspend fun sent(key: String, text: String): JsonElement? {
            device.forget()
            vm.updateConfig(key, text)
            settled()
            return device.sent("PUT /v1/config/$key").singleOrNull()?.let { Json.parseToJsonElement(it.body).jsonObject["value"] }
        }
        fun json(text: String) = Json.parseToJsonElement(text)
        assertEquals(json("868000000"), sent("net.radio.frequency_hz", " 868000000 "))
        assertEquals(json("false"), sent("net.radio.enabled", "False"))
        assertEquals(json("""["k1"]"""), sent("auth.admin_key_ids", """["k1"]"""))
        assertEquals(json("\"7\""), sent("net.radio.region", "7"), "a text stays a text")
        for ((key, text) in listOf(
            "net.radio.frequency_hz" to "868 MHz", "net.radio.frequency_hz" to "868.5", "net.radio.frequency_hz" to "",
            "net.radio.enabled" to "yes", "auth.admin_key_ids" to "k1, k2", "auth.admin_key_ids" to "[k1]", "auth.admin_key_ids" to "{}",
        )) {
            assertNull(sent(key, text), "$key: $text")
            assertEquals(emptyList(), device.writes())
        }
    }

    // csd-case: CSD-023 write_result=refused
    // csd-case: CSD-023 edit=refused
    // csd-case: CSD-023 delete=refused
    @Test
    fun a_no_is_said_with_its_reason_and_the_list_stays() = runBlocking {
        open()
        for ((status, id) in listOf(403 to "config.not_owner", 409 to "config.owner_row_in_force", 409 to "config.key_undecided", 501 to "config.set_awaits_persist")) {
            writes = status to """{"error":"the server's English","reason_id":"$id"}"""
            for (act in listOf<() -> Unit>({ vm.updateConfig("net.radio.region", "EU") }, { vm.deleteConfig("net.radio.region") })) {
                vm.clearWriteNote()
                press(act)
                assertEquals(id, ReadFailure.of(assertIs<ConfigWriteNote.Refused>(now.writeNote).why).let { (it as? ReadFailure.Refused)?.textKey ?: (it as ReadFailure.Failed).because }, id)
                assertEquals("populated", word)
            }
        }
        writes = 403 to """{"error":"delegation_denied"}"""
        press { vm.deleteConfig("net.radio.region") }
        assertIs<ConfigWriteNote.Refused>(now.writeNote)
        assertEquals(1, reads, "a no changed nothing, so nothing is read again")
        vm.clearWriteNote()
        assertNull(now.writeNote)
    }

    // csd-case: CSD-023 write_result=failed
    // csd-case: CSD-023 edit=failed
    // csd-case: CSD-023 delete=failed
    @Test
    fun no_answer_is_not_a_no_and_the_list_is_read_again() = runBlocking {
        open()
        for (answer in listOf(500 to """{"error":"x","reason_id":"config.write_failed"}""", BROKEN, 502 to "upstream", null)) {
            writes = answer
            for (act in listOf<() -> Unit>({ vm.updateConfig("net.radio.region", "EU") }, { vm.deleteConfig("net.radio.region") })) {
                val before = reads
                press(act)
                assertEquals(ConfigWriteNote.NotKnown to before + 1, now.writeNote to reads, "$answer")
                assertEquals("populated", word)
            }
        }
        list = BROKEN
        press { vm.deleteConfig("net.radio.region") }
        assertEquals(ConfigWriteNote.NotKnown to "error", now.writeNote to word, "said over a list that could not be read, too")
        vm.refresh()
        assertNull(now.writeNote, "a Refresh takes it away")
    }

    /** The old rows stayed for as long as the new answer took, and so did a secret that Show had drawn. */
    @Test
    fun nothing_of_the_last_answer_is_held_while_a_read_or_a_change_is_out() = runBlocking {
        open()
        device.keeps = { it.call == LIST }
        vm.refresh()
        assertEquals("loading" to null, word to now.sections)
        vm.refresh()
        vm.updateConfig("net.radio.region", "EU")
        vm.deleteConfig("net.radio.region")
        delay(200)
        assertEquals(2 to emptyList(), reads to device.writes(), "nothing is asked twice, and nothing changed under a read")
        device.keeps = { it.method == "DELETE" }
        settled()
        vm.deleteConfig("net.radio.region")
        assertEquals("loading", word)
        device.keeps = { false }
        settled()
        assertEquals("populated", word)
    }

    @Test
    fun a_second_visit_starts_with_nothing_of_the_first() = runBlocking {
        open()
        vm.updateSearchQuery("radio")
        vm.selectCategory("security")
        vm.toggleSection("net")
        writes = BROKEN
        press { vm.deleteConfig("net.radio.region") }
        assertEquals(ConfigWriteNote.NotKnown, now.writeNote)
        vm.stopPolling()
        assertEquals(ConfigScreenData(), now, "nothing is held for the first moment of the next visit")
        device.keeps = { true }
        vm.startPolling()
        assertEquals(ConfigScreenData(reading = true), now)
        assertEquals(Triple("", null, emptySet()), Triple(vm.searchQuery.value, vm.selectedCategory.value, vm.expandedSections.value))
        device.keeps = { false }
        settled()
        assertEquals("populated" to null, word to now.writeNote)
    }

    /** Left with a change on its way: it is not sent again, and the next visit's list is the one from after it. */
    @Test
    fun a_change_that_is_out_when_the_page_is_left_ends_on_its_own() = runBlocking {
        open()
        writes = BROKEN
        device.keeps = { it.method == "PUT" }
        vm.updateConfig("net.radio.region", "EU")
        awaitThat("the change at the device") { device.writes().size == 1 }
        vm.stopPolling()
        vm.startPolling()
        awaitThat("the next visit's read") { now.sections != null }
        assertEquals("loading", word, "the list may be changing just now")
        vm.updateConfig("net.radio.region", "US")
        device.keeps = { false }
        settled()
        assertEquals(listOf("PUT /v1/config/net.radio.region"), device.writes())
        assertEquals(3 to null, reads to now.writeNote, "read again after it, and not said to a visit that did not ask for it")
        writes = 200 to "{}"
        device.keeps = { it.method == "DELETE" }
        vm.deleteConfig("net.radio.region")
        vm.stopPolling()
        device.keeps = { false }
        awaitThat("the delete's answer") { !now.writing }
        delay(200)
        assertEquals(3 to ConfigScreenData(), reads to now, "a page that nobody looks at asks nothing")
    }

    private fun mesh(): MeshConfigViewModel {
        CIRISApiClient.setLocalNodeUrl(device.url)
        return MeshConfigViewModel(device.client).also { made += it }
    }

    private val MeshConfigViewModel.word get() = meshPlaneState(loading.value, readFailure.value, read.value, notServed.value)

    // csd-case: CSD-023 mesh=ok
    // csd-case: CSD-023 mesh=failed
    // csd-case: CSD-023 mesh.kind=answered
    // csd-case: CSD-023 mesh.kind=not_served
    @Test
    fun a_mesh_plane_that_could_not_be_read_is_a_failed_read_and_no_exceptions_english() = runBlocking {
        val mesh = mesh()
        var plane: Pair<Int, String>? = null
        device.says = { plane }
        suspend fun wordFor(answer: Pair<Int, String>?): String {
            plane = answer
            device.keeps = { true }
            mesh.refresh()
            assertEquals("loading" to null, mesh.word to mesh.readFailure.value, "nothing of the last failure while it is asked again")
            device.keeps = { false }
            awaitThat("the plane's answer") { !mesh.loading.value }
            return mesh.word
        }
        for (broken in listOf(null, 200 to "", 500 to "not json", 502 to "upstream")) {
            assertEquals("error", wordFor(broken), "$broken")
            assertEquals(ReadFailure.Failed(null), mesh.readFailure.value)
        }
        for ((answer, said) in listOf(SIGNED_OUT to RefusedText.SESSION_ENDED, STOPPED to RefusedText.STOPPED)) {
            assertEquals("error", wordFor(answer), "$answer: no plane with nothing in it")
            assertEquals(ReadFailure.Refused(said), mesh.readFailure.value)
        }
        assertEquals("not_on_this_node", wordFor(NOBODY))
        assertNull(mesh.readFailure.value)
        assertEquals("populated", wordFor(200 to PLANE))
        assertNull(mesh.error.value)
    }

    /** The plane is asked each time its place on the page comes back: the slower answer to the earlier question is not the plane. */
    @Test
    fun the_mesh_plane_is_what_the_last_question_was_answered_with() = runBlocking {
        val mesh = mesh()
        var asked = 0
        device.says = { if (++asked == 1) { Thread.sleep(700); 500 to "slow" } else 200 to PLANE }
        mesh.refresh()
        awaitThat("the first question") { asked == 1 }
        mesh.refresh()
        awaitThat("the second one's answer") { !mesh.loading.value }
        assertEquals("populated", mesh.word)
        delay(900)
        assertEquals("populated", mesh.word)
    }

    private companion object {
        const val LIST = "GET /v1/config"
        const val PLANE = """{"standing":"effective","refused":false,"settings":[],"registry":[]}"""
        const val SETTINGS = """{
            "net.radio.enabled":{"key":"net.radio.enabled","value":true,"version":2,"updated_by":"owner","scope":"local"},
            "net.radio.frequency_hz":{"key":"net.radio.frequency_hz","value":915000000,"version":1,"updated_by":"owner","scope":"local"},
            "net.radio.region":{"key":"net.radio.region","value":"US","version":1,"updated_by":"owner","scope":"local"},
            "auth.admin_key_ids":{"key":"auth.admin_key_ids","value":["k1","k2"],"version":1,"updated_by":"owner","scope":"local"},
            "llm.api_key":{"key":"llm.api_key","value":"planted-secret","version":1,"updated_by":"owner","scope":"local"}}"""
    }
}
