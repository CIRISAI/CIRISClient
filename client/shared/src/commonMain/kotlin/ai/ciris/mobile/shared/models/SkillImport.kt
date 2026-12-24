package ai.ciris.mobile.shared.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/**
 * Data models for OpenClaw skill import and Skill Studio.
 */

// ============================================================================
// Security Models
// ============================================================================

/** A single security finding from skill scanning. */
@Serializable
data class SecurityFinding(
    val severity: String,
    val category: String,
    val title: String,
    val description: String,
    val evidence: String? = null,
    val recommendation: String = ""
)

/** Security scan report for a skill. */
@Serializable
data class SecurityReport(
    @SerialName("total_findings") val totalFindings: Int = 0,
    @SerialName("critical_count") val criticalCount: Int = 0,
    @SerialName("high_count") val highCount: Int = 0,
    @SerialName("medium_count") val mediumCount: Int = 0,
    @SerialName("low_count") val lowCount: Int = 0,
    // Fails CLOSED: a verdict nobody gave is not a pass (CSD-015; the agent's
    // SecurityReportResponse defaults it False since CIRISAgent#1203).
    @SerialName("safe_to_import") val safeToImport: Boolean = false,
    val summary: String = "",
    val findings: List<SecurityFinding> = emptyList()
)

// ============================================================================
// Import/Preview Models
// ============================================================================

/** Preview data returned before committing an import. */
@Serializable
data class SkillPreviewData(
    val name: String,
    val description: String,
    val version: String,
    @SerialName("module_name") val moduleName: String,
    val tools: List<String> = emptyList(),
    @SerialName("required_env_vars") val requiredEnvVars: List<String> = emptyList(),
    @SerialName("required_binaries") val requiredBinaries: List<String> = emptyList(),
    @SerialName("has_supporting_files") val hasSupportingFiles: Boolean = false,
    @SerialName("source_url") val sourceUrl: String? = null,
    @SerialName("instructions_preview") val instructionsPreview: String = "",
    val security: SecurityReport? = null
)

/**
 * Whether the paste door may offer Import: only a scan that ran AND cleared the
 * skill. No report is not a clear report. The agent enforces the same rule at
 * `POST /import-skill` (400 on an unsafe scan); this keeps the button honest
 * rather than letting the person discover it as an error.
 */
fun SkillPreviewData.importAllowed(): Boolean = security?.safeToImport == true

/** Result of importing a skill. */
@Serializable
data class SkillImportResult(
    val success: Boolean,
    @SerialName("module_name") val moduleName: String = "",
    @SerialName("adapter_path") val adapterPath: String = "",
    @SerialName("tools_created") val toolsCreated: List<String> = emptyList(),
    val message: String = "",
    @SerialName("auto_loaded") val autoLoaded: Boolean = false,
    val preview: SkillPreviewData? = null
)

/** Info about a previously imported skill. */
@Serializable
data class ImportedSkillData(
    @SerialName("module_name") val moduleName: String,
    @SerialName("original_skill_name") val originalSkillName: String,
    val version: String,
    val description: String,
    @SerialName("adapter_path") val adapterPath: String,
    @SerialName("source_url") val sourceUrl: String? = null
)

/** Result of validating a skill (without importing). */
@Serializable
data class SkillValidateResult(
    val valid: Boolean,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val security: SecurityReport,
    val preview: SkillPreviewData? = null
)

// ============================================================================
// Skill Studio Draft Models (local editing)
// ============================================================================

/** Category for skills. [textKey] is its name in the bundle. */
enum class SkillCategory(val value: String, val textKey: String) {
    GENERAL("general", "mobile.skill_category_general"),
    COMMUNICATION("communication", "mobile.skill_category_communication"),
    MEMORY("memory", "nav.surface.memory"),
    SYSTEM("system", "nav.surface.system"),
    SECRETS("secrets", "mobile.skill_category_secrets"),
    AUTOMATION("automation", "mobile.skill_category_automation"),
    DATA("data", "nav.surface.data"),
    DEVELOPMENT("development", "mobile.skill_category_development")
}

/** Parameter type for tool parameters. [textKey] is its name in the bundle. */
enum class ParameterType(val value: String, val textKey: String) {
    STRING("string", "mobile.skill_type_text"),
    NUMBER("number", "mobile.skill_type_number"),
    INTEGER("integer", "mobile.skill_type_integer"),
    BOOLEAN("boolean", "mobile.skill_type_boolean"),
    ARRAY("array", "mobile.skill_type_array"),
    OBJECT("object", "mobile.skill_type_object")
}

/** Something a draft still needs before its preview: a sentence of the bundle, and what it is filled with. */
data class DraftProblem(val textKey: String, val params: Map<String, String> = emptyMap())

/** A tool parameter definition. */
data class ToolParameter(
    val name: String,
    val type: ParameterType = ParameterType.STRING,
    val description: String = "",
    val required: Boolean = true,
    val default: String? = null
)

