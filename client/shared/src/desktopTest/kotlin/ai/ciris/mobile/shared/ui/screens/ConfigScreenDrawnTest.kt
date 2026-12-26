package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.configDisplay
import ai.ciris.mobile.shared.api.configEditText
import ai.ciris.mobile.shared.api.configMasked
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.ConfigViewModel
import ai.ciris.mobile.shared.viewmodels.StubbedDevice
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the settings page draws of an answer, what a change or a delete is asked and what it came to (CSD-023). */
@OptIn(ExperimentalCoroutinesApi::class)
class ConfigScreenDrawnTest {
    private var data by mutableStateOf(ConfigScreenData())
    private val pressed = mutableListOf<String>()
    private val made = mutableListOf<ViewModel>()
    private var savedWords = LocalizationHelper.getManager()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(made)
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private fun item(key: String, json: String, at: String? = null, by: String = "owner-1") = Json.parseToJsonElement(json).let {
        ConfigItem(key, configDisplay(it), updatedAt = at, updatedBy = by, isSensitive = configMasked(key, null), editValue = configEditText(it), value = it)
    }

    private val settings = ConfigScreenData(listOf(
        ConfigSection("auth", listOf(item("auth.admin_key_ids", """["k1","k2"]""")), category = "security"),
        ConfigSection("database", listOf(item("database.path", "\"/data\"", at = "2026-12-24")), category = "database"),
        ConfigSection("net", listOf(item("net.on", "true"), item("net.gain", "1.5"), item("net.hz", "915000000"), item("net.name", "\"US\"", by = "")), category = null),
    ))

    private fun page(words: LocalizationManager = FirstRunKit.english, use: PageOnScreen.() -> Unit) = PageOnScreen(words) {
        ConfigScreen(
            configData = data,
            searchQuery = "",
            selectedCategory = null,
            expandedSections = setOf("auth", "database", "net"),
            onSearchQueryChange = {},
            onCategorySelect = {},
            onToggleSection = {},
            onAskChange = { pressed += "ask" },
            onUpdateConfig = { key, value -> pressed += "$key = $value" },
            onDeleteConfig = { pressed += "delete $it" },
            onRefresh = { pressed += "refresh" },
        )
    }.use(use)

    private fun PageOnScreen.draw(next: ConfigScreenData) {
        data = next
        settle()
    }

    private val PageOnScreen.rows get() = tags.filter { it.startsWith("row_config_") }

    /** The list stayed on the page while it was read again, with a secret that Show had drawn still in clear. */
    @Test
    fun a_read_or_a_change_that_is_out_draws_loading_and_no_row() = page {
        draw(settings)
        assertEquals("********", this["txt_config_value_auth.admin_key_ids"])
        press("btn_config_reveal_auth.admin_key_ids")
        assertEquals("k1, k2", this["txt_config_value_auth.admin_key_ids"])
        for (out in listOf(ConfigScreenData(reading = true), settings.copy(writing = true))) {
            draw(out)
            assertEquals("loading", this["state_config_settings"])
            assertTrue("config_loading" in this)
            assertEquals(emptyList(), rows)
            assertFalse("input_config_search" in this || "txt_config_value_auth.admin_key_ids" in this)
            await("the reason") { "btn_config_refresh__reason" in this }
            assertEquals("Loading" to false, this["btn_config_refresh__reason"] to canPress("btn_config_refresh"))
        }
        draw(settings)
        assertEquals("populated" to "********", this["state_config_settings"] to this["txt_config_value_auth.admin_key_ids"], "behind its dots again")
        press("btn_config_refresh")
        assertEquals(listOf("refresh"), pressed)
    }

    @Test
    fun an_answer_that_lists_nothing_says_why() = page {
        fun failure(status: Int, body: String) = ConfigScreenData(readFailure = ReadFailure.of(AnsweredError.of("API error: HTTP $status", status, body, carriedSession = true)))
        for ((state, word, tagAndText) in listOf(
            Triple(ConfigScreenData(emptyList()), "empty", "config_empty" to "No configurations found"),
            Triple(failure(403, """{"error":"x","reason_id":"config.not_owner"}"""), "refused", "state_config_settings__refused" to "Only the owner of this device can change this."),
            Triple(failure(500, """{"error":"x","reason_id":"config.read_failed"}"""), "unknown", "state_config_settings__unknown" to "This device couldn't read its settings."),
            Triple(failure(404, ""), "not_on_this_node", "config_not_on_this_node" to "This isn't available on this device yet."),
            Triple(ConfigScreenData(readFailure = ReadFailure.Failed(null)), "error", "config_error" to "Couldn't read this"),
        )) {
            draw(state)
            assertEquals(word, this["state_config_settings"])
            assertTrue(tagAndText.second in this[tagAndText.first].orEmpty(), "$word: ${this[tagAndText.first]}")
            assertEquals(emptyList(), rows, word)
        }
        draw(ConfigScreenData())
        assertEquals("idle", this["state_config_settings"])
        assertFalse("config_empty" in this, "nobody has asked yet")
    }

