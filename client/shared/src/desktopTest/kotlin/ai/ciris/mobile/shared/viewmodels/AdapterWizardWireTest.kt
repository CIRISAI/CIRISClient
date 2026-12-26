package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.AgentRead
import ai.ciris.mobile.shared.models.takesOne
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.NotDone
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.viewmodels.AdaptersAssistant.Companion.NO_ANSWER
import ai.ciris.mobile.shared.viewmodels.AdaptersAssistant.Companion.didNot
import ai.ciris.mobile.shared.viewmodels.AdaptersAssistant.Companion.notTaken
import ai.ciris.mobile.shared.viewmodels.AdaptersAssistant.Step
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.BROKEN
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.MAY_NOT
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.NOBODY
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.STOPPED
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.awaitThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The wizard of the adapters page against an AI assistant on a socket: each press is sent once, and what it came to is said (CSD-020). */
@OptIn(ExperimentalCoroutinesApi::class)
class AdapterWizardWireTest {
    private val assistant = AdaptersAssistant()
    private val device = assistant.device
    private lateinit var vm: AdaptersViewModel
    private var savedWords = LocalizationHelper.getManager()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        vm = AdaptersViewModel(device.client, device.url)
        vm.startPolling()
        runBlocking { awaitThat("the list") { !vm.isLoading.value } }
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(listOf(vm))
        assistant.close()
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private val now get() = vm.wizard.value
    private val at get() = now?.at
    private val words get() = (now?.note as? NotDone.Declined)?.words

    /** No call of the wizard is out. */
    private suspend fun idle() = awaitThat("the wizard to be idle: $now") {
        now?.let { !it.busy && it.signIn == null && (it.at != WizardAt.CATALOG || it.types != null) } ?: true
    }

    private suspend fun press(press: () -> Unit) {
        assistant.beforeAnAnswer(press)
        idle()
    }

    private suspend fun start(vararg steps: Step) {
        assistant.steps = steps.toList()
        vm.closeWizard()
        press { vm.addAdapter() }
        press { vm.startWizard("home_assistant") }
    }

    /** The list is read once more by [press], and [press] is over. */
    private suspend fun readsTheList(press: suspend () -> Unit) {
        val reads = assistant.sent("list").size
        press()
        awaitThat("the list") { assistant.sent("list").size > reads && !vm.isLoading.value }
    }

    private val asked = Step("input", required = true, fields = """[{"name":"host","label":"Host","type":"string","required":true},
        {"name":"port","label":"Port","type":"integer","default":5432},{"name":"tls","label":"TLS","type":"boolean"},
        {"name":"password","label":"Password","type":"password"},{"name":"note","label":"Note","type":"string"}]""")

    // csd-case: CSD-020 types=ok
    // csd-case: CSD-020 types=failed
    // csd-case: CSD-020 types.answer=listed
    // csd-case: CSD-020 types.answer=admin_only
    // csd-case: CSD-020 types.answer=refused
    // csd-case: CSD-020 types.answer=not_here
    /** Nothing was drawn until the types had answered, and a second press asked a second time. */
    @Test
    fun add_opens_the_wizard_at_once_and_says_what_can_be_added_or_why_that_is_not_known() = runBlocking {
        assistant.beforeAnAnswer {
            repeat(3) { vm.addAdapter() }
            assertEquals(AdaptersWizard(), now, "open, and asking")
        }
        idle()
        assertEquals(1, assistant.sent("types").size)
        assertEquals(listOf("home_assistant", "weather", "radio"), (now?.types as AgentRead.Ok).value.adapters.map { it.adapterType })
        for ((answer, says) in listOf(
            MAY_NOT to AgentRead.AdminOnly,
            STOPPED to ReadFailure.Refused("notice.stop.text"),
            NOBODY to ReadFailure.NotOnThisNode(),
            BROKEN to ReadFailure.Failed(null),
            NO_ANSWER to ReadFailure.Failed(null),
        )) {
            assistant.instead["types"] = answer
            vm.closeWizard()
            press { vm.addAdapter() }
            assertEquals(says, now?.types.let { (it as? AgentRead.Failed)?.failure ?: it }, "$answer")
        }
    }