/** A tool definition within a skill. */
data class ToolDefinition(
    val name: String,
    val description: String = "",
    val parameters: List<ToolParameter> = emptyList(),
    val whenToUse: String = "",
    val examples: List<String> = emptyList(),
    val cost: Int = 0
)

/** An environment variable requirement. */
data class EnvVarRequirement(
    val name: String,
    val description: String = "",
    val required: Boolean = true,
    val defaultValue: String? = null
)

/**
 * A draft skill being edited in Skill Studio.
 *
 * This is the local representation of an OpenClaw SKILL.md file
 * that can be edited visually before generating the markdown.
 */
data class SkillDraft(
    // Metadata
    val name: String = "",
    val description: String = "",
    val version: String = "1.0.0",
    val author: String = "",
    val homepage: String = "",
    val license: String = "MIT",
    val tags: List<String> = emptyList(),
    val category: SkillCategory = SkillCategory.GENERAL,

    // Requirements
    val environmentVariables: List<EnvVarRequirement> = emptyList(),
    val requiredBinaries: List<String> = emptyList(),

    // Tools
    val tools: List<ToolDefinition> = emptyList(),

    // Instructions (Markdown body)
    val instructions: String = "",

    // State
    val isDirty: Boolean = false,
    val lastSaved: Long? = null,
    val sourceUrl: String? = null,
    val localId: String? = null
) {
    /**
     * Generate SKILL.md content from this draft. Its head is YAML, where a colon, a `#`, a line break or a bare number in
     * what a person typed means something else, so every value is written as a string in quotes ([quoted]).
     */
    fun toSkillMd(): String = buildString {
        appendLine("---")
        appendLine("name: ${quoted(name)}")
        if (description.isNotBlank()) appendLine("description: ${quoted(description)}")
        appendLine("version: ${quoted(version)}")
        if (author.isNotBlank()) appendLine("author: ${quoted(author)}")
        if (homepage.isNotBlank()) appendLine("homepage: ${quoted(homepage)}")
        if (license.isNotBlank()) appendLine("license: ${quoted(license)}")
        appendLine("category: ${category.value}")
        if (tags.isNotEmpty()) {
            appendLine("tags: [${tags.joinToString(", ") { quoted(it) }}]")
        }

        // OpenClaw metadata block
        if (environmentVariables.isNotEmpty() || requiredBinaries.isNotEmpty()) {
            appendLine("metadata:")
            appendLine("  openclaw:")
            if (environmentVariables.isNotEmpty() || requiredBinaries.isNotEmpty()) {
                appendLine("    requires:")
                if (environmentVariables.isNotEmpty()) {
                    appendLine("      env: [${environmentVariables.joinToString(", ") { quoted(it.name) }}]")
                }
                if (requiredBinaries.isNotEmpty()) {
                    appendLine("      bins: [${requiredBinaries.joinToString(", ") { quoted(it) }}]")
                }
            }
        }
        appendLine("---")
        appendLine()

        // Instructions body
        append(instructions)

        // Auto-generate tool documentation if not in instructions
        if (tools.isNotEmpty() && !instructions.contains("## Tools")) {
            appendLine()
            appendLine()
            appendLine("## Tools")
            appendLine()
            for (tool in tools) {
                appendLine("### ${tool.name}")
                appendLine(tool.description)
                if (tool.whenToUse.isNotBlank()) {
                    appendLine()
                    appendLine("**When to use:** ${tool.whenToUse}")
                }
                if (tool.parameters.isNotEmpty()) {
                    appendLine()
                    appendLine("**Parameters:**")
                    for (param in tool.parameters) {
                        val reqMark = if (param.required) " *required*" else ""
                        val defVal = param.default?.let { " (default: $it)" } ?: ""
                        appendLine("- `${param.name}` (${param.type.value})$reqMark$defVal: ${param.description}")
                    }
                }
                appendLine()
            }
        }
    }

    /** A string as JSON writes it, which YAML reads as it stands. */
    private fun quoted(value: String): String = JsonPrimitive(value).toString()

    /**
     * What the draft still needs before it can be previewed.
     */
    fun validate(): List<DraftProblem> = buildList {
        fun numbered(textKey: String, index: Int) = add(DraftProblem(textKey, mapOf("index" to (index + 1).toString())))

        if (name.isBlank()) add(DraftProblem("mobile.skill_error_name_required"))
        else if (!name.matches(Regex("^[a-z0-9-]+$"))) add(DraftProblem("mobile.skill_error_name_format"))
        if (description.isBlank()) add(DraftProblem("mobile.skill_error_desc_required"))
        if (instructions.isBlank()) add(DraftProblem("mobile.skill_error_instructions_required"))

        for ((index, tool) in tools.withIndex()) {
            if (tool.name.isBlank()) numbered("mobile.skill_error_tool_name", index)
            if (tool.description.isBlank()) numbered("mobile.skill_error_tool_desc", index)
        }

        for ((index, env) in environmentVariables.withIndex()) {
            if (!env.name.matches(Regex("^[A-Z][A-Z0-9_]*$"))) numbered("mobile.skill_error_env_name", index)
        }
    }
}
