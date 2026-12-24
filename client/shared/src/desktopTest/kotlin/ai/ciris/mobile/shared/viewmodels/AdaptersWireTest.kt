package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.AgentRead
import ai.ciris.mobile.shared.models.ConnectorsList
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.AdapterAct
import ai.ciris.mobile.shared.ui.screens.AdapterActNote
import ai.ciris.mobile.shared.ui.screens.AdapterDetailRead
import ai.ciris.mobile.shared.ui.screens.NotDone
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.viewmodels.AdaptersAssistant.Companion.NO_ANSWER
import ai.ciris.mobile.shared.viewmodels.AdaptersAssistant.Companion.didNot
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.BROKEN
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.MAY_NOT
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.NOBODY
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.NO_ROUTE
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.STOPPED
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.awaitThat
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The adapters page against an AI assistant on a socket: its list, an open row, what a press came to, and a visit (CSD-020). */
@OptIn(ExperimentalCoroutinesApi::class)
class AdaptersWireTest {
    private val assistant = AdaptersAssistant()
    private val device = assistant.device
    private val made = mutableListOf<ViewModel>()
    private lateinit var vm: AdaptersViewModel
    private var savedWords = LocalizationHelper.getManager()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        vm = AdaptersViewModel(device.client, device.url).also { made += it }
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(made)
        assistant.close()
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private val listed get() = vm.adapters.value.map { it.id }
    private fun detail(id: String = "api_1") = vm.adapterDetails.value[id]
    private suspend fun listRead() = awaitThat("the list") { !vm.isLoading.value && !vm.operationInProgress.value }

    /** What [press] sent is over, and the list was read after it. */
    private suspend fun pressed(what: String, press: () -> Unit) {
        val reads = assistant.sent("list").size
        assistant.beforeAnAnswer(press)
        awaitThat(what) { assistant.sent("list").size > reads && !vm.isLoading.value }
        assertEquals(1, assistant.sent("list").size - reads, "$what: the list is read again")
    }

    private suspend fun open() {
        vm.startPolling()
        listRead()
        assertEquals(listOf("api_1", "discord_2"), listed)
    }

    private suspend fun openRow(id: String = "api_1"): AdapterDetailRead? {
        vm.toggleExpanded(id)
        awaitThat("the row's detail") { detail(id) != AdapterDetailRead.Pending }
        return detail(id)
    }

    // csd-case: CSD-020 adapters=ok
    // csd-case: CSD-020 adapters=failed
    // csd-case: CSD-020 adapters.answer=listed
    // csd-case: CSD-020 adapters.answer=refused
    // csd-case: CSD-020 adapters.answer=not_here
    @Test
    fun the_list_is_what_the_assistant_named_or_why_there_is_none() = runBlocking {
        open()
        assertNull(vm.listFailure.value)
        for ((answer, failure) in listOf(
            STOPPED to ReadFailure.Refused("notice.stop.text"),
            NOBODY to ReadFailure.NotOnThisNode(),
            BROKEN to ReadFailure.Failed(null),
            NO_ANSWER to ReadFailure.Failed(null),
        )) {
            assistant.instead["list"] = answer
            vm.startPolling()
            listRead()
            assertEquals(emptyList<String>() to failure, listed to vm.listFailure.value, "$answer")
        }
    }

    /** The page opened on the rows, the open details, the line and the wizard the last visit had left. */
    @Test
    fun a_visit_starts_with_nothing_of_the_last_one() = runBlocking {
        open()
        openRow()
        assistant.instead["reload"] = MAY_NOT
        pressed("the reload") { vm.reloadAdapter("api_1") }
        assertIs<AdapterActNote>(vm.actNote.value)
        vm.addAdapter()
        vm.stopPolling()
        fun atItsStart() = assertEquals(
            listOf(true, emptyList<String>(), null, emptySet<String>(), emptyMap<String, AdapterDetailRead>(), null, null),
            listOf(vm.isLoading.value, listed, vm.listFailure.value, vm.expandedAdapterIds.value, vm.adapterDetails.value, vm.actNote.value, vm.wizard.value),
        )
        atItsStart()
        val before = assistant.sent("list").size
        delay(300)
        assertEquals(before, assistant.sent("list").size, "nothing is asked while the page is closed")

        assistant.running = listOf("mcp_3")
        device.keeps = { true }
        vm.startPolling()
        awaitThat("the ask") { assistant.sent("list").size > before }
        atItsStart()
        device.keeps = { false }
        listRead()
        assertEquals(listOf("mcp_3"), listed)
    }