    // csd-case: CSD-020 load=done
    // csd-case: CSD-020 load=refused
    // csd-case: CSD-020 load=failed
    @Test
    fun an_adapter_without_a_setup_is_added_by_one_press() = runBlocking {
        press { vm.addAdapter() }
        for ((answer, came) in listOf(
            didNot("Adapter weather is already loaded") to NotDone.Declined(words = "Adapter weather is already loaded"),
            MAY_NOT to NotDone.Declined(NotDone.ADMIN_ONLY),
            BROKEN to NotDone.Unknown,
            NO_ANSWER to NotDone.Unknown,
        )) {
            assistant.instead["load"] = answer
            val sent = assistant.sent("load").size
            readsTheList { press { repeat(2) { vm.loadAdapterDirectly("weather") } } }
            assertEquals(Triple(came, WizardAt.CATALOG, 1), Triple(now?.note, at, assistant.sent("load").size - sent), "$answer")
        }
        assistant.instead -= "load"
        readsTheList { press { vm.loadAdapterDirectly("weather") } }
        assertNull(now, "it is there, and the wizard is over")
        assertTrue("weather_9" in vm.adapters.value.map { it.id })
    }

    // csd-case: CSD-020 start=done:discovery
    // csd-case: CSD-020 start=done:discovery_empty
    // csd-case: CSD-020 start=done:discovery_unread
    // csd-case: CSD-020 step=done:discovery
    /** A scan that had failed said "No devices found on network". */
    @Test
    fun a_scan_that_did_not_work_is_not_one_that_found_nothing() = runBlocking {
        start(Step("discovery"), Step("confirm"))
        assertEquals(WizardAt.DISCOVERY to listOf("http://ha.local:8123"), at to now?.found?.map { it.value })
        assistant.found = "[]"
        start(Step("discovery"), Step("confirm"))
        assertEquals(WizardAt.DISCOVERY_EMPTY, at)
        assistant.instead["step"] = BROKEN
        start(Step("discovery"), Step("confirm"))
        assertEquals(WizardAt.DISCOVERY_UNREAD to null, at to now?.note, "it says so itself, and the address can be typed")
        assistant.instead["step"] = notTaken("mDNS is off")
        press { vm.executeDiscoveryStep() }
        assertEquals(WizardAt.DISCOVERY_UNREAD to "mDNS is off", at to words)
        assistant.instead -= "step"
        assistant.found = """[{"id":"n","label":"Node","value":"http://n.local"}]"""
        press { vm.executeDiscoveryStep() }
        assertEquals(WizardAt.DISCOVERY to null, at to now?.note)
        assertEquals(listOf("http://n.local"), now?.found?.map { it.value })
    }

    // csd-case: CSD-020 start=refused
    // csd-case: CSD-020 start=failed
    // csd-case: CSD-020 restart=refused
    // csd-case: CSD-020 restart=failed
    /** A sign-in that did not start drew the list of adapter types under it, where a press began another adapter. */
    @Test
    fun a_setup_that_does_not_start_is_said_where_it_was_pressed() = runBlocking {
        val gone = 404 to """{"detail":"Adapter type 'mcp' not found or not configurable"}"""
        press { vm.addAdapter() }
        assistant.instead["start"] = gone
        press { vm.startWizard("mcp") }
        assertEquals(WizardAt.CATALOG to "Adapter type 'mcp' not found or not configurable", at to words)
        assertEquals(1, assistant.sent("types").size)
        assistant.instead["start"] = NO_ANSWER
        press { vm.startWizard("mcp") }
        awaitThat("the types again") { assistant.sent("types").size == 2 && now?.types != null }
        assertEquals(NotDone.Unknown, now?.note)

        val types = assistant.sent("types").size
        for (open in listOf({ vm.editAdapterConfig("mcp") }, { vm.reauthAdapter("mcp", "oauth") })) {
            assistant.instead["start"] = gone
            vm.closeWizard()
            assistant.beforeAnAnswer {
                open()
                assertEquals(AdaptersWizard(from = "mcp", busy = true), now, "open at once")
                assertEquals(WizardAt.NONE to "loading", at to now?.stateWord)
            }
            idle()
            assertEquals(Triple(WizardAt.NONE, "none", "Adapter type 'mcp' not found or not configurable"), Triple(at, now?.stateWord, words))
            assistant.instead["start"] = NO_ANSWER
            vm.closeWizard()
            readsTheList { press(open) }
            assertEquals(WizardAt.NONE to NotDone.Unknown, at to now?.note)
        }
        assertEquals(types, assistant.sent("types").size, "a row never asks what can be added")
    }

