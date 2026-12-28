package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.FederationIdentity
import ai.ciris.mobile.shared.models.federation.peerCountsMeasured
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.OffReason
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.viewmodels.PageRead
import ai.ciris.mobile.shared.viewmodels.RadioApply
import ai.ciris.mobile.shared.viewmodels.TransportScreenState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.platform.testableWithHandler

/**
 * Transport — node transports + serial LoRa (RNode) radio configuration.
 *
 * Top: a read-only "Current transports" card sourced from the node's federation
 * identity (signer/Reticulum address, peer counts, advertised transport
 * capabilities). Bottom: the radio configuration form whose Apply persists
 * `net.radio.*` config via the owner-gated /v1/config write path.
 *
 * Radio support is desktop-only (a sandboxed mobile node cannot open a serial
 * port); Apply always persists config and a hint explains where it activates.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransportScreen(
    state: TransportScreenState,
    onRefresh: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onSerialPortChange: (String) -> Unit,
    onFrequencyChange: (String) -> Unit,
    onBandwidthChange: (String) -> Unit,
    onSpreadingFactorChange: (String) -> Unit,
    onCodingRateChange: (String) -> Unit,
    onTxPowerChange: (String) -> Unit,
    onApply: () -> Unit,
    isNodeMode: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .testableVerticalScroll()
                .testable("screen_transport"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(36.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) { // Refresh keeps its room beside it, in large text too
                    Text(
                        text = localizedString("transport.title").ifEmpty { "Transport" },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = localizedString("transport.subtitle").ifEmpty { "Reticulum + radio · this node" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = onRefresh,
                    modifier = Modifier.testableWithHandler("btn_transport_refresh") { onRefresh() },
                ) {
                    Text(localizedString("transport.refresh").ifEmpty { "Refresh" })
                }
            }

            // ── Current transports (read-only) ──────────────────────────────────
            TransportCard(
                title = localizedString("transport.current_transports").ifEmpty { "Current transports" },
                testTag = "card_transport_current",
                block = Modifier.testable("state_transport_facts", factsState(state.identity)),
            ) {
                when (val read = state.identity) {
                    PageRead.Idle -> Unit
                    PageRead.Loading -> TransportLoading("transport_loading")
                    // Say which failure it was. One speculative sentence
                    // ("node degraded?") used to cover a 404, a 500, a timeout
                    // and a node with no identity alike (CSD-031).
                    is PageRead.Failed -> ReadFailureBlock(
                        failure = read.failure,
                        tagPrefix = "transport",
                        refusedTag = null,
                        inline = true,
                    )
                    is PageRead.Ok -> TransportFacts(read.answer)
                }
            }

            // ── Radio (LoRa / RNode) configuration ──────────────────────────────
            TransportCard(
                title = localizedString("transport.radio_title").ifEmpty { "Radio (LoRa / RNode)" },
                testTag = "card_transport_radio",
                block = Modifier.testable("state_transport_saved", savedState(state.saved)),
            ) {
                when (val saved = state.saved) {
                    PageRead.Idle -> Unit
                    PageRead.Loading -> TransportLoading("state_transport_saved__loading")
                    is PageRead.Failed -> ReadFailureBlock(
                        failure = saved.failure,
                        tagPrefix = "transport_saved",
                        refusedTag = "state_transport_saved__refused",
                        inline = true,
                    )
                    is PageRead.Ok -> Unit
                }
                // The form is that read's answer: nothing to edit or to apply before this device said what is saved.
                if (state.mayApply) {
                    Row(
                        modifier = Modifier.fillMaxWidth().testable("row_radio_enabled"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            localizedString("transport.radio_enable").ifEmpty { "Enable radio" },
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Switch(
                            checked = state.radioEnabled,
                            onCheckedChange = onEnabledChange,
                            modifier = Modifier.testableWithHandler("toggle_radio_enabled") { onEnabledChange(!state.radioEnabled) },
                        )
                    }

                    RadioField(
                        label = localizedString("transport.radio_serial_port").ifEmpty { "Serial port" },
                        value = state.serialPort,
                        onValueChange = onSerialPortChange,
                        testTag = "input_radio_serial_port",
                        placeholder = "/dev/tty.usbserial-XXXX · COM3",
                    )
                    RadioField(
                        label = localizedString("transport.radio_frequency").ifEmpty { "Frequency (Hz)" },
                        value = state.frequencyHz,
                        onValueChange = onFrequencyChange,
                        testTag = "input_radio_frequency",
                        numeric = true,
                    )
                    RadioField(
                        label = localizedString("transport.radio_bandwidth").ifEmpty { "Bandwidth (Hz)" },
                        value = state.bandwidthHz,
                        onValueChange = onBandwidthChange,
                        testTag = "input_radio_bandwidth",
                        numeric = true,
                    )
                    RadioField(
                        label = localizedString("transport.radio_spreading_factor").ifEmpty { "Spreading factor (7–12)" },
                        value = state.spreadingFactor,
                        onValueChange = onSpreadingFactorChange,
                        testTag = "input_radio_spreading_factor",
                        numeric = true,
                    )
                    RadioField(
                        label = localizedString("transport.radio_coding_rate").ifEmpty { "Coding rate (5–8)" },
                        value = state.codingRate,
                        onValueChange = onCodingRateChange,
                        testTag = "input_radio_coding_rate",
                        numeric = true,
                    )
                    RadioField(
                        label = localizedString("transport.radio_tx_power").ifEmpty { "TX power (dBm)" },
                        value = state.txPowerDbm,
                        onValueChange = onTxPowerChange,
                        testTag = "input_radio_tx_power",
                        numeric = true,
                    )

                    if (state.hasEmptyNumber) {
                        val kept = localizedString("transport.radio_empty_kept")
                        Text(
                            text = kept,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable("txt_transport_empty_kept", kept),
                        )
                    }
                }

                // Honest note: desktop-only activation.
                val desktopOnly = localizedString("transport.radio_desktop_only").ifEmpty {
                    "Radio support is desktop-only — a sandboxed mobile node cannot open a serial port. " +
                        "Apply still persists this configuration; it activates on a desktop node with the radio backend."
                }
                Text(
                    text = desktopOnly,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable("txt_transport_desktop_only", desktopOnly),
                )
                if (!isNodeMode) {
                    val agentHint = localizedString("transport.radio_this_device")
                    Text(
                        text = agentHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testable("txt_transport_agent_hint", agentHint),
                    )
                }

                RadioApplyLine(state.apply)

                if (state.mayApply) {
                    OffReason("btn_radio_apply", off = state.isSaving, reason = localizedString("mobile.settings_saving"))
                    Button(
                        onClick = onApply,
                        enabled = !state.isSaving,
                        modifier = Modifier.fillMaxWidth().testableWithHandler("btn_radio_apply", enabled = !state.isSaving) { onApply() },
                    ) {
                        if (state.isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(localizedString("transport.radio_apply").ifEmpty { "Apply" })
                    }
                }
            }
        }
    }
}

/**
 * The state the identity block is in, as CSD-031 names it. Peers that were counted and are none is `empty`: this device
 * has an address and nobody is reachable yet, which is normal right after a start.
 */
