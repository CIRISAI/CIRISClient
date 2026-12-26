package ai.ciris.mobile.shared.models

import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull

/**
 * Data classes for the adapter configuration wizard flow.
 */

/**
 * Available module/adapter types.
 */
data class ModuleTypesData(
    val coreModules: List<ModuleTypeData>,
    val adapters: List<ModuleTypeData>,
    val totalCore: Int,
    val totalAdapters: Int
)

/**
 * Information about a single module type.
 */
data class ModuleTypeData(
    val moduleId: String,
    val name: String,
    val version: String,
    val description: String?,
    val moduleSource: String,
    val serviceTypes: List<String>,
    val capabilities: List<String>,
    val platformAvailable: Boolean
)

/**
 * Configuration wizard session state.
 */
data class ConfigSessionData(
    val sessionId: String,
    val adapterType: String,
    val status: String,
    val currentStepIndex: Int,
    val totalSteps: Int,
    val currentStep: ConfigStepData?,
    val collectedConfig: Map<String, String> = emptyMap()
)

/**
 * A single step in the configuration wizard.
 */
data class ConfigStepData(
    val stepId: String,
    val stepType: String,
    val title: String,
    val description: String?,
    val required: Boolean,
    val fields: List<ConfigFieldData>,
    /** The adapter says that a select step takes several options. False also where it says nothing of it. */
    val multiple: Boolean = false
)

/**
 * Does a select step take one option? The AI assistant sends `multiple: false` also where an adapter left it out, and several
 * of those steps mean several options (Home Assistant's features). One is meant where the step also names the one field the
 * choice goes into, as SQL's database does; anywhere else nothing says it, and several can be ticked (CSD-020).
 */
val ConfigStepData.takesOne: Boolean get() = !multiple && fields.size == 1

/**
 * An option for a select-type field.
 */
data class ConfigFieldOption(
    val value: String,
    val label: String,
    val description: String? = null
)

/**
 * A field within a configuration step.
 */
data class ConfigFieldData(
    val name: String,
    val label: String,
    val fieldType: String,
    val required: Boolean,
    val defaultValue: String?,
    val helpText: String?,
    val options: List<ConfigFieldOption> = emptyList(),
    /** The adapter says that its value is a secret, whatever its type. */
    val sensitive: Boolean = false,
    /** Shown, and not the person's to change: the adapter fills it in. */
    val readOnly: Boolean = false,
    /** It is asked only while another field holds a value of these. Null: always. */
    val askedWhile: FieldCondition? = null
)

/** Another field, [field], holds one of [values]; or, with [except], none of them. */
data class FieldCondition(val field: String, val values: List<String>, val except: Boolean = false)

/**
 * What a field's `depends_on` says, in the three forms the AI assistant has for a condition: `{"field": "transport_type",
 * "values": ["sse", "http"]}`, or `equals`, or `not_equals`. Null where it says nothing, or nothing this app can judge.
 */
fun fieldCondition(dependsOn: JsonElement?): FieldCondition? {
    val said = dependsOn as? JsonObject ?: return null
    val field = (said["field"] as? JsonPrimitive)?.contentOrNull ?: return null
    fun text(value: JsonElement) = (value as? JsonPrimitive)?.content ?: value.toString()
    said["equals"]?.let { return FieldCondition(field, listOf(text(it))) }
    said["not_equals"]?.let { return FieldCondition(field, listOf(text(it)), except = true) }
    return (said["values"] as? JsonArray)?.let { FieldCondition(field, it.map(::text)) }
}

/**
 * The names adapters give a secret: `password`, `db_password`, `api_key`, `api_keys`, `bot_token`, `client_secret`,
 * `credentials`, `pin`; and what a sign-in leaves in the configuration: `device_code`, `user_code`, `device_auth_result`.
 */
private val SECRET_NAME = Regex(
    "token|secret|passw|passphrase|passcode|pwd|credential|apikey|device_code|user_code|auth_result|verifier|(^|_)(keys?|pin|pass)$",
    RegexOption.IGNORE_CASE,
)

/** The types whose value is on the screen anyway: a switch, a choice, a number. */
private val NEVER_SECRET = setOf("boolean", "select", "integer", "number")

/** Is what is typed here a secret? Then it is typed into and never read back, on the screen, on a tag or in the summary. */
val ConfigFieldData.isSecret: Boolean
    get() = sensitive || fieldType == "password" || (fieldType !in NEVER_SECRET && SECRET_NAME.containsMatchIn(name))

/** What the field shows: what the person typed or chose, else what the adapter fills in. A switch shows on or off. */
fun ConfigFieldData.shown(typed: Map<String, String>): String {
    val value = typed[name]?.takeUnless { readOnly } ?: defaultValue ?: ""
    return if (fieldType == "boolean") value.equals("true", ignoreCase = true).toString() else value
}

/**
 * The fields a form asks: one that depends on another is left out while that one holds something else, as it is filled in
 * here, or as an earlier step [collected] it. Where neither says what it holds, the field is asked.
 */
fun ConfigStepData.asked(typed: Map<String, String>, collected: Map<String, String> = emptyMap()): List<ConfigFieldData> =
    fields.filter { field ->
        val on = field.askedWhile ?: return@filter true
        val holds = fields.find { it.name == on.field }?.shown(typed) ?: collected[on.field] ?: return@filter true
        (holds in on.values) != on.except
    }

/**
 * Can the form be sent? Every field marked as required is filled, a switch among them on, and a required step says something.
 * A field that is not asked is not missing, nor is one the person can't fill.
 */