    // csd-case: CSD-020 restart=done:input
    // csd-case: CSD-020 restart=done:oauth
    /** Edit opened nothing, and the next "Add adapter" opened on its session. */
    @Test
    fun edit_and_sign_in_again_open_on_the_rows_own_adapter() = runBlocking {
        assistant.steps = listOf(asked, Step("oauth"))
        press { vm.editAdapterConfig("home_assistant") }
        assertEquals(WizardAt.INPUT to "home_assistant", at to now?.from)
        vm.closeWizard()
        press { vm.reauthAdapter("home_assistant", "oauth") }
        assertEquals(WizardAt.OAUTH to 1, at to now?.session?.currentStepIndex)
        vm.closeWizard()
        press { vm.addAdapter() }
        assertEquals(WizardAt.CATALOG to null, at to now?.session)
    }

    // csd-case: CSD-020 start=done:input
    // csd-case: CSD-020 step=done:confirm
    /** Two presses before the screen had redrawn sent the step twice, and every value went as text: "false" counts as given. */
    @Test
    fun a_step_is_sent_once_with_its_values_in_their_own_kinds() = runBlocking {
        start(asked, Step("confirm"))
        press { repeat(2) { vm.submitWizardStep(mapOf("host" to "db.local", "password" to "hunter2")) } }
        assertEquals(1, assistant.sent("step").size)
        assertEquals(Json.parseToJsonElement("""{"host":"db.local","port":5432,"tls":false,"password":"hunter2"}"""), assistant.stepsSent().last())
        assertEquals(WizardAt.CONFIRM to setOf("password"), at to now?.secretFields)
    }

    /**
     * What the AI assistant says of a step beside its fields (version 3.1.1, the steps of SQL, of the MCP server and of the
     * accord's traces) was left on the way: one choice looked like several, and a field that is written by the adapter, or
     * that means nothing for what was chosen, like any other.
     */
    @Test
    fun a_step_carries_whether_it_takes_one_and_which_fields_are_asked() = runBlocking {
        val server = Step("input", fields = """[{"name":"port","label":"Port","type":"number","default":3000,"readonly":false,
            "depends_on":{"field":"transport_type","values":["sse","http"]}},{"name":"given","label":"Given","type":"boolean","depends_on":null},
            {"name":"given_at","label":"Given at","type":"string","readonly":true}]""")
        assistant.options = """[{"id":"stdio","label":"stdio"},{"id":"sse","label":"SSE"}]"""
        for ((chosen, sends) in listOf(
            "stdio" to """{"given":true}""",
            "sse" to """{"port":3000,"given":true}""",
        )) {
            start(Step("select", required = true, fields = """[{"name":"transport_type"}]"""), server, Step("confirm"))
            assertEquals(true, now?.session?.currentStep?.takesOne)
            press { vm.submitSelection(chosen) }
            press { vm.submitWizardStep(mapOf("given" to "true", "given_at" to "1999-01-01")) }
            assertEquals(Json.parseToJsonElement(sends), assistant.stepsSent().last())
            assertEquals(WizardAt.CONFIRM, at)
        }
        start(Step("select", required = true, fields = """[{"name":"exposure"}]""", multiple = true), Step("confirm"))
        assertEquals(false, now?.session?.currentStep?.takesOne)
    }

    // csd-case: CSD-020 step=refused
    /** A step that was not taken looked like a press that did nothing. */
    @Test
    fun a_step_that_was_not_taken_says_why_without_the_password_and_stays() = runBlocking {
        start(asked, Step("confirm"))
        for ((says, drawn) in listOf(
            "Cannot reach postgres://u:hunter2@db" to "Cannot reach postgres://u:****@db",
            "Session expired" to "Session expired",
        )) {
            assistant.instead["step"] = notTaken(says)
            press { vm.submitWizardStep(mapOf("host" to "db", "password" to "hunter2")) }
            assertEquals(Triple(WizardAt.INPUT, 0, drawn), Triple(at, now?.session?.currentStepIndex, words))
        }
        assistant.instead["step"] = MAY_NOT
        press { vm.submitWizardStep(mapOf("host" to "db")) }
        assertEquals(NotDone.Declined(NotDone.ADMIN_ONLY), now?.note)
        assistant.instead -= "step"
        press { vm.submitWizardStep(mapOf("host" to "db")) }
        assertEquals(WizardAt.CONFIRM to null, at to now?.note)
    }

