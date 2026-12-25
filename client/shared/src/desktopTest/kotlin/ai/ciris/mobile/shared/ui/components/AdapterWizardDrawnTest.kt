package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.models.AgentRead
import ai.ciris.mobile.shared.models.ConfigFieldData
import ai.ciris.mobile.shared.models.ConfigSessionData
import ai.ciris.mobile.shared.models.ConfigStepData
import ai.ciris.mobile.shared.models.DiscoveredItemData
import ai.ciris.mobile.shared.models.FieldCondition
import ai.ciris.mobile.shared.models.LoadableAdapterData
import ai.ciris.mobile.shared.models.LoadableAdaptersData
import ai.ciris.mobile.shared.models.SelectOptionData
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.NotDone
import ai.ciris.mobile.shared.ui.screens.PageOnScreen
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.viewmodels.AdaptersWizard
import ai.ciris.mobile.shared.viewmodels.SignInWait
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the wizard of the adapters page draws at each place it can be, and what its buttons send (CSD-020). */
class AdapterWizardDrawnTest {
    private var shown by mutableStateOf(AdaptersWizard())
    private val pressed = mutableListOf<Any>()
    private val opened = mutableListOf<String>()
    private val actions = AdapterWizardActions(
        onSelectType = { pressed += "set up $it" },
        onLoadDirectly = { pressed += "add $it" },
        onSubmitFields = { pressed += it },
        onSubmitSelection = { pressed += "choose $it" },
        onConfirm = { pressed += "confirm" },
        onApply = { pressed += "apply" },
        onSelectDiscoveredItem = { pressed += "take ${it.value}" },
        onSubmitManualUrl = { pressed += "address $it" },
        onRescan = { pressed += "scan" },
        onSignIn = { pressed += "sign in" },
        onBack = { pressed += "back" },
        onDismiss = { pressed += "close" },
        openPage = { opened += it },
    )

    private fun wizard(words: LocalizationManager = FirstRunKit.english, use: PageOnScreen.() -> Unit) =
        PageOnScreen(words) { AdapterWizardCard(shown, actions) }.use(use)

    private fun PageOnScreen.draw(next: AdaptersWizard) {
        shown = next
        settle()
    }

    /** What a call came to: until now the wizard waited for it. */
    private fun PageOnScreen.answer(next: AdaptersWizard) {
        draw(shown.copy(busy = true))
        draw(next)
    }

    private fun english(key: String) = FirstRunKit.english.getString(key)

    private fun at(type: String, required: Boolean = false, fields: List<ConfigFieldData> = emptyList(), index: Int = 0, collected: Map<String, String> = emptyMap(), multiple: Boolean = false) =
        AdaptersWizard().on(ConfigSessionData("s1", "demo", "active", index, 3, ConfigStepData(type, type, "Step", null, required, fields, multiple), collected))

    private fun type(name: String, setup: Boolean = false, lacks: List<String> = emptyList()) = LoadableAdapterData(
        name, name, name, requiresConfiguration = setup, workflowType = null, stepCount = 1, requiresOauth = false,
        serviceTypes = emptyList(), platformAvailable = true, missingDependencies = lacks,
    )

    /** A failed read was the same line as nothing to add, and nothing at all was drawn while it was out. */
    @Test
    fun the_catalog_says_what_can_be_added_or_why_that_is_not_known() = wizard {
        val all = LoadableAdaptersData(listOf(type("home_assistant", setup = true), type("weather"), type("radio", lacks = listOf("rtl_sdr"))), 3, 1, 2)
        for ((types, word) in listOf(
            null to "loading",
            AgentRead.AdminOnly to "refused",
            AgentRead.Failed(ReadFailure.Refused("notice.stop.text")) to "refused",
            AgentRead.Failed(ReadFailure.NotOnThisNode()) to "not_on_this_node",
            AgentRead.Failed(ReadFailure.Failed(null)) to "error",
            AgentRead.Ok(all.copy(adapters = all.adapters.takeLast(1))) to "empty",
            AgentRead.Ok(all) to "populated",
        )) {
            draw(AdaptersWizard(types = types))
            assertEquals("catalog" to word, this["card_adapters_wizard"] to this["state_adapters_types"])
            assertEquals(listOf("state_adapters_types__$word"), tags.filter { it.startsWith("state_adapters_types__") })
        }
        assertFalse(tags.any { "radio" in it }, "one that lacks something on this device is not offered")
        press("item_adapter_type_home_assistant")
        press("btn_adapters_pick_load.weather")
        press("btn_wizard_close")
        assertEquals(listOf<Any>("set up home_assistant", "add weather", "close"), pressed)
    }

