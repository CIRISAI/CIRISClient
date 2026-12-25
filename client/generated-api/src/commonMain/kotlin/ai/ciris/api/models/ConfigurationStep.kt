package ai.ciris.api.models

import kotlinx.serialization.*
import kotlinx.serialization.json.JsonElement

/**
 * A configuration step in the adapter wizard.
 * Updated to include all properties returned by the API.
 */
@Serializable
data class ConfigurationStep(
    val id: String? = null,
    @SerialName("step_id") val stepId: String? = null,
    @SerialName("step_type") val stepType: String? = null,
    val title: String? = null,
    val description: String? = null,
    val required: Boolean? = null,
    val fields: List<ConfigurationFieldDefinition>? = null,
    // A select step takes several options. False also where the adapter says nothing of it
    val multiple: Boolean? = null
)

/**
 * A field definition within a configuration step.
 */
@Serializable
data class ConfigurationFieldDefinition(
    val name: String? = null,
    val label: String? = null,
    // Backend uses "type", but some places may use "field_type"
    val type: String? = null,
    @SerialName("field_type") val fieldType: String? = null,
    // Some adapters write neither, only how it is typed: "text", "password"
    @SerialName("input_type") val inputType: String? = null,
    // The value is a secret, whatever the type says
    val sensitive: Boolean? = null,
    val required: Boolean? = null,
    @SerialName("default_value") val defaultValue: String? = null,
    val default: String? = null,
    @SerialName("help_text") val helpText: String? = null,
    val description: String? = null,
    // Options for select-type fields
    val options: List<ConfigurationFieldOption>? = null,
    // Shown, but not editable
    val readonly: Boolean? = null,
    // Asked only while another field holds a value: {"field": "...", "values": [...]}, or "equals", or "not_equals"
    @SerialName("depends_on") val dependsOn: JsonElement? = null
)

/**
 * An option for a select-type configuration field.
 */
@Serializable
data class ConfigurationFieldOption(
    val value: String? = null,
    val label: String? = null,
    val description: String? = null
)