    // csd-case: CSD-020 detail=ok
    // csd-case: CSD-020 detail=failed
    // csd-case: CSD-020 detail.answer=read
    // csd-case: CSD-020 detail.answer=gone
    // csd-case: CSD-020 detail.answer=refused
    /** Every failure was only logged, and the open row said "None" under Services and Tools. */
    @Test
    fun an_open_row_says_what_its_read_came_to_and_asks_again_after_a_failure() = runBlocking {
        open()
        for ((answer, says) in listOf(
            (404 to """{"detail":"Adapter 'api_1' not found"}""") to AdapterDetailRead.Gone,
            STOPPED to AdapterDetailRead.NotRead(ReadFailure.Refused("notice.stop.text")),
            BROKEN to AdapterDetailRead.NotRead(ReadFailure.Failed(null)),
            NOBODY to AdapterDetailRead.NotRead(ReadFailure.Failed(null)),
            NO_ROUTE to AdapterDetailRead.NotRead(ReadFailure.Failed(null)),
            NO_ANSWER to AdapterDetailRead.NotRead(ReadFailure.Failed(null)),
        )) {
            assistant.instead["detail"] = answer
            assertEquals(says, openRow(), "$answer")
            vm.toggleExpanded("api_1")
        }
        assistant.instead -= "detail"
        assistant.facts = """"services_registered":["tool","weather"],"tools":[],
            "config_params":{"adapter_type":"api","settings":{"host":"db.local","port":5432,"api_key":"***MASKED***","topic":null}}"""
        device.keeps = { it.path.endsWith("/api_1") }
        vm.toggleExpanded("api_1")
        assertEquals(AdapterDetailRead.Pending, detail())
        device.keeps = { false }
        awaitThat("the row's detail") { detail() is AdapterDetailRead.Read }
        val read = (detail() as AdapterDetailRead.Read).details
        assertEquals(listOf("tool", "weather"), read.servicesRegistered)
        assertEquals(mapOf("host" to "db.local", "port" to "5432", "api_key" to "***MASKED***", "topic" to ""), read.configParams?.settings)
        val asked = assistant.sent("detail").size
        vm.toggleExpanded("api_1")
        vm.toggleExpanded("api_1")
        delay(200)
        assertEquals(asked, assistant.sent("detail").size, "what was read is held")
    }

    /** The open row kept the services, tools and counts read before the reload. */
    @Test
    fun a_reload_that_was_made_lets_the_rows_detail_go_and_a_declined_one_keeps_it() = runBlocking {
        open()
        openRow()
        assistant.facts = """"services_registered":["weather"],"tools":[]"""
        fun services() = (detail() as? AdapterDetailRead.Read)?.details?.servicesRegistered
        assistant.instead["reload"] = didNot("Reload failed: no such adapter")
        pressed("the reload") { vm.reloadAdapter("api_1") }
        assertEquals(listOf("tool") to 1, services() to assistant.sent("detail").size)
        assistant.instead -= "reload"
        vm.reloadAdapter("api_1")
        awaitThat("the new detail") { services() == listOf("weather") }
        assertEquals(2, assistant.sent("detail").size)
        listRead()
        vm.refresh()
        awaitThat("the detail again") { assistant.sent("detail").size == 3 && services() != null }
    }

