package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.models.SetupOptions
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import ai.ciris.mobile.shared.viewmodels.AgeAnswer
import ai.ciris.mobile.shared.viewmodels.SUPPORTED_LANGUAGES
import ai.ciris.mobile.shared.viewmodels.WizardStep
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * What hiding costs, on the page where it is chosen (CSD-088 §2.2, CIRISClient#698): "Hide when I talk" uses about 67 GB a
 * month each way on a computer at home and 8.4 GB on a phone's mobile data, whether the person writes or not. The node says
 * so in its options; the page has to say it before the choice is made. The figures are those a server 0.7.8 serves.
 */
class HidingCostsDrawnTest {

    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun disarm() { FirstRunKit.disarm(); Dispatchers.resetMain() }

    private fun options(nodeClass: String, classes: String = CLASSES, relayPhone: Boolean = nodeClass.startsWith("phone")) = SetupOptions.fromBody(
        Json.parseToJsonElement(
            """{"announce":{"default":true},"anonymous":{"available":false},"relay":{"can_opt_out":true,"carries":{"shaped_only":"rows_and_tier_packets"},"default":{"off":true,"offering":true,"shaped_only":true},"is_fact":false,"phone_wifi_charging_only":$relayPhone,"reach":{"announced":"all","unannounced":"contacts_only"}},"shaping":{"classes":[$classes],"default_position":"off","files_max_bytes":{"off":null,"offering":null,"shaped_only":0},"link_count":8,"node_class":"$nodeClass","positions":["off","offering","shaped_only"]}}""",
        )
    )

    /** The privacy page of first run with "Advanced" open, on a device of [nodeClass]. */
    private fun page(options: SetupOptions?, words: LocalizationManager = FirstRunKit.english, check: (SetupRig, WordScene) -> Unit) = SetupRig().use { r ->
        r.options.options = options
        r.vm.loadPrivacyOptions()
        r.vm.setAge(AgeAnswer.ADULT)
        r.vm.goTo(WizardStep.PRIVATE)
        WordScene(390, 1600) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalLocalization provides words) {
                    SetupWizard(viewModel = r.vm, sources = r.sources, onFinished = {}, providerSignIn = null, claimPin = { null }, openBrowser = { false })
                }
            }
        }.use { s ->
            s.frames(30)
            assertTrue(TestAutomation.triggerClick(SetupTags.PRIVATE_ADVANCED), "Advanced opens")
            s.frames(40)
            check(r, s)
        }
    }

    private fun said(position: String): String? = FirstRunKit.registered["${SetupTags.SHAPING}__cost.$position"]?.text

    @Test
    fun a_computer_at_home_reads_what_each_way_of_hiding_costs_it_before_it_picks_one() = page(options("home")) { _, s ->
        assertEquals("Messages go out as soon as you write them. Someone watching the network can see when you are active.", said("off"))
        val figures = "Each message waits about 0.5 seconds. It moves about 2800 bytes a second. It uses about 67 GB a month in each direction, whether or not you talk."
        assertEquals(
            "Someone watching the network can't see when, or how much, you talk to people who also chose this.\n$figures Calls and files can still be seen.",
            said("offering"),
        )
        assertEquals(
            "No call or file shows someone watching the network what you are doing.\n$figures No calls or streams. People who didn't choose this can't reach you. Files can't be sent or received in this mode.",
            said("shaped_only"),
        )
        val question = s.words(SetupTags.SHAPING)
        assertTrue("The figures below are for this device. Takes effect the next time CIRIS starts." in question, "$question")
    }

    @Test
    fun a_phone_reads_the_figures_for_mobile_data_too_because_the_one_choice_covers_both_networks() = page(options("phone_wifi")) { _, s ->
        val both = "On a phone this applies on Wi-Fi and on mobile data. On mobile data each message would wait about 4 seconds. This setting would use about 8.4 GB of mobile data a month in each direction."
        assertEquals(
            "Someone watching the network can't see when, or how much, you talk to people who also chose this.\n" +
                "Each message waits about 1 second. It moves about 1400 bytes a second. It uses about 33.5 GB a month in each direction, whether or not you talk. Calls and files can still be seen.\n$both",
            said("offering"),
        )
        assertTrue(said("shaped_only").orEmpty().endsWith(both))
        assertFalse(said("off").orEmpty().contains("mobile data"), "sending at once costs nothing on either network")
        assertTrue(s.words(SetupTags.RELAY).any { "On a phone this runs only on Wi-Fi while charging." in it })
    }

    @Test
    fun a_figure_the_device_does_not_send_is_left_out_and_never_a_zero() = page(options("home", classes = """{"class":"home","mean_latency_ms":500}""")) { _, _ ->
        assertEquals(
            "Someone watching the network can't see when, or how much, you talk to people who also chose this.\nEach message waits about 0.5 seconds. Calls and files can still be seen.",
            said("offering"),
        )
    }

    @Test
    fun without_any_figures_the_page_does_not_announce_them() = page(options("home", classes = "")) { _, s ->
        assertEquals("Someone watching the network can't see when, or how much, you talk to people who also chose this.\nCalls and files can still be seen.", said("offering"))
        assertTrue("Takes effect the next time CIRIS starts." in s.words(SetupTags.SHAPING))
    }

    @Test
    fun the_figures_are_written_as_the_persons_language_writes_them() {
        page(options("phone_wifi"), WordScene.wordsIn("de")) { _, _ ->
            val said = said("offering").orEmpty()
            assertTrue("33,5 GB" in said && "8,4 GB" in said, said)
            assertTrue("1 Sekunde." in said && "4 Sekunden" in said, said)
        }
        page(options("home"), WordScene.wordsIn("fr")) { _, _ -> assertTrue("0,5 seconde." in said("offering").orEmpty(), said("offering")) }
        page(options("home"), WordScene.wordsIn("ja")) { _, _ -> assertTrue("0.5秒" in said("offering").orEmpty(), said("offering")) }
    }

    /** The waits a server 0.7.8 names are 0.5, 1 and 4 seconds; the number and its word have to go together in each language. */
    @Test
    fun a_wait_is_said_with_the_form_the_language_has_for_its_number() {
        for ((lang, nodeClass, waits) in listOf(
            Triple("es", "phone_wifi", listOf("espera alrededor de 1 segundo.", "alrededor de 4 segundos.")),
            Triple("ru", "phone_wifi", listOf("около 1 секунды.", "около 4 секунд.")),
            Triple("uk", "phone_wifi", listOf("приблизно 1 секунду.", "приблизно 4 секунди.")),
            Triple("uk", "home", listOf("приблизно 0,5 секунди.")),
            Triple("ar", "phone_wifi", listOf("نحو 1 ثانية.", "نحو 4 ثوانٍ.")),
            Triple("ar", "home", listOf("نحو 0.5 ثانية.")),
        )) page(options(nodeClass), WordScene.wordsIn(lang)) { _, _ ->
            val said = said("offering").orEmpty()
            assertEquals(emptyList(), waits.filterNot { it in said }, "$lang, $nodeClass: $said")
        }
    }

    /**
     * On mobile data a message waits, and the setting uses the data, whether anybody writes or not. In one sentence the data
     * read as each message's: 8.4 GB for every single one.
     */
    @Test
    fun the_data_a_month_is_said_of_the_setting_and_never_of_each_message() {
        for (lang in SUPPORTED_LANGUAGES.map { it.code }) {
            val both = WordScene.wordsIn(lang).getString("mobile.setup_privacy_phone_both")
            val between = both.substringAfter("{time}").substringBefore("{data}")
            // Thai ends a sentence with a space.
            val ends = if (lang == "th") listOf(" การตั้งค่านี้") else listOf(". ", "。", "።", "۔", "।", "။")
            assertTrue(ends.any { it in between }, "$lang says both in one sentence: $both")
        }
    }

    @Test
    fun helping_others_says_whom_it_helps_by_the_answer_above_it_and_what_turning_it_off_means() = page(options("home")) { r, s ->
        fun detail() = s.words(SetupTags.RELAY).single { it.startsWith("Other people can reach each other") }
        assertEquals(
            "Other people can reach each other through this device. It passes messages along for everyone. It uses your data, and connections already passed along can't be taken back. Takes effect the next time CIRIS starts.",
            detail(),
        )
        assertTrue(TestAutomation.triggerClick("${SetupTags.VISIBILITY}.only_added"))
        assertTrue(TestAutomation.triggerClick("${SetupTags.SHAPING}.shaped_only"))
        assertTrue(TestAutomation.triggerClick("${SetupTags.RELAY}.no"))
        s.frames(30)
        assertEquals("shaped_only", r.vm.state.value.changes.privacy.shapingPick)
        val now = detail()
        assertTrue("It passes messages along for your contacts only." in now, now)
        assertTrue("At the highest level it passes along messages only" in now, now)
        assertTrue("You can connect through others, but others can't connect through you." in now, now)
    }

    private companion object {
        const val CLASSES = """{"bytes_per_s":7000,"class":"server","file_1mb_ms":149797,"mean_latency_ms":200,"monthly_cover_bytes_each_way":167546880000,"on_by_default":true},{"bytes_per_s":2800,"class":"home","file_1mb_ms":374492,"mean_latency_ms":500,"monthly_cover_bytes_each_way":67018752000,"on_by_default":false},{"bytes_per_s":1400,"class":"phone_wifi","file_1mb_ms":748983,"mean_latency_ms":1000,"monthly_cover_bytes_each_way":33509376000,"on_by_default":false},{"bytes_per_s":350,"class":"phone_cellular","file_1mb_ms":2995932,"mean_latency_ms":4000,"monthly_cover_bytes_each_way":8377344000,"on_by_default":false}"""
    }
}