    /** It said "Updated: Unknown by …" of every setting of this device, which sends no time. */
    @Test
    fun who_changed_a_setting_and_when_is_drawn_as_far_as_the_device_said_it() = page {
        draw(settings)
        assertEquals("Updated by owner-1", this["txt_config_changed_by.net.on"])
        assertEquals("Updated: 2026-12-24 by owner-1", this["txt_config_changed_by.database.path"])
        assertFalse("txt_config_changed_by.net.name" in this)
    }

    @Test
    fun every_word_of_the_list_is_in_the_readers_language() = page(PageOnScreen.german) {
        draw(settings)
        assertEquals(listOf("Adapter", "Dienste", "Sicherheit"), listOf("adapters", "services", "security").map { this["chip_config_category_$it"] })
        assertEquals("auth\nEinstellungen: 1\nSicherheit", this["item_config_section_auth"])
        assertEquals("database\nEinstellungen: 1\nDatenbank", this["item_config_section_database"])
        assertEquals("net\nEinstellungen: 4", this["item_config_section_net"])
        assertEquals("Aktualisiert von owner-1", this["txt_config_changed_by.net.on"])
        press("btn_config_edit_net.hz")
        assertEquals("Wert", this["txt_config_edit_value_label"], "it was the note label of a support ticket")
        assertEquals("Ändern Sie den Wert, um ihn zu speichern.", this["btn_config_dialog_save__reason"])
    }

    @Test
    fun save_is_off_with_its_reason_until_the_text_is_another_value_of_the_same_type() = page {
        draw(settings)
        fun saysFor(key: String, text: String): String? {
            press("btn_config_edit_$key")
            assertEquals("Change the value to save it." to false, this["btn_config_dialog_save__reason"] to canPress("btn_config_dialog_save"), "$key: nothing was changed yet")
            type("input_config_edit_value", text)
            val why = if ("btn_config_dialog_save__reason" in this) this["btn_config_dialog_save__reason"] else null
            assertEquals(why == null, canPress("btn_config_dialog_save"), "$key = $text: off exactly while it says why")
            if (why == null) press("btn_config_dialog_save") else press("btn_config_dialog_cancel")
            assertFalse("input_config_edit_value" in this)
            return why
        }
        assertEquals("This setting takes only a whole number.", saysFor("net.hz", "868 MHz"))
        assertEquals("This setting takes only a number.", saysFor("net.gain", "loud"))
        assertEquals("This setting takes only true or false.", saysFor("net.on", "yes"))
        assertEquals("This setting is a list or a group of values. Keep its brackets and quotes as they were.", saysFor("auth.admin_key_ids", "k1"))
        assertEquals(List(4) { "ask" }, pressed, "nothing was sent")
        pressed.clear()
        assertEquals(null, saysFor("net.hz", "868000000"))
        assertEquals(null, saysFor("net.name", "EU"))
        assertEquals(listOf("ask", "net.hz = 868000000", "ask", "net.name = EU"), pressed)
    }

    /** It said that a delete cannot be undone, which is not so: the setting can be set again, only not here. */
    @Test
    fun a_delete_says_what_it_does_and_is_sent_from_the_sheet_alone() = page {
        draw(settings)
        press("btn_config_delete_net.hz")
        assertEquals(listOf("ask"), pressed)
        assertEquals("net.hz", this["config_delete_fact_1"])
        assertEquals("This device will treat this setting as not set. You can't set it again on this page, so note its value first if you may need it.", this["config_delete_fact_2"])
        assertEquals("This device signs it. Only you can see it.", this["config_delete_fact_3"])
        assertFalse(tags.any { "cannot be undone" in (this[it] ?: "") })
        press("btn_config_delete_cancel")
        assertFalse("sheet_config_delete" in this)
        press("btn_config_delete_net.hz")
        press("btn_config_delete_confirm")
        assertFalse("sheet_config_delete" in this)
        assertEquals(listOf("ask", "ask", "delete net.hz"), pressed)
    }