    /** A sign-in that had not started drew what can be added under it, where a press began another adapter. */
    @Test
    fun a_wizard_that_a_row_opened_never_offers_what_can_be_added() = wizard(PageOnScreen.german) {
        val opening = AdaptersWizard(from = "demo", busy = true)
        for ((state, word, line) in listOf(
            Triple(opening, "loading", emptyMap<String, String>()),
            Triple(opening.copy(busy = false, note = NotDone.Declined(words = "no such adapter")), "none", mapOf("txt_adapters_wizard_declined" to "Der KI-Assistent hat das nicht angenommen.")),
            Triple(opening.copy(busy = false, note = NotDone.Unknown), "none", mapOf("txt_adapters_wizard_unknown" to PageOnScreen.german.getString("mobile.data_act_no_answer"))),
        )) {
            draw(state)
            assertEquals(word, this["card_adapters_wizard"])
            assertEquals(line, tags.filter { it.startsWith("txt_") }.associateWith { this[it] })
            assertFalse(tags.any { "types" in it || "adapter_type" in it })
            assertTrue(canPress("btn_wizard_close") && "btn_wizard_back" !in this)
        }
    }

    /** "No devices found on network" was said of a scan that had not worked, and Connect was off without a word. */
    @Test
    fun a_scan_says_what_it_came_to_and_an_address_can_always_be_typed() = wizard {
        val scan = at("discovery")
        for ((state, word, line) in listOf(
            Triple(scan, "discovery_unread", mapOf("txt_adapters_scan_failed" to english("mobile.adapter_scan_failed"))),
            Triple(scan.copy(found = emptyList()), "discovery_empty", mapOf("txt_adapters_nothing_found" to english("mobile.adapter_no_devices"))),
            Triple(scan.copy(found = listOf(DiscoveredItemData("ha", "Home", "http://ha.local"))), "discovery", emptyMap<String, String>()),
        )) {
            answer(state)
            assertEquals(word, this["card_adapters_wizard"])
            assertEquals(line, tags.filter { it.startsWith("txt_") }.associateWith { this[it] })
            assertEquals(line.isNotEmpty(), canPress("btn_adapters_rescan"))
            assertEquals(english("mobile.adapter_url_reason") to false, this["btn_submit_manual_url__reason"] to canPress("btn_submit_manual_url"))
        }
        press("item_discovered_ha")
        answer(scan)
        press("btn_adapters_rescan")
        type("input_manual_url", "http://10.0.0.9")
        assertFalse("btn_submit_manual_url__reason" in this)
        press("btn_submit_manual_url")
        answer(scan.copy(note = NotDone.Declined(words = "no such host")))
        assertEquals("http://10.0.0.9", this["input_manual_url"], "an address that was not taken can be mended")
        assertEquals(listOf<Any>("take http://ha.local", "scan", "address http://10.0.0.9"), pressed)
    }

    private val form = listOf(
        ConfigFieldData("host", "Host", "string", required = true, defaultValue = null, helpText = null),
        ConfigFieldData("port", "Port", "integer", required = false, defaultValue = "5432", helpText = null),
        ConfigFieldData("tls", "TLS", "boolean", required = false, defaultValue = "True", helpText = null),
        ConfigFieldData("api_key", "Key", "string", required = true, defaultValue = null, helpText = null),
    )

    /** The button was off while required fields were blank and did not say so. A declined step had lost what was typed. */
    @Test
    fun a_form_says_what_it_lacks_and_keeps_what_was_typed_until_the_step_is_taken() = wizard {
        draw(at("input", required = true, fields = form))
        assertEquals("" to "5432", this["input_config_host"] to this["input_config_port"])
        assertEquals(english("mobile.adapter_step_required_reason") to false, this["btn_adapters_submit_form__reason"] to canPress("btn_adapters_submit_form"))
        type("input_config_host", "db.local")
        assertFalse(canPress("btn_adapters_submit_form"), "the key is missing")
        type("input_config_api_key", "hunter2")
        press("input_config_tls")
        assertFalse("btn_adapters_submit_form__reason" in this)
        press("btn_adapters_submit_form")
        answer(shown.copy(note = NotDone.Declined(words = "no route to db.local")))
        assertEquals("db.local" to null, this["input_config_host"] to this["input_config_api_key"], "a secret is never read back")
        press("btn_adapters_submit_form")
        val sent = mapOf("host" to "db.local", "api_key" to "hunter2", "tls" to "false")
        assertEquals(listOf<Any>(sent, sent), pressed)
        assertFalse(tags.any { "hunter2" in this[it].orEmpty() })

        draw(at("input", required = true, fields = form, index = 1))
        assertEquals("" to false, this["input_config_host"] to canPress("btn_adapters_submit_form"), "the next step starts without it")
    }