fun formReady(step: ConfigStepData, typed: Map<String, String>, collected: Map<String, String> = emptyMap()): Boolean {
    val asked = step.asked(typed, collected)
    val filled = asked.filter { field ->
        val value = field.shown(typed)
        if (field.fieldType == "boolean") value == "true" else value.isNotBlank()
    }
    return asked.all { !it.required || it.readOnly || it in filled } && (!step.required || asked.all { it.readOnly } || filled.isNotEmpty())
}

/**
 * An input step's answer: what the form shows, with the values the person left as they were. A blank field is left out, and
 * so is one that is not asked.
 * A switch goes as true or false and a number as a number. As text, "false" would count as given: the AI assistant would
 * read a consent that is switched off as consent.
 */
fun formValues(step: ConfigStepData, typed: Map<String, String>, collected: Map<String, String> = emptyMap()): JsonObject = buildJsonObject {
    for (field in step.asked(typed, collected)) {
        val value = field.shown(typed)
        when {
            field.fieldType == "boolean" -> put(field.name, JsonPrimitive(value == "true"))
            value.isBlank() -> Unit
            field.fieldType == "integer" || field.fieldType == "number" -> {
                val number: Number? = value.trim().let { it.toLongOrNull() ?: it.toDoubleOrNull()?.takeIf(Double::isFinite) }
                put(field.name, if (number != null) JsonPrimitive(number) else JsonPrimitive(value))
            }
            else -> put(field.name, JsonPrimitive(value))
        }
    }
}

/** A select step's answer: the options ticked, in the order they are offered. An optional step without one is skipped. */
fun selectionOf(options: List<SelectOptionData>, ticked: Set<String>, required: Boolean): String =
    options.filter { it.id in ticked }.joinToString(",") { it.id }.ifEmpty { if (required) "" else "skip" }

/** [text] with every secret of [config] masked, also as an address writes it: an adapter's own error can repeat what was typed. */
fun withoutSecrets(text: String, config: Map<String, String>, secretFields: Set<String>): String =
    config.filter { (name, value) -> value.isNotBlank() && (name in secretFields || SECRET_NAME.containsMatchIn(name)) }
        .values.flatMap { listOf(it, it.encodeURLParameter()) }.sortedByDescending { it.length }
        .fold(text) { masked, secret -> masked.replace(secret, "****") }

/**
 * What the last step says will be applied, name by name, with every secret masked: what the person typed in a password field
 * ([passwordFields], the names of those fields in the steps before), and whatever its name calls a key or a password.
 */
fun collectedSummary(config: Map<String, String>, passwordFields: Set<String>): List<Pair<String, String>> =
    config.entries.map { (name, value) ->
        name to if (name in passwordFields || SECRET_NAME.containsMatchIn(name)) "****" else value.take(200)
    }

/**
 * A discovered item from a discovery step (e.g., Home Assistant instance).
 */
data class DiscoveredItemData(
    val id: String,
    val label: String,
    val value: String,
    val metadata: Map<String, String> = emptyMap()
)

/**
 * An option returned by a select step (e.g., feature toggles).
 */
data class SelectOptionData(
    val id: String,
    val label: String,
    val description: String?,
    val defaultEnabled: Boolean = false
)

/**
 * Result of executing a configuration step.
 */
data class ConfigStepResultData(
    val success: Boolean,
    val message: String?,
    val nextStepIndex: Int?,
    val isComplete: Boolean,
    val nextStep: ConfigStepData?,
    val discoveredItems: List<DiscoveredItemData> = emptyList(),
    val oauthUrl: String? = null,
    val awaitingCallback: Boolean = false,
    val selectOptions: List<SelectOptionData> = emptyList(),
    /** A device sign-in: where the code is typed, the code, how often to ask and how long the code lives, in seconds. */
    val verificationUri: String? = null,
    val userCode: String? = null,
    val intervalSeconds: Int? = null,
    val expiresInSeconds: Int? = null
)

/**
 * Result of completing adapter configuration.
 */
data class ConfigCompleteData(
    val success: Boolean,
    val adapterId: String?,
    val message: String?,
    val persisted: Boolean
)

/**
 * Information about an adapter that supports interactive configuration.
 */
data class ConfigurableAdapterData(
    val adapterType: String,
    val name: String,
    val description: String,
    val workflowType: String,
    val stepCount: Int,
    val requiresOauth: Boolean
)

/**
 * Response containing list of configurable adapters.
 */
data class ConfigurableAdaptersData(
    val adapters: List<ConfigurableAdapterData>,
    val totalCount: Int
)

/**
 * Information about an adapter that can be loaded (with or without configuration).
 */
data class LoadableAdapterData(
    val adapterType: String,
    val name: String,
    val description: String,
    val requiresConfiguration: Boolean,
    val workflowType: String?,
    val stepCount: Int,
    val requiresOauth: Boolean,
    val serviceTypes: List<String>,
    val platformAvailable: Boolean,
    // CLI dependency info
    val externalDependencies: List<String> = emptyList(),
    val dependenciesAvailable: Boolean = true,
    val missingDependencies: List<String> = emptyList(),
    // Loaded instance tracking
    val loadedInstances: Int = 0
)

/**
 * Response containing all loadable adapters.
 */
data class LoadableAdaptersData(
    val adapters: List<LoadableAdapterData>,
    val totalCount: Int,
    val configurableCount: Int,
    val directLoadCount: Int
)