    // csd-case: CSD-020 reload=done
    // csd-case: CSD-020 reload=refused
    // csd-case: CSD-020 reload=failed
    // csd-case: CSD-020 remove=done
    // csd-case: CSD-020 remove=refused
    // csd-case: CSD-020 remove=failed
    // csd-case: CSD-020 act_result=reload_declined
    // csd-case: CSD-020 act_result=reload_unknown
    // csd-case: CSD-020 act_result=remove_declined
    // csd-case: CSD-020 act_result=remove_unknown
    /** What a reload or a removal came to was only logged, and after a failure the list was not read again. */
    @Test
    fun a_reload_and_a_removal_say_what_they_came_to_and_read_the_list_again() = runBlocking {
        open()
        val stop = NotDone.Declined("notice.stop.text")
        for ((act, send) in listOf<Pair<AdapterAct, (String) -> Unit>>(AdapterAct.RELOAD to vm::reloadAdapter, AdapterAct.REMOVE to vm::removeAdapter)) {
            val call = act.name.lowercase()
            for ((answer, came) in listOf(
                didNot("Reload failed: port 8080 is in use") to NotDone.Declined(words = "Reload failed: port 8080 is in use"),
                (400 to """{"detail":"Failed to unload adapter: it is busy"}""") to NotDone.Declined(words = "Failed to unload adapter: it is busy"),
                (404 to """{"detail":"Adapter 'api_1' not found"}""") to NotDone.Declined(words = "Adapter 'api_1' not found"),
                MAY_NOT to NotDone.Declined(NotDone.ADMIN_ONLY),
                STOPPED to stop,
                BROKEN to NotDone.Unknown,
                NOBODY to NotDone.Unknown,
                NO_ANSWER to NotDone.Unknown,
            )) {
                assistant.instead[call] = answer
                val sent = assistant.sent(call).size
                pressed("$act $answer") { repeat(2) { send("api_1") } }
                assertEquals(AdapterActNote(act, "Api", came), vm.actNote.value, "$answer")
                assertEquals(1, assistant.sent(call).size - sent, "$act $answer: sent once")
            }
            assistant.instead -= call
        }
        pressed("the reload") { vm.reloadAdapter("api_1") }
        assertNull(vm.actNote.value, "a press that was done says it by the list")
        pressed("the removal") { vm.removeAdapter("api_1") }
        assertEquals(listOf("discord_2") to null, listed to vm.actNote.value)
    }

    @Test
    fun the_line_goes_with_the_next_press_with_the_question_before_a_removal_and_with_a_refresh() = runBlocking {
        open()
        assistant.instead["reload"] = MAY_NOT
        for (next in listOf({ vm.refresh() }, { vm.removeAdapter("discord_2") })) {
            pressed("the reload") { vm.reloadAdapter("api_1") }
            assertIs<AdapterActNote>(vm.actNote.value)
            pressed("the next press") {
                next()
                assertNull(vm.actNote.value)
            }
        }
        assertEquals(listOf("api_1"), listed)
        pressed("the reload") { vm.reloadAdapter("api_1") }
        assertIs<AdapterActNote>(vm.actNote.value)
        vm.clearActNote()
        assertNull(vm.actNote.value)
    }

    /** One that is out goes on when the page is left. What it came to is not said on the next visit, and none is sent beside it. */
    @Test
    fun a_press_of_the_last_visit_is_neither_lost_nor_said_on_this_one() = runBlocking {
        open()
        assistant.instead["reload"] = MAY_NOT
        device.keeps = { it.path.endsWith("/reload") }
        vm.reloadAdapter("api_1")
        awaitThat("the reload") { assistant.sent("reload").size == 1 }
        vm.stopPolling()
        vm.startPolling()
        awaitThat("the list") { !vm.isLoading.value }
        vm.removeAdapter("api_1")
        assertEquals(listOf("reload"), assistant.writes())
        val reads = assistant.sent("list").size
        device.keeps = { false }
        awaitThat("the list again") { !vm.operationInProgress.value && assistant.sent("list").size > reads && !vm.isLoading.value }
        assertNull(vm.actNote.value)
        pressed("the removal") { vm.removeAdapter("api_1") }
        assertEquals(listOf("reload", "remove"), assistant.writes())
    }

    /** What was open and read about an adapter goes with it. */
    @Test
    fun a_row_that_left_the_list_is_not_open_when_it_comes_back() = runBlocking {
        open()
        openRow()
        assistant.running = listOf("discord_2")
        pressed("the list") { vm.fetchAdapters() }
        assertEquals(emptySet<String>() to null, vm.expandedAdapterIds.value to detail())
    }

    private fun connectors() = AdapterConnectorsViewModel(connectorsBackendOf(device.client)).also { made += it }