    /** Options that had not come drew a spinner for ever, and with none ticked the button was a press that did nothing. */
    @Test
    fun a_choice_says_what_it_offers_and_what_it_lacks() = wizard {
        val offers = listOf(SelectOptionData("a", "Lights", null, defaultEnabled = true), SelectOptionData("b", "Doors", "Front"))
        draw(at("select", required = true).copy(options = offers))
        assertEquals(listOf("Lights,Doors", "true", "false"), listOf("txt_adapters_options", "opt_adapters_option.a", "opt_adapters_option.b").map { this[it] })
        press("opt_adapters_option.b")
        press("btn_adapters_choose_next")
        press("opt_adapters_option.a")
        press("opt_adapters_option.b")
        assertEquals(english("mobile.setup_missing_choose") to false, this["btn_adapters_choose_next__reason"] to canPress("btn_adapters_choose_next"))
        draw(at("select", index = 1).copy(options = offers.takeLast(1)))
        press("btn_adapters_choose_next")
        draw(at("select", index = 2))
        assertEquals(english("mobile.adapter_no_options"), this["txt_adapters_options"])
        press("btn_adapters_choose_next")
        assertEquals(listOf<Any>("choose a,b", "choose skip", "choose skip"), pressed)
    }

    /** Two databases could be ticked where the adapter means one, and "sqlite,postgres" is none it knows. */
    @Test
    fun one_is_chosen_where_the_step_means_one() = wizard {
        val offers = listOf("a", "b", "c").map { SelectOptionData(it, it, null, defaultEnabled = it != "c") }
        val goesInto = listOf(ConfigFieldData("dialect", "dialect", "string", required = false, defaultValue = null, helpText = null))
        fun chosen() = listOf("a", "b", "c").filter { this["opt_adapters_option.$it"] == "true" }
        draw(at("select", required = true, fields = goesInto).copy(options = offers))
        assertEquals(listOf("a"), chosen(), "of two that the adapter turns on, the first")
        press("opt_adapters_option.c")
        assertEquals(listOf("c"), chosen())
        press("opt_adapters_option.c")
        assertEquals(listOf("c"), chosen(), "the step needs one")
        press("btn_adapters_choose_next")

        draw(at("select", fields = goesInto, index = 1).copy(options = offers))
        press("opt_adapters_option.b")
        press("opt_adapters_option.b")
        assertEquals(emptyList(), chosen(), "this step goes on without one")
        press("btn_adapters_choose_next")

        draw(at("select", fields = goesInto, index = 2, multiple = true).copy(options = offers))
        press("opt_adapters_option.c")
        assertEquals(listOf("a", "b", "c"), chosen())
        press("btn_adapters_choose_next")
        assertEquals(listOf<Any>("choose c", "choose skip", "choose a,b,c"), pressed)
    }

    /** The moment of a consent could be typed over, and an address was asked of a server that has none. */
    @Test
    fun a_form_asks_only_what_counts_and_shows_what_is_not_the_persons_to_change() = wizard {
        fun field(name: String, type: String = "string", value: String? = null) = ConfigFieldData(name, name, type, required = false, defaultValue = value, helpText = null)
        val fields = listOf(
            field("tls", "boolean"),
            field("path").copy(askedWhile = FieldCondition("tls", listOf("true"))),
            field("port", "integer", "3000").copy(askedWhile = FieldCondition("transport", listOf("sse", "http"))),
            field("given_at", value = "2026-12-24T07:00:00Z").copy(readOnly = true),
            field("on_record", "boolean", "true").copy(readOnly = true),
        )
        draw(at("input", fields = fields, collected = mapOf("transport" to "stdio")))
        fun asks() = tags.filter { it.startsWith("input_config_") }.map { it.removePrefix("input_config_") }.toSet()
        assertEquals(setOf("tls", "given_at", "on_record"), asks())
        press("input_config_tls")
        assertEquals(setOf("tls", "path", "given_at", "on_record"), asks(), "the switch asks for it")

        assertEquals("2026-12-24T07:00:00Z", this["input_config_given_at"])
        assertFalse(TestAutomation.hasInputSink("input_config_given_at") || TestAutomation.hasInputSink("input_config_on_record") || canPress("input_config_on_record"))
        assertTrue(TestAutomation.hasInputSink("input_config_path"))

        draw(at("input", fields = fields, collected = mapOf("transport" to "sse"), index = 1))
        assertEquals("3000", this["input_config_port"])
    }

