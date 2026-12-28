package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.Choice
import ai.ciris.mobile.shared.ui.primitives.ChoiceOption
import ai.ciris.mobile.shared.ui.primitives.ChoiceYesNo
import ai.ciris.mobile.shared.ui.primitives.ErrorLine
import ai.ciris.mobile.shared.ui.primitives.Field
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.ReadStatus
import ai.ciris.mobile.shared.viewmodels.SetupUiState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The custody choices' keys as the Choice carries them (a tag key is lower snake case); null = the node's ladder. */
private val BACKENDS = listOf("default" to null, "pkcs11" to "pkcs11", "platform_sealed" to "platform-sealed", "software" to "software")

/**
 * The hardware controls: here and only here, and only when "Use a hardware key or load an existing identity
 * from storage" was ticked on Secure. Each is optional; left alone, the node chooses as it would.
 * Looking in a folder is a read; the identity in it is loaded only at Apply.
 */
@Composable
internal fun HardwareControls(s: SetupUiState, env: SetupEnv) {
    val vm = env.vm
    val h = s.changes.hardware
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(localizedString("mobile.setup_hw_title"), style = CirisTheme.type.title, color = CirisTheme.tokens.ink)
            StepNote(localizedString("mobile.setup_hw_lead"))
        }
        Choice(
            tag = SetupTags.BACKEND,
            question = localizedString("mobile.setup_hw_backend"),
            options = listOf(
                ChoiceOption("default", localizedString("mobile.setup_hw_backend_default"), recommended = true, cost = localizedString("mobile.setup_hw_backend_default_cost")),
                ChoiceOption("pkcs11", localizedString("mobile.setup_hw_backend_key"), cost = localizedString("mobile.setup_hw_backend_key_cost")),
                ChoiceOption("platform_sealed", localizedString("mobile.setup_hw_backend_chip"), cost = localizedString("mobile.setup_hw_backend_chip_cost")),
                ChoiceOption("software", localizedString("mobile.setup_hw_backend_software"), cost = localizedString("mobile.setup_hw_backend_software_cost")),
            ),
            selected = BACKENDS.firstOrNull { it.second == h.backend }?.first ?: "default",
            onSelect = { k ->
                val backend = BACKENDS.firstOrNull { it.first == k }?.second
                vm.edit { it.copy(hardware = it.hardware.copy(backend = backend)) }
            },
        )
        ChoiceYesNo(
            tag = SetupTags.SECOND_FACTOR,
            question = localizedString("mobile.setup_hw_second_factor"),
            value = h.secondFactor,
            onChange = { v -> vm.edit { it.copy(hardware = it.hardware.copy(secondFactor = v)) } },
            detail = localizedString("mobile.setup_hw_second_factor_detail"),
        )
        Field(
            tag = SetupTags.LINK_KEY,
            label = localizedString("mobile.setup_hw_link"),
            value = h.linkExistingKey,
            onValueChange = { v -> vm.edit { it.copy(hardware = it.hardware.copy(linkExistingKey = v)) } },
            hint = localizedString("mobile.setup_hw_link_hint"),
            optional = true,
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Field(
                tag = SetupTags.IMPORT_DIR,
                label = localizedString("mobile.setup_hw_import"),
                value = h.importDir.orEmpty(),
                onValueChange = { v ->
                    vm.edit { it.copy(hardware = it.hardware.copy(importDir = v.ifBlank { null })) }
                    vm.clearKeysetInspection()
                },
                hint = localizedString("mobile.setup_hw_import_hint"),
                optional = true,
            )
            val dir = h.importDir
            if (!dir.isNullOrBlank()) {
                SecondaryLink(localizedString("mobile.setup_hw_inspect"), SetupTags.INSPECT, enabled = s.reads.keysetRead != ReadStatus.LOADING) {
                    vm.inspectKeysetDir(dir)
                }
            }
            KeysetLine(s)
        }
    }
}

@Composable
private fun KeysetLine(s: SetupUiState) {
    val r = s.reads
    when (r.keysetRead) {
        ReadStatus.IDLE -> Unit
        ReadStatus.LOADING -> StepNote(localizedString("mobile.setup_hw_inspecting"))
        ReadStatus.FAILED -> ErrorLine(localizedString("mobile.setup_hw_inspect_failed"), tag = SetupTags.KEYSET)
        ReadStatus.OK -> {
            val k = r.keyset ?: return
            val line = if (k.importable) {
                localizedString("mobile.setup_hw_inspect_ok", mapOf("name" to (k.alias ?: k.dir)))
            } else {
                localizedString("mobile.setup_hw_inspect_not_importable")
            }
            if (k.importable) StepNote(line, Modifier.testable(SetupTags.KEYSET, line)) else ErrorLine(line, tag = SetupTags.KEYSET)
        }
    }
}
