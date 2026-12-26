package ai.ciris.mobile.shared.utils

import ai.ciris.mobile.shared.localization.LocalizationHelper

/** What a service of the AI assistant is called for a person. */
object DisplayNames {
    /** The bundle's name by the service's own, without `Service`, `_` and capitals. A name of a product isn't here. */
    private val names = mapOf(
        "memory" to "nav.surface.memory", "localgraphmemory" to "nav.surface.memory",
        "config" to "mobile.adapter_config", "graphconfig" to "mobile.adapter_config",
        "telemetry" to "nav.surface.telemetry", "graphtelemetry" to "nav.surface.telemetry",
        "audit" to "nav.surface.audit", "graphaudit" to "nav.surface.audit",
        "incident" to "mobile.service_incidents", "incidentmanagement" to "mobile.service_incidents",
        "tsdbconsolidation" to "mobile.service_history",
        "consent" to "nav.surface.consent",
        "authentication" to "mobile.settings_authentication",
        "resourcemonitor" to "mobile.service_resources",
        "databasemaintenance" to "mobile.config_category_database",
        "secrets" to "mobile.skill_category_secrets", "secretstool" to "mobile.skill_category_secrets",
        "initialization" to "mobile.service_start", "shutdown" to "mobile.interact_shutdown", "time" to "mobile.service_clock",
        "taskscheduler" to "mobile.screen_task_scheduler",
        "wiseauthority" to "nav.surface.wise_authority",
        "adaptivefilter" to "mobile.service_filter", "visibility" to "mobile.service_visibility",
        "selfobservation" to "mobile.service_self_observation",
        "llm" to "mobile.service_language_model", "runtimecontrol" to "mobile.service_runtime_control",
        "coretool" to "nav.surface.tools", "apitool" to "nav.surface.tools",
    )

    /** `GraphConfigService` and `config_service` are "Configuration". A service nobody named here keeps its own name, spelled apart. */
    fun humanizeServiceName(name: String, text: (String) -> String = LocalizationHelper::getString): String {
        val key = names[name.lowercase().replace("_", "").removeSuffix("service")]
        key?.let(text)?.takeIf { it != key && it.isNotBlank() }?.let { return it }
        return name.removeSuffix("Service").replace("_", " ").replace(Regex("([a-z])([A-Z])")) { "${it.groupValues[1]} ${it.groupValues[2]}" }.trim()
    }
}