    /** X and Back stood beside a sign-in that was out, and a sign-in with a code was drawn as one in the browser. */
    @Test
    fun a_sign_in_shows_what_to_do_and_only_its_stop() = wizard {
        draw(at("oauth"))
        press("btn_oauth_sign_in")
        press("btn_wizard_back")
        val code = english("mobile.adapter_device_code").replace("{address}", "https://portal.test/device")
        for ((type, wait, says) in listOf(
            Triple("oauth", SignInWait.Asking, null),
            Triple("oauth", SignInWait.Browser("https://sign-in.test/"), null),
            Triple("device_auth", SignInWait.Code("https://portal.test/device", "WXYZ-1234"), code.replace("{code}", "WXYZ-1234")),
            Triple("device_auth", SignInWait.Code("https://portal.test/device", null), "https://portal.test/device"),
        )) {
            draw(at(type).copy(signIn = wait))
            assertEquals(type to english("mobile.adapter_waiting_auth"), this["card_adapters_wizard"] to this["txt_adapters_waiting"])
            assertEquals(says, if ("txt_adapters_user_code" in this) this["txt_adapters_user_code"] else null)
            assertEquals(listOfNotNull("btn_adapters_open_browser".takeIf { wait is SignInWait.Browser }, "btn_adapters_stop_sign_in"), tags.filter { it.startsWith("btn_") }.sorted())
        }
        assertEquals(listOf("https://sign-in.test/"), opened, "opened once, by itself")
        draw(at("oauth").copy(signIn = SignInWait.Browser("https://sign-in.test/")))
        press("btn_adapters_open_browser")
        assertEquals(3, opened.size, "again when it is drawn again, and by the press")
        press("btn_adapters_stop_sign_in")
        assertEquals(listOf<Any>("sign in", "back", "close"), pressed)
    }

    /** The configuration was applied with no press after a sign-in, and the wizard was gone whatever that had come to. */
    @Test
    fun nothing_is_applied_without_the_last_press() = wizard {
        val confirm = at("confirm", collected = mapOf("host" to "db.local", "api_key" to "hunter2"))
        draw(confirm)
        assertEquals("confirm" to null, this["card_adapters_wizard"] to this["txt_adapters_collected"])
        press("btn_wizard_confirm")
        val ready = AdaptersWizard().on(confirm.session!!.copy(currentStepIndex = 3, currentStep = null))
        for ((note, line) in listOf(
            null to ("txt_adapters_signed_in" to "You are signed in. Nothing changes until you press ${english("mobile.adapter_confirm_apply")}."),
            NotDone.Declined(words = "the port is in use") to ("txt_adapters_wizard_declined" to "The AI assistant didn't accept this."),
            NotDone.Unknown to ("txt_adapters_wizard_unknown" to english("mobile.data_act_no_answer")),
        )) {
            draw(ready.copy(note = note))
            assertEquals("ready", this["card_adapters_wizard"])
            assertEquals(mapOf(line), tags.filter { it.startsWith("txt_") }.associateWith { this[it] })
            press("btn_adapters_finish")
        }
        assertEquals(listOf<Any>("confirm", "apply", "apply", "apply"), pressed)
    }

    /** On the step after it, and in place of what is said once every step was taken. */
    @Test
    fun an_answer_that_came_too_late_says_what_counts_and_how_to_change_it() = wizard(PageOnScreen.german) {
        val confirm = at("confirm", index = 2, collected = mapOf("host" to "db.local", "api_key" to "hunter2"))
        for (state in listOf(confirm, confirm.on(confirm.session!!.copy(currentStepIndex = 3, currentStep = null)))) {
            draw(state.copy(note = NotDone.Declined(NotDone.TAKEN_BEFORE)))
            val line = "Der KI-Assistent hat das nicht angenommen.\nEs gilt weiterhin, was Sie beim ersten Mal angegeben haben. " +
                "Um etwas anderes anzugeben, gehen Sie zurück und richten Sie den Adapter erneut ein."
            assertEquals(line, this["txt_adapters_wizard_declined"])
            assertFalse("txt_adapters_signed_in" in this)
            press("btn_wizard_back")
        }
        assertEquals(listOf<Any>("back", "back"), pressed)
    }

    /** Whatever is out: nothing can be pressed twice meanwhile, and the wizard can be closed. */
    @Test
    fun a_call_that_is_out_leaves_only_the_way_out() = wizard {
        for (state in listOf(at("input", fields = form), at("discovery"), at("select"), at("confirm"))) {
            draw(state.copy(busy = true))
            assertEquals("loading", this["card_adapters_wizard"])
            assertEquals(listOf("btn_wizard_back", "btn_wizard_dismiss"), tags.filter { it.startsWith("btn_") || it.startsWith("item_") || it.startsWith("input_") }.sorted())
        }
    }
}
