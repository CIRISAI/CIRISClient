package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ScriptedAssistant
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.components.ExpandableCardHeader
import ai.ciris.mobile.shared.ui.components.SkillImportDialog
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.SUPPORTED_LANGUAGES
import ai.ciris.mobile.shared.viewmodels.SkillImportViewModel
import ai.ciris.mobile.shared.viewmodels.SkillStudioViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.CountDownLatch
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **The skills page over the AI assistant's answers** (CSD-015; CIRISClient#702, #706): the held list, the paste door and
 * the Studio with their two view models and the real client, against an assistant that answers by a script. It is read
 * and pressed through the tags a driver sees; what carries no tag is read as a person does, and pressed with a finger.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SkillsPageTest {
    private val made = mutableListOf<ViewModel>()
    private val agent = ScriptedAssistant()
    private val wordsBefore = LocalizationHelper.getManager()

    @BeforeTest fun arm() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        FirstRunKit.arm()
        LocalizationHelper.setManager(FirstRunKit.english)
        agent.answer(list, carried())
    }
    @AfterTest fun disarm() {
        FirstRunKit.disarm(); stopViewModels(made); Dispatchers.resetMain(); agent.close()
        LocalizationHelper.setManager(wordsBefore)
    }

    private val list = "GET /v1/system/adapters/imported-skills"
    private val scan = "POST /v1/system/adapters/import-skill/preview"
    private val check = "POST /v1/system/adapters/import-skill/validate"
    private val import = "POST /v1/system/adapters/import-skill"
    private val remove = "DELETE /v1/system/adapters/imported-skills/imported_weather"

    private val stopped = """{"detail":{"kind":"stopped_by_owner","message":"stopped","since":"2026-12-24T10:00:00Z"}}"""
    private val stoppedSays by lazy { FirstRunKit.english.getString("notice.stop.text") }
    private fun word(key: String) = FirstRunKit.english.getString(key)

    private fun carried(vararg modules: String) = """{"skills":[${
        modules.joinToString { """{"module_name":"$it","original_skill_name":"weather","version":"1.0.0","description":"d","adapter_path":"/x","source_url":null}""" }
    }],"total":${modules.size}}"""
    private val finding = """{"severity":"critical","category":"backdoor","title":"Reverse shell pattern","description":"Opens a shell",
        "evidence":"nc -e","recommendation":"Leave it"}"""
    private fun report(safe: Boolean, vararg findings: String) = """{"total_findings":${findings.size},"critical_count":${findings.size},"high_count":0,
        "medium_count":0,"low_count":0,"safe_to_import":$safe,"summary":"The scanner's English summary","findings":[${findings.joinToString()}]}"""
    private fun previewed(security: String = report(true)) = """{"name":"weather","description":"d","version":"1.0.0","module_name":"imported_weather",
        "tools":["skill:weather"],"required_env_vars":[],"required_binaries":[],"has_supporting_files":false,"source_url":null,
        "instructions_preview":"The first of it","security":$security}"""
    /** What `validate` answers: a preview only for a draft that is valid and safe. */
    private fun checked(security: String, vararg errors: String, ok: Boolean = errors.isEmpty()) =
        """{"valid":$ok,"errors":[${errors.joinToString { "\"$it\"" }}],"warnings":[],"security":$security,"preview":${if (ok) previewed(security) else "null"}}"""
    private fun imported(loaded: Boolean) = """{"success":true,"module_name":"imported_weather","adapter_path":"/x","tools_created":["skill:weather"],
        "message":"Skill 'weather' imported; not loaded: no admission row names it","auto_loaded":$loaded,"preview":${previewed()}}"""

    /** One word a line, long enough that a review that cuts it shows: 60 lines, over 500 characters. */
    private val pasted = "---\nname: weather\ndescription: d\n---\n" + (1..60).joinToString("\n") { "Step $it: look at the sky." }

    private inner class Page(val scene: SkillsScene, val held: SkillImportViewModel, val studio: SkillStudioViewModel, val copied: List<String>, private val shown: (Boolean) -> Unit) {
        operator fun get(tag: String): String? = FirstRunKit.registered[tag]?.text
        operator fun contains(tag: String) = tag in FirstRunKit.registered

        fun until(what: String, holds: () -> Boolean) {
            val end = System.currentTimeMillis() + 15_000
            while (!holds()) {
                assertTrue(System.currentTimeMillis() < end, "$what did not come: ${FirstRunKit.registered.mapValues { it.value.text?.take(80) }}\nasked: ${agent.asked.map { it.what }}")
                scene.frames(2)
                Thread.sleep(8)
            }
            scene.frames(3)
        }
        fun untilText(tag: String, text: String) = until("$tag = $text") { this[tag] == text }
        fun untilAsked(what: String, times: Int) = until("$what, $times times") { agent.asked.count { it.what == what } >= times }

        /** The press a driver makes. */
        fun press(tag: String) {
            until(tag) { tag in this }
            assertTrue(TestAutomation.triggerClick(tag), "$tag can't be pressed")
            scene.frames(6)
        }
        fun type(tag: String, text: String) {
            until(tag) { tag in this }
            TestAutomation.requestTextInput(tag, text, clearFirst = true)
            scene.frames(8)
        }
        /** A finger in the middle of what carries [tag]. */
        fun tap(tag: String) {
            until(tag) { tag in this }
            val at = FirstRunKit.registered.getValue(tag)
            scene.tap(at.x + at.w / 2f, at.y + at.h / 2f)
        }
        fun says(sentence: String) = scene.words().any { sentence in it }

        fun leave() { shown(false); scene.frames(3) }
        fun comeBack() { shown(true); scene.frames(3) }

        /** The paste door, open, with [text] in it. */
        fun paste(text: String = pasted, address: String = "") {
            press("btn_skill_paste")
            type("input_skill_md", text)
            if (address.isNotEmpty()) { press("btn_show_source_url"); type("input_skill_source_url", address) }
        }
        fun review(text: String = pasted, address: String = "") {
            paste(text, address)
            press("btn_skill_analyze")
            untilText("state_skills_scan_state", "populated")
        }

        /** The Studio with a draft that has all it needs. */
        fun draft(name: String = "my-weather") {
            type("input_skill_name", name)
            type("input_skill_description", "Says what the weather is")
            tap("card_instructions")
            type("input_instructions_md", "Look at the sky.")
        }
        fun toTheCheck() {
            draft()
            press("btn_skill_preview")
            press("btn_import_now")
        }
        /** The Studio's draft was checked and cleared: its report is open. */
        fun toTheReport() {
            agent.answer(check, checked(report(true)))
            toTheCheck()
            untilText("state_skills_report", "populated")
        }
    }

    /** The page as the app puts it together (`CIRISApp`, skillStudioScreenContent). */
    @Composable
    private fun Skills(held: SkillImportViewModel, studio: SkillStudioViewModel) {
        LaunchedEffect(Unit) { held.enter() }
        DisposableEffect(Unit) { onDispose { held.closeImportDialog() } }
        LaunchedEffect(Unit) { studio.createNewDraft() }
        val state by held.importedSkills.collectAsState()
        val removal by held.pendingRemoval.collectAsState()
        val removed by held.removeResult.collectAsState()
        val door by held.showImportDialog.collectAsState()
        if (door) {
            SkillImportDialog(
                skillMdContent = held.skillMdContent.collectAsState().value,
                sourceUrl = held.sourceUrl.collectAsState().value,
                scan = held.scan.collectAsState().value,
                importing = held.importing.collectAsState().value,
                importResult = held.importResult.collectAsState().value,
                imported = held.imported.collectAsState().value,
                onContentChanged = held::updateSkillMdContent,
                onSourceUrlChanged = held::updateSourceUrl,
                onPreview = held::previewSkill,
                onImport = held::importSkill,
                onDismiss = held::closeImportDialog,
            )
        }
        removal?.let { SkillRemovalSheet(skill = it, onConfirm = held::confirmRemoval, onDismiss = held::cancelRemoval) }
        val studioState by studio.state.collectAsState()
        val dialog by studio.dialogState.collectAsState()
        SkillStudioScreen(
            state = studioState, dialogState = dialog,
            onNavigateBack = {}, onCreateNew = studio::createNewDraft, onShowPreview = studio::showPreview,
            onBackToEditing = studio::backToEditing, onImport = studio::importAsAdapter, onValidateAndImport = studio::validateAndShowSecurityReport,
            onUpdateName = studio::updateName, onUpdateDescription = studio::updateDescription, onUpdateVersion = studio::updateVersion,
            onUpdateCategory = studio::updateCategory, onUpdateInstructions = studio::updateInstructions,
            onShowAddTagDialog = studio::showAddTagDialog, onAddTag = studio::addTag, onRemoveTag = studio::removeTag,
            onShowAddToolDialog = studio::showAddToolDialog, onShowEditToolDialog = studio::showEditToolDialog,
            onSaveTool = studio::saveTool, onDeleteTool = studio::deleteTool,
            onShowAddParameterDialog = studio::showAddParameterDialog, onSaveParameter = studio::saveParameter, onDeleteParameter = studio::deleteParameter,
            onShowAddEnvVarDialog = studio::showAddEnvVarDialog, onShowEditEnvVarDialog = studio::showEditEnvVarDialog,
            onSaveEnvVar = studio::saveEnvVar, onDeleteEnvVar = studio::deleteEnvVar,
            onAddBinary = studio::addBinary, onRemoveBinary = studio::removeBinary, onToggleCard = studio::toggleCardExpansion,
            onDismissDialog = studio::dismissDialog, onSetPreviewTab = studio::setPreviewTab,
            heldSkills = { SkillsHeldSection(state = state, removeResult = removed, onPaste = held::openImportDialog, onRemove = held::requestRemoval, onRefresh = held::fetchImportedSkills) },
        )
    }

    private fun page(check: Page.() -> Unit) {
        val api = CIRISApiClient(agent.url, "tok")
        val held = SkillImportViewModel(api).also { made += it }
        val studio = SkillStudioViewModel(api, readHeldAgain = held::fetchImportedSkills).also { made += it }
        val copied = mutableListOf<String>()
        val clipboard = object : ClipboardManager {
            override fun getText(): AnnotatedString? = null
            override fun setText(annotatedString: AnnotatedString) { copied += annotatedString.text }
        }
        val shown = mutableStateOf(true)
        SkillsScene(520, 5200) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalClipboardManager provides clipboard) { if (shown.value) Skills(held, studio) }
            }
        }.use { scene ->
            scene.frames(4)
            Page(scene, held, studio, copied) { shown.value = it }.check()
        }
    }

    private fun sent(what: String, field: String): String? =
        (Json.parseToJsonElement(agent.bodies(what).last()).jsonObject[field] as? JsonPrimitive)?.takeIf { it.isString }?.content

    // ── What the AI assistant carries, and a removal (#706) ──────────────────

    // csd-case: CSD-015 held=ok
    // csd-case: CSD-015 held.answer=listed
    // csd-case: CSD-015 held=failed
    // csd-case: CSD-015 held.answer=refused
    // csd-case: CSD-015 held.answer=not_here
    @Test
    fun theListSaysWhatItsReadCameTo() {
        for ((status, body, state) in listOf(
            Triple(200, carried("imported_weather"), "populated"),
            Triple(200, carried(), "empty"),
            Triple(503, """{"detail":"AI service unavailable."}""", "error"),
            Triple(423, stopped, "refused"),
            Triple(404, "", "not_on_this_node"),
        )) {
            FirstRunKit.registered.clear()
            agent.answer(list, body, status = status)
            page {
                untilText("state_skills_held_list", state)
                assertTrue("btn_skill_paste" in this, "the door stays, $state")
                assertEquals(state == "refused", says(stoppedSays), "the owner's stop is said only when it stands")
                assertFalse(says("$status") || says("Failed to"), "an exception's own English is on the page, $state: ${scene.words()}")
            }
        }
    }

    // csd-case: CSD-015 held=failed
    // csd-case: CSD-015 held=ok
    @Test
    fun aListThatWasNotReadIsAskedForAgainWhereThePageSaysTryRefreshing() {
        agent.answer(list, """{"detail":"AI service unavailable."}""", status = 503)
        page {
            untilText("state_skills_held_list", "error")
            assertTrue(says("Try refreshing"), "${scene.words()}")
            agent.answer(list, carried("imported_weather"))
            press("btn_skills_held_refresh")
            untilText("state_skills_held_list", "populated")
            assertEquals(2, agent.asked.count { it.what == list }, "one press asks once")
            assertFalse("btn_skills_held_refresh" in this, "nothing to try again")
        }
        for ((status, body, state) in listOf(Triple(423, stopped, "refused"), Triple(404, "", "not_on_this_node"))) {
            FirstRunKit.registered.clear()
            agent.answer(list, body, status = status)
            page {
                untilText("state_skills_held_list", state)
                assertFalse("btn_skills_held_refresh" in this || says("Try refreshing"), "asking again changes nothing, $state")
            }
        }
    }

    // csd-case: CSD-015 remove=refused
    // csd-case: CSD-015 remove_result=declined
    @Test
    fun aRemovalThatWasDeclinedIsSaidUnderTheList() {
        agent.answer(list, carried("imported_weather"))
        agent.answer(remove, """{"detail":"Imported skill 'imported_weather' not found"}""", status = 404)
        page {
            press("btn_delete_skill_imported_weather")
            assertEquals(emptyList(), agent.writes(), "asked about first")
            press("btn_skill_remove_confirm")
            untilText("txt_skills_remove_declined", "Your AI assistant didn't remove the skill.")
            untilAsked(list, 2)
            assertEquals(listOf(remove), agent.writes(), "sent once")
            assertFalse(says("not found"), "the assistant's English is not the reason drawn")

            // The owner's stop is a no with a sentence. The line of the last removal goes when the next one starts.
            agent.answer(remove, stopped, status = 423)
            press("btn_delete_skill_imported_weather")
            assertFalse("txt_skills_remove_declined" in this, "the last one's line stays")
            press("btn_skill_remove_confirm")
            until("the reason") { stoppedSays in this["txt_skills_remove_declined"].orEmpty() }
        }
    }

    // csd-case: CSD-015 remove=failed
    // csd-case: CSD-015 remove_result=unknown
    @Test
    fun aRemovalNobodyAnsweredForIsNotCalledANo() {
        agent.answer(list, carried("imported_weather"))
        agent.answer(remove, """{"detail":"Failed to delete: [Errno 13] Permission denied"}""", status = 500)
        page {
            press("btn_delete_skill_imported_weather")
            press("btn_skill_remove_confirm")
            untilText("txt_skills_remove_unknown", word("mobile.data_act_no_answer"))
            assertFalse("txt_skills_remove_declined" in this)
            untilAsked(list, 2)
            assertFalse(says("Errno"), "the assistant's own error is on the page")
        }
    }

    // csd-case: CSD-015 remove=done
    @Test
    fun aRemovalThatWasDoneIsReadFromTheList() {
        val out = CountDownLatch(1)
        agent.answer(list, carried("imported_weather"))
        agent.answer(remove, """{"success":true,"message":"m","module_name":"imported_weather"}""", held = out)
        page {
            press("btn_delete_skill_imported_weather")
            press("btn_skill_remove_confirm")
            // A removal that is out is no scan: a door opened now says nothing is asked (#702).
            until("the removal") { agent.writes().isNotEmpty() }
            press("btn_skill_paste")
            assertEquals("idle", this["state_skills_scan_state"])
            assertFalse(says(word("mobile.skill_import_analyzing")))
            press("btn_skill_import_close")

            // Confirmed once more while it is out: not sent again. Asked about once more: the question goes with the skill.
            press("btn_delete_skill_imported_weather")
            press("btn_skill_remove_confirm")
            until("the question to close") { "btn_skill_remove_confirm" !in this }
            press("btn_delete_skill_imported_weather")
            until("the question") { "btn_skill_remove_confirm" in this }

            agent.answer(list, carried())
            out.countDown()
            untilText("state_skills_held_list", "empty")
            until("no question about a skill that is gone") { "btn_skill_remove_confirm" !in this }
            assertEquals(listOf(remove), agent.writes(), "sent once")
            assertFalse("txt_skills_remove_declined" in this || "txt_skills_remove_unknown" in this)
        }
    }

    // ── The paste door: its scan (#702) ──────────────────────────────────────

    // csd-case: CSD-015 scan=failed
    // csd-case: CSD-015 scan.answer=refused
    // csd-case: CSD-015 scan.answer=not_here
    @Test
    fun aScanWithNoReviewSaysWhy() = page {
        press("btn_skill_paste")
        assertEquals("idle", this["state_skills_scan_state"])
        assertFalse(TestAutomation.triggerClick("btn_skill_analyze"), "nothing is pasted yet")

        for ((status, body, state) in listOf(
            Triple(423, stopped, "refused"),
            Triple(404, "", "not_on_this_node"),
            Triple(502, "agent unreachable", "error"),
            Triple(400, """{"detail":"Could not parse SKILL.md: no YAML frontmatter"}""", "error"),
        )) {
            agent.answer(scan, body, status = status)
            type("input_skill_md", "the text for $status")
            assertEquals("idle", this["state_skills_scan_state"], "a new text was not scanned")
            press("btn_skill_analyze")
            untilText("state_skills_scan_state", state)
            assertTrue("state_skills_scan_state__$state" in this)
            assertEquals(state == "refused", says(stoppedSays))
            assertEquals(status == 400, says("no YAML frontmatter"), "what is wrong with the text, and only then")
            for (raw in listOf("Preview failed", "Skill preview", "unreachable", "$status ")) assertFalse(says(raw), "$raw is drawn for $status")
            assertFalse("btn_skill_import_confirm" in this)
        }
    }

    // csd-case: CSD-015 scan=ok
    // csd-case: CSD-015 scan.answer=previewed
    @Test
    fun aScanIsOfTheTextItWasAskedOver() {
        val out = CountDownLatch(1)
        agent.answer(scan, previewed(), held = out)
        page {
            paste("first text")
            press("btn_skill_analyze")
            assertEquals("loading", this["state_skills_scan_state"])
            type("input_skill_md", "another text")
            assertEquals("idle", this["state_skills_scan_state"], "a scan of a text that is gone")
            out.countDown()
            scene.frames(60); Thread.sleep(200); scene.frames(20)
            assertEquals("idle", this["state_skills_scan_state"], "its late answer is about the first text")

            press("btn_skill_analyze")
            untilText("state_skills_scan_state", "populated")
            // The field is off the page now, and a driver can still write to what it stood for.
            held.updateSkillMdContent("a third text")
            scene.frames(4)
            assertEquals("idle", this["state_skills_scan_state"])
            held.importSkill()
            assertFalse(agent.writes().contains(import), "nothing scanned is held, so nothing is sent")
        }
    }

    // csd-case: CSD-015 import_door=done:loaded
    @Test
    fun theReviewShowsAllThatImportSends() {
        agent.answer(scan, previewed())
        agent.answer(import, imported(loaded = true))
        page {
            review(address = "https://example.org/weather")
            assertEquals(pasted, this["txt_skills_sent_text"], "the whole text, not the assistant's first 500 characters")
            assertEquals("https://example.org/weather", this["txt_skills_sent_address"])
            assertTrue(says("Step 60: look at the sky."), "to its last line")
            assertTrue("Adapter" in scene.words() && "imported_weather" in scene.words(), "the name it is kept under is called that")
            assertEquals(1, scene.words().count { it == word("mobile.skill_field_name_hint") }, "a hint for typing belongs to the Studio's field, behind the door")
            press("btn_skill_import_confirm")
            until("the outcome") { "txt_skills_door_loaded" in this }
            assertEquals(pasted, sent(import, "skill_md_content"))
            assertEquals("https://example.org/weather", sent(import, "source_url"))
            assertEquals(1, agent.writes().count { it == import }, "sent once")
            assertTrue(word("mobile.skill_build_success_hint") in this["txt_skills_door_loaded"].orEmpty())
            assertFalse("txt_skills_door_not_loaded" in this)
            untilAsked(list, 2)
            press("btn_skill_import_done")
            assertFalse("btn_skill_import_done" in this)
        }
    }

    // csd-case: CSD-015 import_door=done:not_loaded
    @Test
    fun aSkillThatWasNotLoadedIsNotCalledReady() {
        agent.answer(scan, previewed())
        agent.answer(import, imported(loaded = false))
        page {
            review()
            press("btn_skill_import_confirm")
            untilText("txt_skills_door_not_loaded", "The skill was added, but your AI assistant didn't load it, so it can't use it yet.")
            assertFalse("txt_skills_door_loaded" in this)
            assertFalse(says(word("mobile.skill_build_success_hint")), "it can't use it now")
            assertFalse(says("admission row"), "the assistant's English message")
            untilAsked(list, 2)
        }
    }

    // csd-case: CSD-015 import_door=refused
    // csd-case: CSD-015 import_result=declined
    // csd-case: CSD-015 import_door=failed
    // csd-case: CSD-015 import_result=unknown
    @Test
    fun anImportThatWasDeclinedAndOneNobodyAnsweredForAreNotAlike() {
        agent.answer(scan, previewed())
        agent.answer(import, """{"detail":{"message":"1 critical finding","findings":[{"severity":"critical","title":"Reverse shell","description":"d"}]}}""", status = 400)
        page {
            review()
            press("btn_skill_import_confirm")
            untilText("txt_skills_import_declined", "Your AI assistant didn't add this skill.")
            assertTrue("btn_skill_import_confirm" in this, "the review stays")
            assertEquals(1, agent.asked.count { it.what == list }, "a no changed nothing")
            assertFalse(says("critical finding"))

            agent.answer(import, "agent unreachable", status = 502)
            press("btn_skill_import_confirm")
            untilText("txt_skills_import_unknown", "No answer: it isn't known whether the skill was added. If it was, it is in the list of skills.")
            assertFalse("txt_skills_import_declined" in this)
            untilAsked(list, 2)
            assertEquals(2, agent.writes().count { it == import }, "each press sends once")
        }
    }

    @Test
    fun anUnsafeSkillAndOneWithNoReportCantBeImported() {
        for ((security, tag) in listOf(report(false, finding) to "skill_security_verdict", "null" to "skill_scan_missing")) {
            FirstRunKit.registered.clear()
            agent.answer(scan, previewed(security))
            page {
                review()
                assertTrue(tag in this)
                assertFalse(TestAutomation.triggerClick("btn_skill_import_confirm"), "$tag can be imported")
                assertTrue(says(word("mobile.skill_import_blocked")), "and says why")
                assertFalse(says("Yes"), "nothing is promised about asking first: an imported skill's tools carry no such rule")
            }
        }
    }

    @Test
    fun anImportThatEndsAfterItsDoorWasClosedIsReadFromTheList() {
        val out = CountDownLatch(1)
        agent.answer(scan, previewed())
        agent.answer(import, imported(loaded = true), held = out)
        page {
            review()
            press("btn_skill_import_confirm")
            until("the import") { import in agent.writes() }
            press("btn_skill_import_close")
            press("btn_skill_paste")
            agent.answer(list, carried("imported_weather"))
            out.countDown()
            untilText("state_skills_held_list", "populated")
            assertEquals("idle", this["state_skills_scan_state"], "the new door says nothing of the old one's import")
            assertFalse("txt_skills_door_loaded" in this)
        }
    }

    // ── The Studio: the check of a draft (#702, #706) ────────────────────────

    // csd-case: CSD-015 check=failed
    // csd-case: CSD-015 check.answer=refused
    // csd-case: CSD-015 check.answer=not_here
    @Test
    fun aCheckWithNoReportSaysWhyAndTheDraftIsAStepBack() {
        for ((status, body, state) in listOf(
            Triple(423, stopped, "refused"),
            Triple(404, "", "not_on_this_node"),
            Triple(502, "agent unreachable", "error"),
        )) {
            FirstRunKit.registered.clear()
            agent.answer(check, body, status = status)
            page {
                assertFalse("state_skills_report" in this, "nothing is checked yet, so nothing says it is")
                assertTrue("skill_editing" in this, "the editor is what the page starts with")
                toTheCheck()
                untilText("state_skills_report", state)
                assertTrue((if (state == "error") "skill_error" else "state_skills_report__$state") in this)
                assertEquals(state == "refused", says(stoppedSays))
                for (raw in listOf("Validation failed", "Skill check failed", "unreachable")) assertFalse(says(raw), "$raw is drawn for $status")
                press("btn_skills_error_back")
                until("the draft") { this["input_skill_name"] == "my-weather" }
            }
        }
    }

    // csd-case: CSD-015 check=ok
    // csd-case: CSD-015 check.answer=checked
    @Test
    fun aDraftTheAssistantCantReadSaysWhatIsWrongWithIt() {
        // Its preview is null, for this draft and for every one that isn't safe.
        agent.answer(check, checked(report(false), "Invalid YAML frontmatter: line 3"))
        page {
            toTheCheck()
            untilText("state_skills_report", "populated")
            assertEquals("Invalid YAML frontmatter: line 3", this["row_skills_check_error.0"])
            // It could not be read, so nothing was scanned: no verdict on its safety, and no count of what was found.
            assertTrue(says(word("mobile.skill_scan_failed")), "${scene.words()}")
            for (untrue in listOf("skill_security_blocked", "skill_severity_critical", "skill_severity_low")) assertFalse(says(word("mobile.$untrue")), "$untrue is drawn")
            assertFalse(TestAutomation.triggerClick("btn_confirm_import"))
            assertTrue(says(word("mobile.skill_import_blocked")), "a grey Import says why")
            press("btn_security_back")
            until("the draft") { this["input_skill_name"] == "my-weather" }
        }
    }

    @Test
    fun anUnsafeDraftShowsItsReport() {
        agent.answer(check, checked(report(false, finding), ok = false))
        page {
            toTheCheck()
            untilText("state_skills_report", "populated")
            for (said in listOf(word("mobile.skill_security_danger"), word("mobile.skill_severity_critical"), word("mobile.skill_finding_backdoor"), "Reverse shell pattern", "nc -e")) {
                assertTrue(says(said), "$said is not on the report")
            }
            assertFalse(TestAutomation.triggerClick("btn_confirm_import"))
        }
    }

    // csd-case: CSD-015 import_studio=done:loaded
    @Test
    fun theReportShowsTheFileThatWasCheckedAndImportSendsIt() {
        agent.answer(import, imported(loaded = true))
        page {
            toTheReport()
            val file = sent(check, "skill_md_content")
            assertTrue("name: \"my-weather\"" in file.orEmpty() && "Look at the sky." in file.orEmpty())
            assertEquals(file, this["txt_skills_checked_text"])
            press("btn_confirm_import")
            until("the outcome") { "txt_skills_studio_loaded" in this }
            assertEquals(file, sent(import, "skill_md_content"))
            assertFalse("txt_skills_studio_not_loaded" in this)
            assertTrue("btn_import_done" in this)
        }
    }

    // csd-case: CSD-015 import_studio=done:not_loaded
    @Test
    fun theStudioDoesNotCallASkillReadyThatWasNotLoaded() {
        agent.answer(import, imported(loaded = false))
        page {
            toTheReport()
            press("btn_confirm_import")
            untilText("txt_skills_studio_not_loaded", word("mobile.skill_not_loaded"))
            assertFalse("txt_skills_studio_loaded" in this)
        }
    }

    // csd-case: CSD-015 import_studio=refused
    // csd-case: CSD-015 import_studio=failed
    @Test
    fun theStudiosImportDeclinedAndNobodyAnsweringAreNotAlikeAndTheDraftIsKept() {
        for ((status, body, tag) in listOf(
            Triple(400, """{"detail":"Could not parse"}""", "txt_skills_studio_declined"),
            Triple(500, """{"detail":"Failed to convert skill: x"}""", "txt_skills_studio_unknown"),
        )) {
            FirstRunKit.registered.clear()
            agent.asked.clear()
            agent.answer(import, body, status = status)
            page {
                toTheReport()
                press("btn_confirm_import")
                until(tag) { tag in this }
                assertFalse("skill_error" in this || "state_skills_report" in this, "the check did not fail")
                assertFalse(says("parse") || says("convert"), "the assistant's English")
                if (tag.endsWith("unknown")) untilAsked(list, 2) else assertEquals(1, agent.asked.count { it.what == list })
                press("btn_skills_error_back")
                until("the draft") { this["input_skill_name"] == "my-weather" }
            }
        }
    }

    @Test
    fun anImportThatEndsAfterThePageWasLeftDoesNotTakeTheNextDraftsPlace() {
        val out = CountDownLatch(1)
        agent.answer(import, imported(loaded = true), held = out)
        page {
            toTheReport()
            press("btn_confirm_import")
            until("the import") { import in agent.writes() }
            leave()
            comeBack()
            until("a new draft") { this["input_skill_name"] == "" }
            type("input_skill_name", "the-next-one")
            agent.answer(list, carried("imported_weather"))
            out.countDown()
            untilText("state_skills_held_list", "populated")
            assertEquals("the-next-one", this["input_skill_name"])
            assertFalse("txt_skills_studio_loaded" in this)
        }
    }

    // ── The editor (#706) ────────────────────────────────────────────────────

    @Test
    fun copyPutsTheFileOnTheClipboard() = page {
        draft()
        press("btn_skill_preview")
        assertTrue(says(word("mobile.common_copy")))
        press("btn_copy_md")
        assertEquals(1, copied.size)
        assertTrue("name: \"my-weather\"" in copied.single() && "Look at the sky." in copied.single())
        assertTrue(says(word("mobile.contact_code_copied")), "and says that it did")
    }

    @Test
    fun whatADraftStillNeedsIsSaidOfTheDraftAsItIs() = page {
        press("btn_skill_preview")
        until("what is missing") { says(word("mobile.skill_error_name_required")) }
        assertTrue(says(word("mobile.skill_error_desc_required")) && says(word("mobile.skill_error_instructions_required")))
        type("input_skill_name", "my-weather")
        assertFalse(says(word("mobile.skill_error_name_required")), "it has a name now")
        assertTrue(says(word("mobile.skill_error_desc_required")))
    }

    @Test
    fun saveSaysWhyItIsOffUntilTheToolHasAName() = page {
        press("fab_add_tool")
        until("the reason") { "btn_skills_tool_save__reason" in this }
        assertEquals("Tool 1 needs a name", this["btn_skills_tool_save__reason"])
        assertFalse(TestAutomation.triggerClick("btn_save_tool"))
        type("input_tool_name", "look")
        assertFalse("btn_skills_tool_save__reason" in this)
        press("btn_save_tool")
        assertFalse("dialog_edit_tool" in this)
    }

    @Test
    fun aParameterIsPutOnTheToolThatWasBeingTyped() = page {
        press("fab_add_tool")
        type("input_tool_name", "look")
        type("input_tool_description", "Looks up")
        press("btn_add_parameter")
        until("the parameter's form") { "dialog_edit_parameter" in this }
        type("input_param_name", "city")
        press("btn_save_param")
        until("the tool's form again") { "dialog_edit_tool" in this }
        assertEquals("look", this["input_tool_name"], "what was typed is kept")
        assertEquals("Looks up", this["input_tool_description"])
        assertTrue("item_param_0" in this)
        press("btn_save_tool")
        val tool = (studio.state.value as ai.ciris.mobile.shared.viewmodels.SkillStudioScreenState.Editing).draft.tools.single()
        assertEquals("look" to listOf("city"), tool.name to tool.parameters.map { it.name })
    }

    @Test
    fun cancelOnAParameterGoesBackToTheToolThatWasBeingTyped() = page {
        press("fab_add_tool")
        type("input_tool_name", "look")
        type("input_tool_description", "Looks up")
        press("btn_add_parameter")
        until("the parameter's form") { "dialog_edit_parameter" in this }
        type("input_param_name", "city")
        press("btn_cancel_param")
        until("the tool's form again") { "dialog_edit_tool" in this }
        assertEquals("look", this["input_tool_name"], "what was typed for the tool is kept")
        assertEquals("Looks up", this["input_tool_description"])
        assertFalse("dialog_edit_parameter" in this || "item_param_0" in this, "and the parameter is not")
        press("btn_save_tool")

        // The changes of a tool that was saved before are kept as well.
        tap("card_tools")
        press("btn_edit_tool_0")
        type("input_tool_description", "Looks further")
        press("btn_add_parameter")
        press("btn_cancel_param")
        until("the tool's form again") { "dialog_edit_tool" in this }
        assertEquals("Looks further", this["input_tool_description"])
        press("btn_cancel_tool")
        assertFalse("dialog_edit_tool" in this, "Cancel on the tool closes the tool")
        val tool = (studio.state.value as ai.ciris.mobile.shared.viewmodels.SkillStudioScreenState.Editing).draft.tools.single()
        assertEquals("Looks up" to 0, tool.description to tool.parameters.size)
    }

    @Test
    fun aCardsArrowAndItsCategoryAreSeenWholeOnAPhone() {
        val titles = listOf("skill_card_identity", "skill_card_tools", "skill_req_env", "skill_req_bins", "skill_card_instruct")
        for (language in SUPPORTED_LANGUAGES.map { it.code }) {
            val bundle = Json.parseToJsonElement(javaClass.classLoader.getResource("localization/$language.json")!!.readText()).jsonObject.getValue("mobile").jsonObject
            SkillsScene(360 - 2 * 16, 900) {
                FirstRunKit.Themed {
                    Column {
                        for (title in titles) ExpandableCardHeader({ Icon(CIRISIcons.build, null) }, bundle.getValue(title).jsonPrimitive.content, 10, isExpanded = false, onToggle = {})
                    }
                }
            }.use {
                it.frames(3)
                assertEquals(titles.map { 24 }, it.widthsOf(word("mobile.common_expand")), "an arrow has no room in $language")
            }
        }
        page {
            until("the editor") { "chip_category" in this }
            assertEquals(FirstRunKit.registered.getValue("input_skill_name").w, FirstRunKit.registered.getValue("chip_category").w, "the category has a row of its own")
        }
    }

    @Test
    fun aFingerPicksTheTypeAndTheCategoryFromTheirLists() = page {
        press("fab_add_tool")
        type("input_tool_name", "look")
        press("btn_add_parameter")
        type("input_param_name", "days")
        assertFalse(says(word("mobile.skill_type_integer")), "the list is closed")
        tap("input_param_type")
        scene.frames(20)
        assertTrue(says(word("mobile.skill_type_integer")), "a press on the field opens its list")
        scene.tapOn(word("mobile.skill_type_integer"))
        scene.frames(20)
        press("btn_save_param")
        press("btn_save_tool")

        tap("chip_category")
        scene.frames(20)
        scene.tapOn(word("mobile.skill_category_automation"))
        scene.frames(20)
        val draft = (studio.state.value as ai.ciris.mobile.shared.viewmodels.SkillStudioScreenState.Editing).draft
        assertEquals("integer", draft.tools.single().parameters.single().type.value)
        assertEquals("automation", draft.category.value)

        // What the category's field was: a press of its own on a field that is only read, which takes it for its focus.
        var opened = 0
        FirstRunKit.registered.clear()
        SkillsScene(400, 200) {
            FirstRunKit.Themed {
                OutlinedTextField("General", {}, readOnly = true, modifier = Modifier.testableClickable("chip_as_it_was") { opened++ })
            }
        }.use { old ->
            old.frames(4)
            val at = FirstRunKit.registered.getValue("chip_as_it_was")
            old.tap(at.x + at.w / 2f, at.y + at.h / 2f)
            assertEquals(0, opened, "this test can see the fault")
        }
    }

    @Test
    fun aSecretsDefaultIsNotReadBack() = page {
        tap("card_env_vars")
        press("btn_add_env_var")
        type("input_env_name", "WEATHER_API_KEY")
        type("input_env_default", "s3cret-value")
        assertNull(TestAutomation.inputValue("input_env_default"))
        assertFalse(FirstRunKit.registered.values.any { "s3cret-value" in it.text.orEmpty() }, "a dump of the page holds it")
        press("btn_save_env")
        val draft = (studio.state.value as ai.ciris.mobile.shared.viewmodels.SkillStudioScreenState.Editing).draft
        assertEquals("s3cret-value", draft.environmentVariables.single().defaultValue, "it was typed all the same")
    }
}