internal fun factsState(identity: PageRead<FederationIdentity>): String = when (identity) {
    PageRead.Idle -> "idle"
    PageRead.Loading -> "loading"
    is PageRead.Failed -> "error"
    is PageRead.Ok -> if (nobodyReachable(identity.answer)) "empty" else "populated"
}

private fun nobodyReachable(identity: FederationIdentity): Boolean =
    identity.peerCountsMeasured && identity.peerCountTotal == 0

/** The state of the block of the saved radio values, as CSD-031 names it. */
internal fun savedState(saved: PageRead<Unit>): String = when (saved) {
    PageRead.Idle -> "idle"
    PageRead.Loading -> "loading"
    is PageRead.Failed -> saved.failure.stateWord()
    is PageRead.Ok -> "populated"
}

/** This device's address, its peers and what it can carry, as it said them. */
@Composable
private fun TransportFacts(identity: FederationIdentity) {
    TransportRow(
        localizedString("transport.reticulum_address").ifEmpty { "Reticulum address" },
        identity.signerKeyId?.ifBlank { null } ?: NOT_READ,
        "row_transport_address",
        mono = true,
    )
    // Only this device's operator is told the counts; for anyone else there is no row, and no made-up zero.
    val total = identity.peerCountTotal
    if (total != null) {
        val canonical = identity.peerCountCanonical?.takeIf { identity.peerCountsMeasured }
        TransportRow(
            localizedString("transport.peers").ifEmpty { "Peers" },
            if (canonical == null) {
                NOT_READ
            } else {
                localizedString("transport.peers_value", mapOf("total" to total.toString(), "canonical" to canonical.toString()))
            },
            "row_transport_peers",
        )
    }
    if (nobodyReachable(identity)) {
        val nobody = localizedString("transport.no_peers")
        Text(
            text = nobody,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testable("state_transport_facts__empty", nobody),
        )
    }
    TransportRow(
        localizedString("transport.capabilities").ifEmpty { "Capabilities" },
        identity.capabilities.joinToString(", ").ifEmpty { NOT_READ },
        "row_transport_capabilities",
    )
}

/** What the last Apply came to: saved, refused with this device's reason, or not known. */
@Composable
private fun RadioApplyLine(apply: RadioApply) {
    when (apply) {
        RadioApply.None -> Unit
        RadioApply.Saved -> {
            val saved = localizedString("transport.apply_saved")
            ApplyLine(saved, MaterialTheme.colorScheme.primary, Modifier.testable("txt_transport_apply_saved", saved))
        }
        is RadioApply.Refused -> {
            val refused = localizedString(apply.textKey)
            ApplyLine(refused, MaterialTheme.colorScheme.error, Modifier.testable("transport_save_error", refused))
        }
        RadioApply.Unknown -> {
            val unknown = localizedString("transport.apply_unknown")
            ApplyLine(unknown, MaterialTheme.colorScheme.error, Modifier.testable("txt_transport_apply_unknown", unknown))
        }
    }
}

@Composable
private fun ApplyLine(text: String, color: Color, modifier: Modifier) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = modifier)

/** A read that is out. */
@Composable
private fun TransportLoading(tag: String) {
    Row(
        modifier = Modifier.testable(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Text(localizedString("transport.loading").ifEmpty { "Loading…" })
    }
}

/** [block] stands on the card's column: the block's own tag, whose value is its state. */
@Composable
private fun TransportCard(
    title: String,
    testTag: String,
    block: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().testable(testTag),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = block.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RadioField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    testTag: String,
    numeric: Boolean = false,
    placeholder: String? = null,
) {
    rememberTextInputDriver(testTag, value, onValueChange = onValueChange)
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        placeholder = placeholder?.let { { Text(it, style = MaterialTheme.typography.bodySmall) } },
        keyboardOptions = if (numeric) {
            KeyboardOptions(keyboardType = KeyboardType.Number)
        } else {
            KeyboardOptions.Default
        },
        modifier = Modifier.fillMaxWidth().testable(testTag, value),
    )
}

/** On one line where both fit, else the value under its label: squeezed in beside a long one it broke into single letters. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransportRow(label: String, value: String, testTag: String, mono: Boolean = false) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().testable(testTag, value),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            modifier = Modifier.padding(end = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
        )
    }
}