    // csd-case: CSD-020 step=failed
    @Test
    fun a_step_without_an_answer_goes_on_from_where_the_session_stands() = runBlocking {
        val typed = mapOf("host" to "db")
        start(asked, Step("confirm"))
        assistant.lost += "step"
        press { vm.submitWizardStep(typed) }
        assertEquals(WizardAt.CONFIRM to null, at to now?.note, "it was taken")
        assistant.lost -= "step"

        start(asked, Step("confirm"))
        assistant.instead["step"] = NO_ANSWER
        press { vm.submitWizardStep(typed) }
        assertEquals(WizardAt.INPUT to NotDone.Unknown, at to now?.note)
        assistant.instead -= "step"
        assistant.signsIn()
        val sent = assistant.sent("step").size
        press { vm.submitWizardStep(typed) }
        assertEquals(WizardAt.CONFIRM to sent, at to assistant.sent("step").size, "it had moved since: the values are not sent to the next step")
    }

    /** A step was taken and nobody said so. What was changed after it was dropped without a word, and after a last step the old value was applied. */
    @Test
    fun another_answer_to_a_step_that_was_taken_is_told_so_and_applies_nothing() = runBlocking {
        val typed = mapOf("host" to "db", "password" to "hunter2")
        for ((step, first, other) in listOf<Triple<Step, () -> Unit, () -> Unit>>(
            Triple(asked, { vm.submitWizardStep(typed) }, { vm.submitWizardStep(typed + ("password" to "hunter3")) }),
            Triple(Step("select"), { vm.submitSelection("a") }, { vm.submitSelection("a,b") }),
            Triple(Step("discovery"), { vm.submitManualUrl("http://10.0.0.8") }, { vm.submitManualUrl("http://10.0.0.9") }),
            Triple(Step("discovery"), { vm.submitManualUrl("http://10.0.0.8") }, vm::executeDiscoveryStep),
        )) for ((next, stands) in listOf(listOf(Step("confirm")) to WizardAt.CONFIRM, emptyList<Step>() to WizardAt.READY)) {
            start(step, *next.toTypedArray())
            val here = at
            assistant.lost += listOf("step", "status")
            press(first)
            assertEquals(here to NotDone.Unknown, at to now?.note, "$step")
            assistant.lost.clear()
            val sent = assistant.sent("step").size
            press(other)
            assertEquals(Triple(stands, NotDone.Declined(NotDone.TAKEN_BEFORE), sent), Triple(at, now?.note, assistant.sent("step").size), "$step, then $next")
        }
        delay(200)
        assertEquals(0, assistant.sent("complete").size, "nothing is applied before the person has read that")
        readsTheList { press { vm.applyConfiguration() } }
        assertEquals(1 to null, assistant.sent("complete").size to now)
    }

    /** The next choice can't be offered with what was given first. Every correction was dropped, and the same words came back each time. */
    @Test
    fun another_answer_is_told_so_too_while_the_wizard_cannot_go_on() = runBlocking {
        fun typed(password: String) = mapOf("host" to "db", "password" to password)
        start(asked, Step("select"), Step("confirm"))
        val does = device.says
        var says: Pair<Int, String>? = notTaken("No tables for u:hunter2")
        device.says = { sent -> if (assistant.at == 1 && sent.path.endsWith("/step")) says else does(sent) }
        press { vm.submitWizardStep(typed("hunter2")) }
        assertEquals(WizardAt.INPUT to NotDone.Declined(words = "No tables for u:****"), at to now?.note)
        for ((answer, came) in listOf(
            notTaken("No tables for u:hunter2") to NotDone.Declined(NotDone.TAKEN_BEFORE, "No tables for u:****"),
            STOPPED to NotDone.Declined("notice.stop.text"),
            null to NotDone.Declined(NotDone.TAKEN_BEFORE),
        )) {
            says = answer
            press { vm.submitWizardStep(typed("hunter3")) }
            assertEquals(WizardAt.INPUT to came, at to now?.note, "$answer")
        }
        device.says = does
        press { vm.submitWizardStep(typed("hunter3")) }
        assertEquals(WizardAt.SELECT to NotDone.Declined(NotDone.TAKEN_BEFORE), at to now?.note)
        assertEquals(listOf("hunter2"), assistant.stepsSent().mapNotNull { (it["password"] as? JsonPrimitive)?.content }, "only the first one was ever sent")
        press { vm.submitSelection("a") }
        assertEquals(WizardAt.CONFIRM to null, at to now?.note, "the line goes with the next press")
    }