    @Test
    fun what_the_last_change_came_to_is_said_over_the_list() = page {
        fun no(status: Int, body: String) = ConfigWriteNote.Refused(AnsweredError.of("API error: HTTP $status", status, body, carriedSession = true))
        for ((note, words) in listOf(
            no(409, """{"error":"x","reason_id":"config.owner_row_in_force"}""") to "This device didn't make the change: The owner has already set this and it cannot be changed here.",
            no(400, "") to "This device didn't make the change: No reason given",
        )) {
            draw(settings.copy(writeNote = note))
            assertEquals(words, this["txt_config_write_refused"])
            assertFalse("txt_config_write_not_known" in this)
            assertEquals(6 + 3, rows.size, "the list stays under it")
        }
        draw(settings.copy(writeNote = ConfigWriteNote.NotKnown))
        assertEquals("It is not known whether this change was made. The list below is read again.", this["txt_config_write_not_known"])
        assertFalse("txt_config_write_refused" in this)
        draw(settings)
        assertFalse("txt_config_write_not_known" in this)
    }

    /** The page on its real view model and a real socket. */
    @Test
    fun a_change_and_a_delete_on_a_real_socket() {
        val device = StubbedDevice()
        var region: String? = "US"
        var refuse = false
        fun row() = """{"key":"net.radio.region","value":"$region","version":1,"updated_by":"owner-1","scope":"local"}"""
        device.says = { sent ->
            when {
                sent.method == "GET" -> 200 to if (region == null) "{}" else """{"net.radio.region":${row()}}"""
                refuse -> 409 to """{"error":"x","reason_id":"config.key_undecided"}"""
                sent.method == "PUT" -> { region = "EU"; 200 to row() }
                else -> { region = null; 200 to """{"status":"deleted","key":"net.radio.region"}""" }
            }
        }
        val vm = ConfigViewModel(device.client, nodeUrl = { device.url }).also { made += it }
        try {
            PageOnScreen {
                val drawn by vm.configData.collectAsState()
                val open by vm.expandedSections.collectAsState()
                ConfigScreen(drawn, "", null, open, {}, {}, vm::toggleSection, vm::clearWriteNote, vm::updateConfig, vm::deleteConfig, vm::refresh)
            }.use {
                it.run {
                    vm.startPolling()
                    await("the list") { "item_config_section_net" in this }
                    press("item_config_section_net")
                    press("btn_config_edit_net.radio.region")
                    type("input_config_edit_value", "EU")
                    press("btn_config_dialog_save")
                    await("the list read again") { "txt_config_value_net.radio.region" in this && this["txt_config_value_net.radio.region"] == "EU" }
                    refuse = true
                    press("btn_config_delete_net.radio.region")
                    press("btn_config_delete_confirm")
                    await("the no") { "txt_config_write_refused" in this }
                    assertEquals("This device didn't make the change: This setting is not decided yet on this device.", this["txt_config_write_refused"])
                    refuse = false
                    press("btn_config_delete_net.radio.region")
                    assertFalse("txt_config_write_refused" in this, "the next question takes the last answer away")
                    press("btn_config_delete_confirm")
                    await("no setting any more") { "config_empty" in this }
                    assertEquals(listOf("PUT", "DELETE", "DELETE"), device.writes().map { call -> call.substringBefore(' ') })
                    assertEquals(setOf("/v1/config", "/v1/config/net.radio.region"), device.sent { true }.map { call -> call.path }.toSet(), "the page asks for these settings alone")
                }
            }
        } finally {
            device.close()
        }
    }

    /** CIRISApp can't be drawn here, so what it hands the page is read in its source: this device's settings, and no second list over them. */
    @Test
    fun the_app_gives_the_page_this_devices_settings_alone() {
        val app = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin")
            .map { File(it, "ai/ciris/mobile/shared/CIRISApp.kt") }.first { it.exists() }.readText()
        val page = app.substringAfter("            Screen.Config -> {\n").substringBefore("\n            }\n")
        assertTrue("ConfigScreen(" in page, page)
        assertEquals(setOf("configViewModel"), Regex("""\b\w+ViewModel\b""").findAll(page).map { it.value }.toSet())
    }
}