    /** The connectors were asked for [times] times so far, and the last answer is there. */
    private suspend fun AdapterConnectorsViewModel.read(times: Int) {
        awaitThat("the connectors") { assistant.sent("connectors").size >= times && list.value != ConnectorsList.Loading }
        assertEquals(times, assistant.sent("connectors").size)
    }

    // csd-case: CSD-020 connectors=ok
    // csd-case: CSD-020 connectors=failed
    // csd-case: CSD-020 connectors.answer=listed
    // csd-case: CSD-020 connectors.answer=admin_only
    // csd-case: CSD-020 connectors.answer=refused
    // csd-case: CSD-020 connectors.answer=not_here
    /** The section asked again each time it was drawn: it scrolls out of a list and comes back. */
    @Test
    fun the_connectors_are_asked_for_once_in_a_visit_and_again_at_a_refresh() = runBlocking<Unit> {
        val vm = connectors()
        vm.startVisit()
        vm.refresh()
        assertEquals(0, assistant.sent("connectors").size, "not before the section is drawn")
        repeat(3) { vm.loadOnce() }
        vm.read(1)
        repeat(3) { vm.loadOnce() }
        assertEquals(listOf("c1"), (vm.list.value as ConnectorsList.Ready).connectors.map { it.connectorId })
        var reads = 1
        for ((answer, says) in listOf(
            MAY_NOT to ConnectorsList.AdminOnly,
            STOPPED to ConnectorsList.Failed(ReadFailure.Refused("notice.stop.text", "HTTP 423")),
            NOBODY to ConnectorsList.Failed(ReadFailure.NotOnThisNode("HTTP 404")),
        )) {
            assistant.instead["connectors"] = answer
            vm.refresh()
            vm.read(++reads)
            assertEquals(says, vm.list.value)
        }
        assistant.instead -= "connectors"
        device.keeps = { true }
        vm.startVisit()
        vm.loadOnce()
        assertEquals(ConnectorsList.Loading, vm.list.value, "nothing of the last visit while the read is out")
        device.keeps = { false }
        vm.read(++reads)
        assertIs<ConnectorsList.Ready>(vm.list.value)
    }

    // csd-case: CSD-020 connector_test=done:passed
    // csd-case: CSD-020 connector_test=refused
    // csd-case: CSD-020 connector_test=failed
    // csd-case: CSD-020 connector_remove=done
    // csd-case: CSD-020 connector_remove=refused
    // csd-case: CSD-020 connector_remove=failed
    /** A connector that had left read as "This isn't available here". */
    @Test
    fun a_test_and_a_removal_tell_a_no_from_no_answer_and_read_the_connectors_again() = runBlocking {
        val vm = connectors()
        vm.loadOnce()
        vm.read(1)
        var reads = 1
        for ((answer, came) in listOf(
            (404 to """{"detail":"Connector c1 not found"}""") to NotDone.Declined(words = "Connector c1 not found"),
            MAY_NOT to NotDone.Declined(NotDone.ADMIN_ONLY),
            STOPPED to NotDone.Declined("notice.stop.text"),
            NOBODY to NotDone.Unknown,
            BROKEN to NotDone.Unknown,
            NO_ANSWER to NotDone.Unknown,
        )) {
            assistant.instead["connector_test"] = answer
            assistant.instead["connector_remove"] = answer
            assistant.beforeAnAnswer { repeat(2) { vm.test("c1") } }
            vm.read(++reads)
            assertEquals(came, vm.tests.value["c1"]?.let { NotDone.of(it) }, "a test: $answer")
            assistant.beforeAnAnswer { repeat(2) { vm.remove("c1") } }
            vm.read(++reads)
            assertEquals(came, vm.removeRefused.value["c1"]?.let { NotDone.of(it) }, "a removal: $answer")
        }
        assertEquals(12, assistant.writes().size, "each sent once")
        assistant.instead.clear()
        vm.test("c1")
        vm.read(++reads)
        assertIs<AgentRead.Ok<*>>(vm.tests.value["c1"])
        vm.remove("c1")
        vm.read(++reads)
        assertTrue((vm.list.value as ConnectorsList.Ready).connectors.isEmpty())
        assertTrue(vm.removeRefused.value.isEmpty() && vm.tests.value.isEmpty())
    }
}