    // csd-case: CSD-020 start=done:select
    // csd-case: CSD-020 step=done:select
    /** Options that did not come drew a spinner for ever. */
    @Test
    fun a_choice_is_drawn_with_what_it_offers_or_not_at_all() = runBlocking {
        start(Step("select", required = true), Step("confirm"))
        assertEquals(WizardAt.SELECT to listOf("a", "b"), at to now?.options?.map { it.id })
        press { vm.submitSelection("a,b") }
        assertEquals(Json.parseToJsonElement("""{"selection":"a,b"}"""), assistant.stepsSent().last())

        start(Step("discovery"), Step("select"), Step("confirm"))
        val does = device.says
        device.says = { sent -> if (assistant.at == 1 && sent.path.endsWith("/step")) null else does(sent) }
        press { vm.selectDiscoveredItem(now!!.found!!.single()) }
        assertEquals(WizardAt.DISCOVERY to NotDone.Unknown, at to now?.note, "the wizard is where it was")
        device.says = does
        val addresses = { assistant.sent("step").count { "selected_url" in it.body } }
        assertEquals(1, addresses())
        assistant.options = "[]"
        press { vm.selectDiscoveredItem(now!!.found!!.single()) }
        assertEquals(WizardAt.SELECT to 0, at to now?.options?.size, "a step that offers nothing is one, too")
        assertEquals(1, addresses(), "the address was taken: it is not sent again")
        press { vm.submitSelection("skip") }
        assertEquals(WizardAt.CONFIRM, at)
    }

    // csd-case: CSD-020 complete=done
    // csd-case: CSD-020 complete=refused
    // csd-case: CSD-020 complete=failed
    /** The wizard closed as if the adapter had been added, whatever applying it had come to. */
    @Test
    fun applying_the_setup_is_done_or_says_that_it_was_not() = runBlocking {
        start(Step("confirm"))
        readsTheList { press { repeat(2) { vm.confirmWizard() } } }
        assertNull(now)
        assertEquals(listOf("start", "step", "complete"), assistant.writes())
        assertTrue("home_assistant_5" in vm.adapters.value.map { it.id })

        assistant.lost += "complete"
        start(Step("confirm"))
        readsTheList { press { vm.confirmWizard() } }
        assertNull(now, "no answer, and the session says that it is completed")
        assistant.lost -= "complete"

        for ((answer, came) in listOf(
            didNot("Configuration validation or application failed") to NotDone.Declined(words = "Configuration validation or application failed"),
            NO_ANSWER to NotDone.Unknown,
        )) {
            start(Step("confirm"))
            assistant.instead["complete"] = answer
            readsTheList { press { vm.confirmWizard() } }
            assertEquals(WizardAt.READY to came, at to now?.note, "$answer")
            val steps = assistant.sent("step").size
            val completes = assistant.sent("complete").size
            assistant.instead -= "complete"
            readsTheList { press { repeat(2) { vm.applyConfiguration() } } }
            assertNull(now)
            assertEquals(steps to completes + 1, assistant.sent("step").size to assistant.sent("complete").size, "only that is sent again, once")
        }
    }

    // csd-case: CSD-020 start=done:oauth
    // csd-case: CSD-020 authorize=done:confirm
    // csd-case: CSD-020 authorize=done:finished
    // csd-case: CSD-020 authorize=refused
    // csd-case: CSD-020 authorize=failed
    /** The configuration was applied as soon as the sign-in was over, with no press. */
    @Test
    fun a_sign_in_in_the_browser_moves_the_wizard_on_and_applies_nothing() = runBlocking {
        for (next in listOf(listOf(Step("confirm")), emptyList())) {
            start(Step("oauth"), *next.toTypedArray())
            for ((answer, came) in listOf(notTaken("no client id") to NotDone.Declined(words = "no client id"), NO_ANSWER to NotDone.Unknown)) {
                assistant.instead["step"] = answer
                press { vm.initiateOAuthStep() }
                assertEquals(Triple(WizardAt.OAUTH, came, null), Triple(at, now?.note, now?.signIn))
            }
            assistant.instead -= "step"
            val sent = assistant.sent("step").size
            assistant.beforeAnAnswer {
                repeat(2) { vm.initiateOAuthStep() }
                assertEquals(SignInWait.Asking, now?.signIn)
            }
            awaitThat("the address") { now?.signIn == SignInWait.Browser("https://sign-in.test/?state=s") }
            vm.initiateOAuthStep()
            assertEquals(1, assistant.sent("step").size - sent)
            assistant.signsIn()
            idle()
            assertEquals((if (next.isEmpty()) WizardAt.READY else WizardAt.CONFIRM) to null, at to now?.note)
        }
        delay(300)
        assertEquals(0, assistant.sent("complete").size, "nothing is applied without a press")
        readsTheList { press { vm.applyConfiguration() } }
        assertEquals(1 to null, assistant.sent("complete").size to now)
    }

