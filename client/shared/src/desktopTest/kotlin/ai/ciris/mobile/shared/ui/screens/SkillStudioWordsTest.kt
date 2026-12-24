package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.models.DraftProblem
import ai.ciris.mobile.shared.models.EnvVarRequirement
import ai.ciris.mobile.shared.models.ParameterType
import ai.ciris.mobile.shared.models.SecurityFinding
import ai.ciris.mobile.shared.models.SecurityReport
import ai.ciris.mobile.shared.models.SkillDraft
import ai.ciris.mobile.shared.models.ToolDefinition
import ai.ciris.mobile.shared.models.ToolParameter
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.AssistantSaid
import ai.ciris.mobile.shared.viewmodels.PreviewTab
import ai.ciris.mobile.shared.viewmodels.SkillStudioDialogState
import ai.ciris.mobile.shared.viewmodels.SkillStudioScreenState
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * **Every word of the Skill Studio is the bundle's** (CSD-015; CIRISClient#706). It is drawn here with a bundle in which no
 * sentence has a Latin letter, and with a draft that has none either: a Latin word left on the page is written in code,
 * and is English for everybody.
 */
class SkillStudioWordsTest {
    private val home = File(System.getProperty("java.io.tmpdir"), "ciris-skill-words-${UUID.randomUUID()}")
    private val before = LocalizationHelper.getManager()
    private lateinit var marked: LocalizationManager

