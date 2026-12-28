package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.probeCellVizCapability
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.OffReason
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.ui.screens.graph.CellDrawn
import ai.ciris.mobile.shared.ui.screens.graph.CellVizConfig
import ai.ciris.mobile.shared.ui.screens.graph.CellVizConfigStore
import ai.ciris.mobile.shared.ui.theme.CIRISColors
import ai.ciris.mobile.shared.viewmodels.SettingsViewModel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * Visualization Settings screen — step 11 of FSD/CELL_VIZ_REDESIGN.md.
 *
 * Exposes every tunable on [CellVizConfig] as a user-editable slider
 * (float) or stepper (int). Every control's min/max mirrors the
 * `coerceIn(...)` bound on the matching field in
 * [CellVizConfig.sanitized] — the sliders and the renderer share a
 * single source of truth for what's in range, and a malformed preference
 * file can never ship invalid state.
 *
 * All edits persist through [SettingsViewModel.updateCellVizConfig] to
 * secure storage under `viz_config_*` keys and are reloaded at app start.
 * "Reset to defaults" wipes those keys and restores [CellVizConfig] built-in
 * values; what was set is kept nowhere, so it asks first.
 *
 * Visual language mirrors [SettingsScreen] — `Card(surfaceVariant)`
 * sections with titleMedium headers in the brand primary colour, slider
 * accents tinted SignetTeal / AccentCyan from [CIRISColors].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VizSettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** This device can draw the cell: the probe the chat with the AI assistant asks too. */
    cellCapable: Boolean = remember { probeCellVizCapability().isCapable },
) {
    val config by viewModel.cellVizConfig.collectAsState()
    val notKept by viewModel.cellVizNotKept.collectAsState()
    val liveBackground by viewModel.liveBackgroundEnabled.collectAsState()
    val classicChosen by viewModel.forceClassicViz.collectAsState()
    var askingReset by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.viz_settings_title")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation
                    // there to avoid the prior "back arrow + signet stacked"
                    // bug. Wider viewports (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testableClickable("btn_back") { onBack() },
                        ) {
                            Icon(
                                imageVector = CIRISIcons.arrowBack,
                                contentDescription = localizedString("mobile.common_back"),
                            )
                        }
                    } else {
                        // Reserve the global signet/back overlay's footprint so the
                        // TopAppBar title doesn't slide underneath it on compact.
                        Spacer(Modifier.width(56.dp))
                    }
                },
            )
        },
    ) { paddingValues ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .testable("viz_settings_list")
                .testableVerticalScroll()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            HeaderBlurb()
            NoEffectLine(CellDrawn.of(cellCapable, liveBackground, classicChosen))
            DeviceOnlyLine()
            if (notKept > 0) NotKeptLine(notKept)

            // ----- Rotation & rhythm ----------------------------------
            SectionCard(title = localizedString("mobile.viz_settings_group_rotation")) {
                FloatSliderRow(
                    tag = "viz_settings_rotationDegPerSec",
                    label = localizedString("mobile.viz_settings_rotation_speed"),
                    value = config.rotationDegPerSec,
                    min = 0f,
                    max = 45f,
                    unit = "mobile.viz_settings_unit_degrees_per_second",
                    decimals = 1,
                ) { viewModel.updateCellVizConfig(config.copy(rotationDegPerSec = it)) }

                FloatSliderRow(
                    tag = "viz_settings_breathePeriodSec",
                    label = localizedString("mobile.viz_settings_breathing_period"),
                    value = config.breathePeriodSec,
                    min = 2f,
                    max = 30f,
                    unit = "mobile.viz_settings_unit_seconds",
                    decimals = 1,
                ) { viewModel.updateCellVizConfig(config.copy(breathePeriodSec = it)) }

                FloatSliderRow(
                    tag = "viz_settings_breatheScaleAmp",
                    label = localizedString("mobile.viz_settings_breathing_amplitude"),
                    value = config.breatheScaleAmp,
                    min = 0f,
                    max = 0.06f,
                    unit = null,
                    decimals = 3,
                ) { viewModel.updateCellVizConfig(config.copy(breatheScaleAmp = it)) }
            }

            // ----- Membrane & openings --------------------------------
            SectionCard(title = localizedString("mobile.viz_settings_group_membrane")) {
                FloatSliderRow(
                    tag = "viz_settings_membraneRadiusFraction",
                    label = localizedString("mobile.viz_settings_membrane_radius"),
                    value = config.membraneRadiusFraction,
                    min = 0.15f,
                    max = 0.48f,
                    unit = null,
                    decimals = 2,
                ) { viewModel.updateCellVizConfig(config.copy(membraneRadiusFraction = it)) }

                IntStepperRow(
                    tag = "viz_settings_minOpenings",
                    label = localizedString("mobile.viz_settings_min_openings"),
                    value = config.minOpenings,
                    min = 0,
                    max = 8,
                ) { viewModel.updateCellVizConfig(config.copy(minOpenings = it)) }

                IntStepperRow(
                    tag = "viz_settings_maxOpenings",
                    label = localizedString("mobile.viz_settings_max_openings"),
                    value = config.maxOpenings,
                    min = config.minOpenings,
                    max = 8,
                ) { viewModel.updateCellVizConfig(config.copy(maxOpenings = it)) }

                FloatSliderRow(
                    tag = "viz_settings_openingGrowSec",
                    label = localizedString("mobile.viz_settings_opening_grow_time"),
                    value = config.openingGrowSec,
                    min = 0.1f,
                    max = 5f,
                    unit = "mobile.viz_settings_unit_seconds",
                    decimals = 2,
                ) { viewModel.updateCellVizConfig(config.copy(openingGrowSec = it)) }

                FloatSliderRow(
                    tag = "viz_settings_openingShrinkSec",
                    label = localizedString("mobile.viz_settings_opening_shrink_time"),
                    value = config.openingShrinkSec,
                    min = 0.1f,
                    max = 5f,
                    unit = "mobile.viz_settings_unit_seconds",
                    decimals = 2,
                ) { viewModel.updateCellVizConfig(config.copy(openingShrinkSec = it)) }

                FloatSliderRow(
                    tag = "viz_settings_openingStableMinSec",
                    label = localizedString("mobile.viz_settings_opening_stable_min"),
                    value = config.openingStableMinSec,
                    min = 0.2f,
                    max = 20f,
                    unit = "mobile.viz_settings_unit_seconds",
                    decimals = 2,
                ) { viewModel.updateCellVizConfig(config.copy(openingStableMinSec = it)) }

                FloatSliderRow(
                    tag = "viz_settings_openingStableMaxSec",
                    label = localizedString("mobile.viz_settings_opening_stable_max"),
                    value = config.openingStableMaxSec,
                    min = config.openingStableMinSec,
                    max = 30f,
                    unit = "mobile.viz_settings_unit_seconds",
                    decimals = 2,
                ) { viewModel.updateCellVizConfig(config.copy(openingStableMaxSec = it)) }

                FloatSliderRow(
                    tag = "viz_settings_openingMinWidthDeg",
                    label = localizedString("mobile.viz_settings_opening_min_width"),
                    value = config.openingMinWidthDeg,
                    min = 1f,
                    max = 45f,
                    unit = "mobile.viz_settings_unit_degrees",
                    decimals = 1,
                ) { viewModel.updateCellVizConfig(config.copy(openingMinWidthDeg = it)) }

                FloatSliderRow(
                    tag = "viz_settings_openingMaxWidthDeg",
                    label = localizedString("mobile.viz_settings_opening_max_width"),
                    value = config.openingMaxWidthDeg,
                    min = config.openingMinWidthDeg,
                    max = 45f,
                    unit = "mobile.viz_settings_unit_degrees",
                    decimals = 1,
                ) { viewModel.updateCellVizConfig(config.copy(openingMaxWidthDeg = it)) }

                FloatSliderRow(
                    tag = "viz_settings_openingDriftMaxDegPerSec",
                    label = localizedString("mobile.viz_settings_opening_drift_speed"),
                    value = config.openingDriftMaxDegPerSec,
                    min = 0f,
                    max = 10f,
                    unit = "mobile.viz_settings_unit_degrees_per_second",
                    decimals = 2,
                ) { viewModel.updateCellVizConfig(config.copy(openingDriftMaxDegPerSec = it)) }
            }

            // ----- Adapter ports --------------------------------------
            SectionCard(title = localizedString("mobile.viz_settings_group_ports")) {
                FloatSliderRow(
                    tag = "viz_settings_portRadiusPx",
                    label = localizedString("mobile.viz_settings_port_radius"),
                    value = config.portRadiusPx,
                    min = 6f,
                    max = 30f,
                    unit = "mobile.viz_settings_unit_pixels",
                    decimals = 1,
                ) { viewModel.updateCellVizConfig(config.copy(portRadiusPx = it)) }

                FloatSliderRow(
                    tag = "viz_settings_portSegmentMarginDeg",
                    label = localizedString("mobile.viz_settings_port_margin"),
                    value = config.portSegmentMarginDeg,
                    min = 0f,
                    max = 20f,
                    unit = "mobile.viz_settings_unit_degrees",
                    decimals = 1,
                ) { viewModel.updateCellVizConfig(config.copy(portSegmentMarginDeg = it)) }

                FloatSliderRow(
                    tag = "viz_settings_portInactiveAlpha",
                    label = localizedString("mobile.viz_settings_port_inactive_alpha"),
                    value = config.portInactiveAlpha,
                    min = 0.1f,
                    max = 1f,
                    unit = null,
                    decimals = 2,
                ) { viewModel.updateCellVizConfig(config.copy(portInactiveAlpha = it)) }
            }

            // ----- Memory & performance -------------------------------
            SectionCard(title = localizedString("mobile.viz_settings_group_memory")) {
                IntStepperRow(
                    tag = "viz_settings_maxMemoryMotes",
                    label = localizedString("mobile.viz_settings_max_motes"),
                    value = config.maxMemoryMotes,
                    min = 0,
                    max = 500,
                    step = 10,
                ) { viewModel.updateCellVizConfig(config.copy(maxMemoryMotes = it)) }

                FloatSliderRow(
                    tag = "viz_settings_moteRadiusPx",
                    label = localizedString("mobile.viz_settings_mote_radius"),
                    value = config.moteRadiusPx,
                    min = 0.5f,
                    max = 12f,
                    unit = "mobile.viz_settings_unit_pixels",
                    decimals = 1,
                ) { viewModel.updateCellVizConfig(config.copy(moteRadiusPx = it)) }

                FloatSliderRow(
                    tag = "viz_settings_moteDriftAmpPx",
                    label = localizedString("mobile.viz_settings_mote_drift_amplitude"),
                    value = config.moteDriftAmpPx,
                    min = 0f,
                    max = 20f,
                    unit = "mobile.viz_settings_unit_pixels",
                    decimals = 1,
                ) { viewModel.updateCellVizConfig(config.copy(moteDriftAmpPx = it)) }

                FloatSliderRow(
                    tag = "viz_settings_moteDriftPeriodSec",
                    label = localizedString("mobile.viz_settings_mote_drift_period"),
                    value = config.moteDriftPeriodSec,
                    min = 2f,
                    max = 60f,
                    unit = "mobile.viz_settings_unit_seconds",
                    decimals = 1,
                ) { viewModel.updateCellVizConfig(config.copy(moteDriftPeriodSec = it)) }

                LongStepperRow(
                    tag = "viz_settings_moteBirthMs",
                    label = localizedString("mobile.viz_settings_mote_birth_time"),
                    value = config.moteBirthMs,
                    min = 0L,
                    max = 6000L,
                    step = 100L,
                    unit = "mobile.viz_settings_unit_milliseconds",
                ) { viewModel.updateCellVizConfig(config.copy(moteBirthMs = it)) }

                IntStepperRow(
                    tag = "viz_settings_memoryLoadWindowHours",
                    label = localizedString("mobile.viz_settings_memory_window"),
                    value = config.memoryLoadWindowHours,
                    min = 1,
                    max = 168,
                    unit = "mobile.viz_settings_unit_hours",
                ) { viewModel.updateCellVizConfig(config.copy(memoryLoadWindowHours = it)) }
            }

            // ----- Nucleus --------------------------------------------
            SectionCard(title = localizedString("mobile.viz_settings_group_nucleus")) {
                FloatSliderRow(
                    tag = "viz_settings_nucleusRadiusFraction",
                    label = localizedString("mobile.viz_settings_nucleus_radius"),
                    value = config.nucleusRadiusFraction,
                    min = 0.10f,
                    max = 0.60f,
                    unit = null,
                    decimals = 2,
                ) { viewModel.updateCellVizConfig(config.copy(nucleusRadiusFraction = it)) }
            }

            // ----- Reset ----------------------------------------------
            Button(
                onClick = { askingReset = true },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CIRISColors.SignetTeal,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testableWithHandler("viz_settings_reset") { askingReset = true },
            ) {
                Icon(
                    imageVector = CIRISIcons.refresh,
                    contentDescription = null,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(localizedString("mobile.viz_settings_reset"))
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
    if (askingReset) {
        ResetSheet(
            onConfirm = { askingReset = false; viewModel.resetCellVizConfig() },
            onDismiss = { askingReset = false },
        )
    }
}

/** Every value of the page goes back to its default, and what was set is kept nowhere: no way back, so it is asked first. */
@Composable
private fun ResetSheet(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmSheet(
        title = localizedString("mobile.viz_settings_reset_title"),
        facts = listOf(
            ConfirmFact(localizedString("mobile.identity_release_fact_effect"), localizedString("mobile.viz_settings_reset_changes")),
            ConfirmFact(localizedString("mobile.viz_settings_reset_lost_label"), localizedString("mobile.viz_settings_reset_lost")),
            ConfirmFact(localizedString("nav.stop.fact_keeps_label"), localizedString("mobile.viz_settings_reset_stays")),
        ),
        confirmLabel = localizedString("mobile.viz_settings_reset"),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        destructive = true,
        tagPrefix = "client_interface_reset",
    )
}

/** Where the chat draws no cell on this device: that nothing here changes what is seen, and what stands in the way. */
@Composable
private fun NoEffectLine(drawn: CellDrawn) {
    val said = when (drawn) {
        CellDrawn.YES -> return
        CellDrawn.NOT_ON_THIS_DEVICE -> localizedString("mobile.viz_settings_no_cell_device")
        CellDrawn.BACKGROUND_OFF -> localizedString("mobile.viz_settings_no_cell_background", mapOf("setting" to localizedString("mobile.settings_live_memory_bg")))
        CellDrawn.CLASSIC_CHOSEN -> localizedString("mobile.viz_settings_no_cell_classic", mapOf("setting" to localizedString("mobile.settings_classic_viz")))
    }
    Text(
        text = said,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.testable("txt_client_interface_no_effect", said),
    )
}

/**
 * A device preference, and the screen says so (CSD-026 §1): nothing here is kept anywhere else. One value goes along with a
 * question all the same, the hours the cell asks CIRIS for, so the line names it.
 */
@Composable
private fun DeviceOnlyLine() {
    val said = localizedString("mobile.viz_settings_device_only", mapOf("setting" to localizedString("mobile.viz_settings_memory_window")))
    Text(
        text = said,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testable("viz_settings_locality_note", said),
    )
}

/** [count] of the settings on this page are not on this device as they are drawn: a write, or a reset, that did not stick. */
@Composable
private fun NotKeptLine(count: Int) {
    val settings = localizedString(
        "mobile.viz_settings_count", mapOf("count" to count.toString(), "total" to CellVizConfigStore.OFFERED_KEYS.size.toString()),
    )
    val said = localizedString("mobile.viz_settings_save_error", mapOf("what" to settings))
    Text(
        text = said,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.testable("viz_settings_error", said),
    )
}

/**
 * Blurb at the top of the screen explaining scope and the "why can't I
 * change bus colors" question. Anchored in plan §2.8.
 */
@Composable
private fun HeaderBlurb() {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = localizedString("mobile.viz_settings_header"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = localizedString("mobile.viz_settings_about"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Styled section container — one per config group. Matches
 * [SettingsScreen]'s "titleMedium primary + Card(surfaceVariant)" idiom.
 */
@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                content()
            }
        }
    }
}

/** [text] with its unit, as the person's language writes it. [unit] is the bundle's key; a bare number has none. */
@Composable
private fun withUnit(text: String, unit: String?): String =
    if (unit == null) text else localizedString(unit, mapOf("value" to text))

/**
 * Float slider row. Renders: label + current value, then a Material3
 * Slider coloured with the CIRIS accent. [decimals] controls display
 * precision; the underlying float is not re-quantised — the sanitiser
 * clamps, it does not snap.
 */
@Composable
private fun FloatSliderRow(
    tag: String,
    label: String,
    value: Float,
    min: Float,
    max: Float,
    unit: String?,
    decimals: Int,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The name takes what the value leaves: a long one, in another language, would push it off the row.
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f).padding(end = 12.dp),
            )
            Text(
                text = withUnit(formatFloat(value, decimals), unit),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = CIRISColors.AccentCyan,
            )
        }
        // A test writes the number where a person drags; only one the slider can take.
        rememberTextInputDriver(tag, value.toString()) { typed ->
            typed.toFloatOrNull()?.takeIf { it in min..max }?.let(onChange)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = min..max,
            colors = SliderDefaults.colors(
                thumbColor = CIRISColors.SignetTeal,
                activeTrackColor = CIRISColors.SignetTeal,
                inactiveTrackColor = CIRISColors.SignetTeal.copy(alpha = 0.3f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testable(tag, value.toString()),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatFloat(min, decimals),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
            Text(
                text = formatFloat(max, decimals),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
        }
    }
}

/**
 * Integer stepper row. Used for `Int` fields where a Slider's floating-point
 * semantics would feel wrong (integer counts, window sizes, etc.).
 */
@Composable
private fun IntStepperRow(
    tag: String,
    label: String,
    value: Int,
    min: Int,
    max: Int,
    step: Int = 1,
    unit: String? = null,
    onChange: (Int) -> Unit,
) = StepperRow(
    tag = tag,
    label = label,
    value = value.toString(),
    range = "$min..$max",
    unit = unit,
    minusTag = "${tag}_minus",
    plusTag = "${tag}_plus",
    valueWidth = 72.dp,
    atLowest = value <= min,
    atHighest = value >= max,
    onMinus = { onChange((value - step).coerceAtLeast(min)) },
    onPlus = { onChange((value + step).coerceAtMost(max)) },
)

/**
 * Long stepper row. Same UX as [IntStepperRow] but for `Long` fields
 * (currently just `moteBirthMs`). Kept as a separate composable rather
 * than funneling through Int to avoid Int.MAX_VALUE edge cases on
 * platforms where Long > 32 bits matters.
 */
@Composable
private fun LongStepperRow(
    tag: String,
    label: String,
    value: Long,
    min: Long,
    max: Long,
    step: Long,
    unit: String?,
    onChange: (Long) -> Unit,
) = StepperRow(
    tag = tag,
    label = label,
    value = value.toString(),
    range = "$min..$max",
    unit = unit,
    minusTag = "${tag}_minus",
    plusTag = "${tag}_plus",
    valueWidth = 96.dp,
    atLowest = value <= min,
    atHighest = value >= max,
    onMinus = { onChange((value - step).coerceAtLeast(min)) },
    onPlus = { onChange((value + step).coerceAtMost(max)) },
)

/**
 * A stepper row: the name and its range, then -, the value and +. A step at the end of the range is greyed, and why stands
 * under the row (CSD/5 L5).
 */
@Composable
private fun StepperRow(
    tag: String,
    label: String,
    value: String,
    range: String,
    unit: String?,
    minusTag: String,
    plusTag: String,
    valueWidth: Dp,
    atLowest: Boolean,
    atHighest: Boolean,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testable(tag, value),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The name takes what the buttons leave: a long one, in another language, would push them off the row.
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = withUnit(range, unit),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StepperButton(tag = minusTag, label = "-", enabled = !atLowest, onClick = onMinus)
                Text(
                    text = withUnit(value, unit),
                    style = MaterialTheme.typography.bodyLarge,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = CIRISColors.AccentCyan,
                    modifier = Modifier.widthIn(min = valueWidth),
                )
                StepperButton(tag = plusTag, label = "+", enabled = !atHighest, onClick = onPlus)
            }
        }
        OffReason(minusTag, off = atLowest, reason = localizedString("mobile.viz_settings_at_lowest"))
        OffReason(plusTag, off = atHighest, reason = localizedString("mobile.viz_settings_at_highest"))
    }
}

@Composable
private fun StepperButton(
    tag: String,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (enabled) CIRISColors.SignetTeal else CIRISColors.SignetTeal.copy(alpha = 0.3f),
        modifier = Modifier
            .size(36.dp)
            .testableClickable(tag, enabled = enabled) { onClick() },
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleLarge,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

/**
 * Kotlin-common portable float formatter — `%.2f` isn't available in
 * Kotlin/Native's commonMain. This matches the precision of the inline
 * value badge to the slider's [decimals] parameter.
 */
private fun formatFloat(value: Float, decimals: Int): String {
    if (decimals <= 0) return value.roundToInt().toString()
    var factor = 1f
    repeat(decimals) { factor *= 10f }
    val rounded = (value * factor).roundToLong()
    val whole = rounded / factor.toLong()
    val frac = (if (rounded < 0) -rounded else rounded) % factor.toLong()
    val fracStr = frac.toString().padStart(decimals, '0')
    val sign = if (value < 0 && whole == 0L) "-" else ""
    return "$sign$whole.$fracStr"
}