    /** Back left the sign-in's reads running for two minutes, and drew "timed out" over the catalog. */
    @Test
    fun stopping_a_sign_in_or_going_back_ends_its_reads() = runBlocking {
        for ((stop, leaves) in listOf(vm::closeWizard to null, vm::wizardBack to WizardAt.CATALOG)) {
            start(Step("oauth"), Step("confirm"))
            vm.initiateOAuthStep()
            awaitThat("a look at the session") { assistant.sent("status").isNotEmpty() }
            stop()
            assertEquals(leaves, at)
            delay(100)
            val looks = assistant.sent("status").size
            delay(1_500)
            assertEquals(looks to leaves, assistant.sent("status").size to at)
            device.forget()
        }
    }

    // csd-case: CSD-020 start=done:device_auth
    // csd-case: CSD-020 step=done:device_auth
    /** The step was drawn as a sign-in in the browser, and ended in "Failed to get OAuth URL from server". */
    @Test
    fun a_sign_in_by_a_code_shows_it_and_asks_until_it_was_typed() = runBlocking {
        start(Step("discovery"), Step("device_auth"), Step("confirm"))
        press { vm.submitManualUrl(" http://portal.test ") }
        assertEquals(WizardAt.DEVICE_AUTH, at)
        vm.initiateOAuthStep()
        awaitThat("the code") { now?.signIn == SignInWait.Code("https://portal.test/device", "WXYZ-1234") }
        assertNull(vm.checkOAuthOnResume(), "it asks on its own")
        val polls = { assistant.stepsSent().count { it["poll"] == JsonPrimitive(true) } }
        awaitThat("two asks") { polls() >= 2 }
        assertEquals(SignInWait.Code("https://portal.test/device", "WXYZ-1234"), now?.signIn, "not typed yet")
        assistant.codeTyped = true
        idle()
        assertEquals(WizardAt.CONFIRM to null, at to now?.note)
        assertEquals(listOf(Json.parseToJsonElement("""{"portal_url":"http://portal.test"}""")), assistant.stepsSent().filter { "portal_url" in it }, "one sign-in was begun")

        assistant.codeTyped = false
        start(Step("device_auth"))
        press { vm.initiateOAuthStep() }
        assertEquals(WizardAt.DEVICE_AUTH to "No portal_url provided", at to words)
    }

    /** What was sent goes on when the person leaves, and nothing is sent after it. */
    @Test
    fun nothing_more_is_sent_for_a_wizard_that_was_closed_or_left() = runBlocking {
        for (leave in listOf(vm::closeWizard, vm::stopPolling)) {
            device.forget()
            vm.startPolling()
            start(Step("confirm"))
            assistant.beforeAnAnswer {
                vm.confirmWizard()
                runBlocking { awaitThat("the step") { assistant.sent("step").size == 1 } }
                leave()
            }
            delay(300)
            assertEquals(listOf("start", "step") to null, assistant.writes() to now)
            assertEquals(0, assistant.sent("status").size)
        }
        vm.startPolling()
        start(Step("confirm"))
        device.keeps = { it.path.endsWith("/complete") }
        vm.confirmWizard()
        awaitThat("the complete") { assistant.sent("complete").size == 1 }
        vm.closeWizard()
        readsTheList { device.keeps = { false } }
        assertTrue("home_assistant_5" in vm.adapters.value.map { it.id }, "what was sent is done, and the list says it")
    }

    /** Back drew the types of the last ask, and from a row's session none. */
    @Test
    fun back_asks_again_what_can_be_added() = runBlocking {
        start(asked)
        assistant.beforeAnAnswer {
            vm.wizardBack()
            assertEquals(AdaptersWizard(), now)
        }
        idle()
        assertEquals(2, assistant.sent("types").size)
        vm.closeWizard()
        press { vm.editAdapterConfig("home_assistant") }
        press { vm.wizardBack() }
        assertEquals(WizardAt.CATALOG to true, at to (now?.types is AgentRead.Ok))
    }
}
