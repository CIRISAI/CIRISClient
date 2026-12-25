package ai.ciris.mobile.shared.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What a partnership covers, in the AI assistant's own words: `GET /v1/partnership/options` (CSD-054 §7). */
@Serializable
data class PartnershipOptionsDto(
    @SerialName("required_categories") val requiredCategories: List<String> = emptyList(),
    @SerialName("optional_categories") val optionalCategories: List<String> = emptyList(),
    @SerialName("approval_process") val approvalProcess: String? = null,
    val benefits: List<String> = emptyList(),
    val responsibilities: List<String> = emptyList(),
    val revocation: String? = null,
)