    @BeforeTest fun arm() {
        FirstRunKit.arm()
        val english = SkillStudioWordsTest::class.java.classLoader.getResource("localization/en.json")!!.readText()
        home.mkdirs()
        File(home, "en.json").writeText(marked(Json.parseToJsonElement(english)).toString())
        FirstRunKit.english // read before the loader is pointed elsewhere, because it is kept for every other test
        LocalizationResourceLoader.init(home)
        marked = LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader()).also { runBlocking { it.initialize() } }
        LocalizationResourceLoader.init(File(home, "none"))
        LocalizationHelper.setManager(marked)
    }
    @AfterTest fun disarm() {
        FirstRunKit.disarm()
        LocalizationHelper.setManager(before)
        home.deleteRecursively()
    }

    private val latin = Regex("[A-Za-z]")
    private fun marked(e: JsonElement): JsonElement = when (e) {
        is JsonObject -> JsonObject(e.mapValues { marked(it.value) })
        is JsonPrimitive -> if (!e.isString) e else JsonPrimitive(
            // What a sentence is filled with keeps its name
            Regex("""\{\w+\}|[^{]+|\{""").findAll(e.content).joinToString("") { if (it.value.startsWith("{") && it.value.endsWith("}")) it.value else latin.replace(it.value, "ж") },
        )
        else -> e
    }

    private fun words(state: SkillStudioScreenState, dialog: SkillStudioDialogState = SkillStudioDialogState.None): List<String> =
        SkillsScene(520, 4200) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalLocalization provides marked) {
                    SkillStudioScreen(
                        state = state, dialogState = dialog,
                        onNavigateBack = {}, onCreateNew = {}, onShowPreview = {}, onBackToEditing = {}, onImport = {}, onValidateAndImport = {},
                        onUpdateName = {}, onUpdateDescription = {}, onUpdateVersion = {}, onUpdateCategory = {}, onUpdateInstructions = {},
                        onShowAddTagDialog = {}, onAddTag = {}, onRemoveTag = {},
                        onShowAddToolDialog = {}, onShowEditToolDialog = {}, onSaveTool = {}, onDeleteTool = {},
                        onShowAddParameterDialog = {}, onSaveParameter = {}, onDeleteParameter = { _, _ -> },
                        onShowAddEnvVarDialog = {}, onShowEditEnvVarDialog = {}, onSaveEnvVar = {}, onDeleteEnvVar = {},
                        onAddBinary = {}, onRemoveBinary = {}, onToggleCard = {}, onDismissDialog = {}, onSetPreviewTab = {},
                    )
                }
            }
        }.use { it.frames(30); it.words() }

    private val tool = ToolDefinition(
        name = "1", description = "2", whenToUse = "3",
        parameters = ParameterType.entries.map { ToolParameter(name = "4", type = it, description = "5", required = true, default = "6") },
    )
    private val full = SkillDraft(
        name = "7", description = "8", version = "9", tags = listOf("10"), instructions = "11", tools = listOf(tool, ToolDefinition(name = "")),
        environmentVariables = listOf(EnvVarRequirement("12", "13", true, "14"), EnvVarRequirement("15", "16", false)), requiredBinaries = listOf("17"),
    )
    private val everyCard = setOf("metadata", "tools", "env_vars", "binaries", "instructions")
    private val editing = SkillStudioScreenState.Editing(full, everyCard, SkillDraft(name = "?", tools = listOf(ToolDefinition("")), environmentVariables = listOf(EnvVarRequirement(""))).validate())
    private fun report(safe: Boolean, vararg severities: String) = SecurityReport(
        criticalCount = severities.count { it == "critical" }, safeToImport = safe, summary = "18",
        findings = severities.map { SecurityFinding(it, "backdoor", "19", "20", "21", "22") },
    )

    @Test
    fun noWordOfTheStudioIsWrittenInCode() {
        val drawn = mapOf(
            "the editor" to words(editing),
            "the empty editor" to words(SkillStudioScreenState.Editing(SkillDraft(version = "9"), everyCard)),
            "a new tool" to words(editing, SkillStudioDialogState.EditTool(ToolDefinition(""), isNew = true, index = 0)),
            "a tool" to words(editing, SkillStudioDialogState.EditTool(tool, isNew = false, index = 0)),
            "a parameter" to words(editing, SkillStudioDialogState.EditParameter(ToolParameter(""), SkillStudioDialogState.EditTool(tool, false, 0))),
            "a new variable" to words(editing, SkillStudioDialogState.EditEnvVar(EnvVarRequirement(""), isNew = true)),
            "a variable" to words(editing, SkillStudioDialogState.EditEnvVar(full.environmentVariables[0], isNew = false, index = 0)),
            "a tag" to words(editing, SkillStudioDialogState.AddTag(emptyList())),
            "the preview" to words(SkillStudioScreenState.Preview(full, "23")),
            "its other tab" to words(SkillStudioScreenState.Preview(full, "23", PreviewTab.SECURITY)),
            "the check" to words(SkillStudioScreenState.Checking(full)),
            "a check with no answer" to words(SkillStudioScreenState.CheckFailed(full, ReadFailure.Failed(null))),
            "a safe report" to words(SkillStudioScreenState.SecurityReview(full, "23", report(true))),
            "a safe report with findings" to words(SkillStudioScreenState.SecurityReview(full, "23", report(true, "medium", "low"))),
            "a report that is not" to words(SkillStudioScreenState.SecurityReview(full, "23", report(false, "critical", "high"), listOf("24"))),
            "the import" to words(SkillStudioScreenState.Importing(full)),
            "a skill that was loaded" to words(SkillStudioScreenState.ImportSuccess("25", listOf("26"), autoLoaded = true)),
            "a skill that was not" to words(SkillStudioScreenState.ImportSuccess("25", listOf("26"), autoLoaded = false)),
            "a no" to words(SkillStudioScreenState.ImportNotDone(full, AssistantSaid.Declined(why = null))),
            "no answer" to words(SkillStudioScreenState.ImportNotDone(full, AssistantSaid.Unknown)),
        )
        assertTrue(drawn.values.all { said -> said.any { "ж" in it } }, "a page nobody drew: ${drawn.filterValues { said -> said.none { "ж" in it } }.keys}")
        // The file's name is one in every language.
        val written = drawn.mapValues { (_, said) -> said.filter { latin.containsMatchIn(it.replace("SKILL.md", "")) }.distinct() }.filterValues { it.isNotEmpty() }
        assertEquals(emptyMap(), written, "English written in code")
    }

    @Test
    fun whatADraftNeedsIsNamedByTheBundleAndByItsPlace() {
        val problems = SkillDraft(
            name = "Not A Name", tools = listOf(tool, ToolDefinition("")), environmentVariables = listOf(EnvVarRequirement("OK_1"), EnvVarRequirement("no")),
        ).validate()
        assertEquals(
            listOf(
                DraftProblem("mobile.skill_error_name_format"),
                DraftProblem("mobile.skill_error_desc_required"),
                DraftProblem("mobile.skill_error_instructions_required"),
                DraftProblem("mobile.skill_error_tool_name", mapOf("index" to "2")),
                DraftProblem("mobile.skill_error_tool_desc", mapOf("index" to "2")),
                DraftProblem("mobile.skill_error_env_name", mapOf("index" to "2")),
            ),
            problems,
        )
        assertEquals(emptyList(), full.copy(name = "a-1", tools = listOf(tool), environmentVariables = listOf(EnvVarRequirement("A_1"))).validate())
        assertEquals("Tool 2 needs a name", problems[3].let { FirstRunKit.english.getString(it.textKey, it.params) })
    }

    @Test
    fun theVerdictIsWhatTheScanCameTo() {
        assertEquals("mobile.skill_security_safe", verdictKey(report(true)))
        assertEquals("mobile.skill_security_caution", verdictKey(report(true, "low")))
        assertEquals("mobile.skill_security_danger", verdictKey(report(false, "critical")))
        assertEquals("mobile.skill_security_blocked", verdictKey(report(false, "high")))
        assertEquals("mobile.skill_security_blocked", verdictKey(SecurityReport()), "a report that says nothing cleared nothing")
    }
}
