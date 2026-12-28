package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.declinedBecause
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.isDesktop
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.CirisTextField
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.FieldRow
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.theme.Tone
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.CommunityPeerRead
import ai.ciris.mobile.shared.viewmodels.DataManagementViewModel
import ai.ciris.mobile.shared.viewmodels.notBack
import ai.ciris.mobile.shared.viewmodels.readsCommunityPeer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * Data — Me › your data (CSD-039; CSD-149 §2.7).
 *
 * The person's data rights, self-served:
 *  1. Sharing outward (the accord traces opt-in, `PUT /v1/my-data/accord-settings`)
 *     — THIS card owns that write; Manage Consent and Add Federation ID point here.
 *  2. Ask CIRISLens to delete the traces already sent — which this card reports
 *     as REQUESTED and never as done: the agent returns no SLA and no completion
 *     (CIRISAgent#1212).
 *  3. Erase an agent's traces on this node, and check a deletion receipt
 *     (`DataErasureSections.kt`).
 *  4. Start over (the key is kept) or erase everything (the key goes too), together in one
 *     section (`StartOverOrErase.kt`). The code and the node's routes call them reset and wipe.
 *
 * Every irreversible act here is behind a three-fact confirm (who, what
 * changes, who authorises) — and the third fact is honest about who signs:
 * for the node's own acts it is the owner session, not a signature of yours.
 *
 * A read that failed is said, persistently and tagged (`data_error`), never as
 * a snackbar with a timer on it; and on a build without an agent the sharing
 * block says the agent is not here (`data_accord_not_on_this_node`) rather
 * than offering an "Enable" that has no host.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataManagementScreen(
    viewModel: DataManagementViewModel,
    onNavigateBack: () -> Unit,
    onResetSetup: () -> Unit,
    modifier: Modifier = Modifier,
    /** An agent is attached: the sharing and receipt sections show, and the trace id pre-fills (CSD-039 §2). */
    hasAgent: Boolean = false,
    /** Which mesh the node is on. On edition 2 capture is the node's own switch (CSD-039 section 2.2). */
    edition: ai.ciris.mobile.shared.models.capability.NodeEdition = ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN,
    /** The node lists `node:reset-clears-assistant-files`: Reset and Wipe also remove the AI assistant's files (CSD-039). */
    resetClearsAssistantFiles: Boolean = false,
    /** This app did not start the CIRIS it talks to (a device someone else runs, in a container), CSD-039. */
    hostedElsewhere: Boolean = false,
    /** Another device the app is connected to, by name: starting over and erasing are for the one in the person's hand. */
    connectedTo: String? = null,
    /** Back to the one in the person's hand, drawn beside that. */
    onHome: (() -> Unit)? = null,
    /** The node lists `node:reset-ends-ownership`: both acts also sign the end of the ownership (CSD-039 section 1.1). */
    resetEndsOwnership: Boolean = false,
    /** Is a halt in force on this device? Asked when either confirm opens (CSD-039 section 1.1). */
    readHalted: suspend () -> Boolean = { false },
) {
    val windows = ai.ciris.mobile.shared.platform.isWindowsDesktop()
    val resetSaid = resetSaid(hasAgent, resetClearsAssistantFiles, windows, wipe = false, remote = hostedElsewhere)
    val wipeSaid = resetSaid(hasAgent, resetClearsAssistantFiles, windows, wipe = true, remote = hostedElsewhere)
    val leftover by viewModel.leftover.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val wasAsked by viewModel.wasAsked.collectAsState()
    val pageFailure by viewModel.pageFailure.collectAsState()
    val unknownAct by viewModel.unknownAct.collectAsState()
    val capture by viewModel.capture.collectAsState()
    val captureWrite by viewModel.captureWrite.collectAsState()
    val captureWriting by viewModel.captureWriting.collectAsState()
    val lensIdentifier by viewModel.lensIdentifier.collectAsState()
    val accordSettings by viewModel.accordSettings.collectAsState()
    val accordFailure by viewModel.accordFailure.collectAsState()
    val communityPeer by viewModel.communityPeer.collectAsState()
    val stoppedAfter by viewModel.stoppedAfter.collectAsState()
    val actRefusal by viewModel.actRefusal.collectAsState()
    val isDeletingLensTraces by viewModel.isDeletingLensTraces.collectAsState()
    val lensDeletionResult by viewModel.lensDeletionResult.collectAsState()
    val isResetting by viewModel.isResetting.collectAsState()
    val resetSuccess by viewModel.resetSuccess.collectAsState()
    val isWipingSigningKey by viewModel.isWipingSigningKey.collectAsState()
    val wipeSigningKeySuccess by viewModel.wipeSigningKeySuccess.collectAsState()
    val isLoadingAdapter by viewModel.isLoadingAdapter.collectAsState()

    var showResetDialog by remember { mutableStateOf(false) }
    var showWipeSigningKeyDialog by remember { mutableStateOf(false) }
    var showDeleteTracesDialog by remember { mutableStateOf(false) }
    var deletionReason by remember { mutableStateOf("") }

    // Load data when screen is first shown, and again when the edition is read:
    // the capture switch is drawn from a different source on edition 2.
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(edition) {
        if (entered) viewModel.refresh() else { entered = true; viewModel.enter() }
    }

    // Handle reset success - trigger app restart (signing key preserved)
    LaunchedEffect(resetSuccess) {
        if (resetSuccess) {
            viewModel.clearFactoryResetSuccess()
            onResetSetup()
        }
    }

    // Handle wipe signing key success - trigger app restart (the key is gone)
    LaunchedEffect(wipeSigningKeySuccess) {
        if (wipeSigningKeySuccess) {
            viewModel.clearWipeSigningKeySuccess()
            onResetSetup()
        }
    }

    // The two confirms (StartOverOrErase.kt). tagPrefix "reset" / "wipe_key" keep btn_reset_confirm and
    // btn_wipe_key_confirm. The node does each on the owner session.
    if (showResetDialog) {
        StartOverConfirm(
            said = resetSaid,
            endsOwnership = resetEndsOwnership,
            onConfirm = {
                showResetDialog = false
                viewModel.factoryReset()
            },
            onDismiss = { showResetDialog = false },
            readHalted = readHalted,
        )
    }
    if (showWipeSigningKeyDialog) {
        EraseEverythingConfirm(
            said = wipeSaid,
            endsOwnership = resetEndsOwnership,
            onConfirm = {
                showWipeSigningKeyDialog = false
                viewModel.wipeSigningKey()
            },
            onDismiss = { showWipeSigningKeyDialog = false },
            readHalted = readHalted,
        )
    }

    // ── What a reset or wipe could not remove (`data.not_removed`), said before the restart takes the
    // screen away. The paths are the node's names; its message is a detail line, never parsed.
    leftover?.let { left -> ActOutcomeSheet(left, onContinue = { viewModel.continueAfterLeftover() }) }

    // ── Ask CIRISLens to delete the traces already sent. tagPrefix
    // "delete_traces" keeps btn_delete_traces_confirm / btn_delete_traces_cancel.
    // The reason is entered on the card (input_delete_traces_reason), not in
    // the confirm: a confirm names facts, it does not collect them.
    if (showDeleteTracesDialog) {
        ConfirmSheet(
            title = localizedString("mobile.data_delete_traces"),
            facts = listOf(
                ConfirmFact(
                    localizedString("mobile.data_fact_who"),
                    localizedString("mobile.data_delete_traces_fact_who", "hash", accordSettings?.agentIdHash ?: NOT_READ),
                    mono = true,
                ),
                ConfirmFact(localizedString("mobile.data_fact_changes"), localizedString("mobile.data_delete_traces_fact_changes")),
                ConfirmFact(localizedString("mobile.data_fact_signs"), localizedString("mobile.data_delete_traces_fact_signs")),
            ),
            confirmLabel = localizedString("mobile.data_delete_traces_button"),
            onConfirm = {
                showDeleteTracesDialog = false
                viewModel.deleteLensTraces(deletionReason.takeIf { it.isNotBlank() })
                deletionReason = ""
            },
            onDismiss = { showDeleteTracesDialog = false },
            destructive = true,
            tagPrefix = "delete_traces",
        )
    }

    Scaffold(
        modifier = Modifier.testable("state_data_page", pageState(wasAsked, isLoading, pageFailure)),
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.nav_data_management")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation
                    // there to avoid the prior "back arrow + signet stacked"
                    // bug. Wider viewports (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testableClickable("btn_back") { onNavigateBack() }
                        ) {
                            Icon(
                                imageVector = CIRISIcons.arrowBack,
                                contentDescription = localizedString("mobile.common_back")
                            )
                        }
                    } else {
                        // Reserve the global signet/back overlay's footprint so the
                        // TopAppBar title doesn't slide underneath it on compact.
                        Spacer(Modifier.width(56.dp))
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.refresh() },
                        modifier = Modifier.testableClickable("btn_refresh") { viewModel.refresh() }
                    ) {
                        Icon(
                            imageVector = CIRISIcons.refresh,
                            contentDescription = localizedString("mobile.common_refresh")
                        )
                    }
                }
            )
        },
    ) { paddingValues ->

        if (isLoading) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .testable("data_loading"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularProgressIndicator()
                    Text(localizedString("mobile.data_loading"))
                }
            }
        } else if (wasAsked) {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .testable("data_loaded")
                    .testableVerticalScroll()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // The page's read that failed, said where it stays until the
                // next refresh — an error with a timer on it is not a state.
                // An act that failed says so beside its own control, below.
                // The one act said here: the device did it, and this app could not go on by itself. What to do now.
                val stopped = stoppedAfter?.let { notBack(it, tail = emptyList(), desktop = isDesktop(), remote = hostedElsewhere) }
                val line = if (stopped != null) ListState.Error(localizedString(stopped.headline), stopped.hint?.let { localizedString(it) })
                    else pageFailure?.inWords()
                line?.let { StateBlock(it, tag = "data_error", inline = true) }

                // Header
                Text(
                    text = localizedString("mobile.data_rights_title"),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )

                Text(
                    text = localizedString("mobile.data_rights_desc_full"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Privacy & Data Practices summary
                PrivacyInfoCard()

                // Section 1: Delete Opt-In Traces
                Text(
                    text = localizedString("mobile.data_lens_title"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                DeleteTracesCard(
                    hasAgent = hasAgent,
                    accordSettings = accordSettings,
                    accordFailure = accordFailure,
                    capture = capture,
                    captureWrite = captureWrite,
                    captureWriting = captureWriting,
                    edition = edition,
                    onCaptureReread = { viewModel.refresh() },
                    communityPeer = communityPeer,
                    isDeleting = isDeletingLensTraces,
                    isLoadingAdapter = isLoadingAdapter,
                    deletionReason = deletionReason,
                    onDeletionReasonChange = { deletionReason = it },
                    deletionResult = lensDeletionResult,
                    deleteLocked = lensDeletionResult?.noAnswer == true && isLoading,
                    onDeleteClick = { showDeleteTracesDialog = true },
                    onConsentChanged = { consent -> viewModel.setTraceCapture(consent) },
                    onEnableAdapter = { viewModel.enableAccordMetrics() }
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                // Erasure on this node, and the receipt that proves an erasure
                // (CSD-039 §3). The node section shows on every build; the
                // receipt routes are the agent's. A node-only build pre-fills
                // nothing: the node's own id files no traces.
                NodeTraceErasureSection(
                    controller = viewModel.erasure,
                    // The AI assistant's id only from its own record (federation_consents); never the device's (CSD-039).
                    prefill = ai.ciris.mobile.shared.viewmodels.erasePrefill(hasAgent, lensIdentifier),
                )
                if (hasAgent) {
                    DeletionReceiptSection(controller = viewModel.erasure)
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                // Start over, or erase everything: both, together, in one section.
                if (connectedTo != null) {
                    val said = localizedString("mobile.data_reset_elsewhere", "name", connectedTo)
                    Text(said, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testable("txt_data_reset_elsewhere", said))
                    if (onHome != null) ai.ciris.mobile.shared.ui.primitives.CirisButton(localizedString("mobile.this_device_only_back"), tag = "btn_data_this_device", onClick = onHome)
                } else StartOverOrEraseSection(
                    startOverStays = resetSaid.note,
                    eraseStays = wipeSaid.note,
                    isStartingOver = isResetting,
                    isErasing = isWipingSigningKey,
                    locked = unknownAct?.locksActs == true,
                    unknownAct = unknownAct,
                    onReread = { viewModel.rereadUnknownAct() },
                    refusal = actRefusal,
                    onStartOver = { showResetDialog = true },
                    onErase = { showWipeSigningKeyDialog = true },
                )
            }
        }
    }
}

/** The page read's state, as CSD-039 names it. A page nobody has asked for yet is idle, and draws nothing under the bar. */
private fun pageState(asked: Boolean, loading: Boolean, failure: ReadFailure?): String = when {
    loading -> "loading"
    !asked -> "idle"
    failure != null -> "error"
    else -> "populated"
}

/**
 * Card for managing CIRISLens trace collection and deletion.
 * Uses accordSettings as the source of truth (matches adapter state shown in Adapters screen).
 *
 * The accord routes are the AGENT's. Without an agent the card says so and
 * offers nothing; with one, a failed read that is not "adapter not loaded"
 * is said as a failure rather than drawn as the Enable button.
 */
@Composable
private fun DeleteTracesCard(
    hasAgent: Boolean,
    accordSettings: ai.ciris.mobile.shared.api.AccordSettingsData?,
    accordFailure: ReadFailure?,
    capture: ai.ciris.mobile.shared.api.CaptureSetting,
    captureWrite: ai.ciris.mobile.shared.api.CaptureWrite?,
    captureWriting: Boolean,
    edition: ai.ciris.mobile.shared.models.capability.NodeEdition,
    onCaptureReread: () -> Unit,
    communityPeer: CommunityPeerRead,
    isDeleting: Boolean,
    isLoadingAdapter: Boolean,
    deletionReason: String,
    onDeletionReasonChange: (String) -> Unit,
    deletionResult: ai.ciris.mobile.shared.api.LensDeletionResult?,
    /** A deletion got no answer and the page is still being read again: no second request yet. */
    deleteLocked: Boolean,
    onDeleteClick: () -> Unit,
    onConsentChanged: (Boolean) -> Unit,
    onEnableAdapter: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    // The capture setting is drawn from the capture setting itself (the node's
    // row on edition 2, the agent's federation_consents.capture), never from
    // consent_given, and one that could not be read is drawn as not known.
    val captureUnknown = ai.ciris.mobile.shared.api.captureIsUnknown(capture)
    val isConsentActive = capture == ai.ciris.mobile.shared.api.CaptureSetting.ON

    Card(
        modifier = Modifier.fillMaxWidth().testable("card_data_sharing"),
        colors = CardDefaults.cardColors(
            containerColor = if (isConsentActive)
                MaterialTheme.colorScheme.primaryContainer
            else
                MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = localizedString("mobile.data_accord_title"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            // Info text - always show
            Text(
                text = localizedString("mobile.data_accord_desc_full"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = localizedString("mobile.data_accord_learn"),
                style = MaterialTheme.typography.bodySmall.copy(
                    textDecoration = TextDecoration.Underline
                ),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable {
                    uriHandler.openUri("https://ciris.ai/ciris-scoring")
                }
            )

            // No agent: the sharing routes have no host here. Said, not "Enable".
            if (!hasAgent) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                StateBlock(
                    ListState.Empty(localizedString("mobile.data_accord_not_on_this_node")),
                    tag = "data_accord_not_on_this_node",
                    inline = true,
                )
                return@Column
            }

            // Adapter-specific controls - only show when adapter is loaded
            accordSettings?.let { settings ->
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                // Status info
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    InfoRow(localizedString("mobile.data_agent_hash_label"), settings.agentIdHash, "data_row_lens_identifier")
                    InfoRow(localizedString("mobile.data_events_sent"), settings.eventsSent.toString(), "data_row_events_sent")
                    if (settings.eventsReceived > 0 || settings.eventsQueued > 0) {
                        InfoRow(localizedString("mobile.data_events_captured"), settings.eventsReceived.toString())
                        if (settings.eventsQueued > 0) {
                            InfoRow(localizedString("mobile.data_events_queued"), settings.eventsQueued.toString(), "data_row_events_queued")
                        }
                    }
                    settings.traceLevel?.let { level ->
                        InfoRow(localizedString("mobile.data_detail_level"), level)
                    }
                    settings.endpointUrl?.let { url ->
                        InfoRow(localizedString("mobile.data_endpoint"), url.take(40) + if (url.length > 40) "..." else "")
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                // Community & Trust — the directed CEG consent object: who the
                // traces go to (the canonical CIRIS community peer), its trust
                // state, and the live consent state. Renders organically as the
                // mesh comes up (lenscore 1.0); graceful "pending" until then.
                CommunityTrustSection(communityPeer = communityPeer, capture = capture, edition = edition)

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                // The capture switch. Its line says what the setting IS; a setting
                // that could not be read says so, in its own words, and offers no
                // switch that would draw it as off.
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = localizedString("mobile.data_trace_collection"),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = when {
                                    captureUnknown -> localizedString("mobile.data_traces_not_known")
                                    isConsentActive -> localizedString("mobile.data_traces_active")
                                    else -> localizedString("mobile.data_traces_disabled")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testable("txt_data_capture_state"),
                            )
                        }
                        if (captureUnknown) {
                            TextButton(
                                onClick = onCaptureReread,
                                enabled = !captureWriting,
                                modifier = Modifier.testableClickable("btn_capture_reread", enabled = !captureWriting) { onCaptureReread() },
                            ) {
                                Text(localizedString("mobile.data_capture_reread"))
                            }
                        } else {
                            Switch(
                                checked = isConsentActive,
                                onCheckedChange = { if (!captureWriting) onConsentChanged(it) },
                                enabled = !captureWriting,
                                modifier = Modifier.testableClickable("switch_consent", enabled = !captureWriting) {
                                    onConsentChanged(!isConsentActive)
                                }
                            )
                        }
                    }
                    if (edition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2) {
                        Text(
                            text = localizedString("mobile.data_capture_on_node"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable("txt_data_capture_on_node"),
                        )
                    }
                    captureWrite?.let { CaptureWriteLine(it) }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                // Delete/Revoke section - always show deletion request option
                val traceCount = settings.eventsSent

                Text(
                    text = localizedString("mobile.data_delete_lens"),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )

                Text(
                    text = if (traceCount > 0) {
                        localizedString("mobile.data_delete_lens_desc_count")
                            .replace("{count}", traceCount.toString())
                    } else {
                        localizedString("mobile.data_delete_lens_desc_zero")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                CirisTextField(
                    tag = "input_delete_traces_reason",
                    value = deletionReason,
                    onValueChange = onDeletionReasonChange,
                    placeholder = localizedString("mobile.data_reason_placeholder"),
                    enabled = !isDeleting,
                )

                Button(
                    onClick = onDeleteClick,
                    enabled = !isDeleting && !deleteLocked,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.fillMaxWidth().testableClickable("btn_delete_traces", enabled = !isDeleting && !deleteLocked) {
                        onDeleteClick()
                    }
                ) {
                    if (isDeleting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = MaterialTheme.colorScheme.onError,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        if (isDeleting) localizedString("mobile.data_processing")
                        else localizedString("mobile.data_delete_traces_revoke")
                    )
                }

                // What the agent said to the deletion request. REQUESTED, never
                // done: no SLA and no completion come back (CIRISAgent#1212), so
                // "requested" is the most this card may say, and it stays on
                // the card rather than vanishing from a snackbar.
                deletionResult?.let { LensDeletionOutcome(it, edition) }
            }

            // Adapter not loaded - show enable button, and ONLY on the affirmative
            // adapter-not-loaded answer. A read that failed (including one that
            // failed before the accord route was asked) is said; a read not
            // made yet offers nothing (accordOfferOf, Codex PR #126).
            val offer = ai.ciris.mobile.shared.viewmodels.accordOfferOf(accordSettings, accordFailure)
            if (offer !is ai.ciris.mobile.shared.viewmodels.AccordOffer.Loaded &&
                offer !is ai.ciris.mobile.shared.viewmodels.AccordOffer.Unread
            ) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                if (offer is ai.ciris.mobile.shared.viewmodels.AccordOffer.Failure) {
                    // In words only, like the page's own line above.
                    val failure = (offer.failure as? ReadFailure.Failed)?.copy(detail = null) ?: offer.failure
                    ReadFailureBlock(failure = failure, tagPrefix = "data_accord", refusedTag = null, inline = true)
                } else {
                    Button(
                        onClick = onEnableAdapter,
                        enabled = !isLoadingAdapter,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.fillMaxWidth().testableClickable("btn_enable_accord", enabled = !isLoadingAdapter) {
                            onEnableAdapter()
                        }
                    ) {
                        if (isLoadingAdapter) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (isLoadingAdapter) localizedString("mobile.data_enabling") else localizedString("mobile.data_enable_accord"))
                    }
                }
                // What Enable came to, when the AI assistant didn't take it: a no, or no answer.
                captureWrite?.let { CaptureWriteLine(it) }
            }
        }
    }
}

/** `status` of an answer to a lens-deletion request that asked nobody: this version can't (CIRISAgent 3.1.3). */
internal const val LENS_NOT_SENT = "not_sent"

/** The agent's answer to a lens-deletion request, as rows: requested (never done), accepted by the lens, local consent revoked. */
@Composable
private fun LensDeletionOutcome(
    r: ai.ciris.mobile.shared.api.LensDeletionResult,
    edition: ai.ciris.mobile.shared.models.capability.NodeEdition,
) {
    if (r.noAnswer) {
        // No answer: the request may have been filed. Not the agent refusing it.
        StateBlock(
            ListState.Error(title = localizedString("mobile.data_lens_deletion_no_answer"), body = null, detail = null),
            tag = "txt_data_delete_no_answer",
            inline = true,
        )
        return
    }
    if (r.status == LENS_NOT_SENT) {
        // Assistant 3.1.3: it asks nobody, because it can't. That is no failure, and nothing was begun either.
        StateBlock(
            ListState.Empty(localizedString("mobile.data_lens_not_sent"), glyph = GlyphName.INFO),
            tag = "txt_data_lens_not_sent",
            inline = true,
        )
        return
    }
    if (!r.success) {
        // The answer's own reason, in the bundle's words where it has them; never a status.
        StateBlock(
            ListState.Error(title = localizedString("mobile.data_deletion_failed"), body = r.refusal?.let { declinedBecause(it) }),
            tag = "data_lens_deletion_refused",
            inline = true,
        )
        return
    }
    Column(modifier = Modifier.fillMaxWidth().testable("data_lens_deletion_requested")) {
        FieldRow(
            label = localizedString("mobile.data_lens_deletion_label"),
            value = localizedString("mobile.data_lens_deletion_requested"),
            tone = Tone.BRAND,
            tag = "data_lens_deletion_status",
        )
        FieldRow(
            label = localizedString("mobile.data_lens_deletion_lens_label"),
            value = localizedString(if (r.lensRequestAccepted) "mobile.data_lens_deletion_lens_accepted" else "mobile.data_lens_deletion_lens_not_accepted"),
            tone = if (r.lensRequestAccepted) Tone.OK else Tone.DANGER,
            protocol = "lens_request_accepted",
            tag = "data_lens_deletion_lens",
        )
        // local_consent_revoked is read on edition 1 only: on edition 2 it is
        // always false and deleting traces no longer turns capture off.
        if (ai.ciris.mobile.shared.api.readsLocalRevoked(edition)) {
            FieldRow(
                label = localizedString("mobile.data_lens_deletion_local_label"),
                value = localizedString(if (r.localConsentRevoked) "mobile.data_lens_deletion_local_revoked" else "mobile.data_lens_deletion_local_kept"),
                tone = if (r.localConsentRevoked) Tone.OK else Tone.DANGER,
                protocol = "local_consent_revoked",
                tag = "data_lens_deletion_local",
            )
        }
        FieldRow(
            label = localizedString("mobile.data_lens_deletion_sla_label"),
            value = localizedString("mobile.data_lens_deletion_sla_none"),
            tone = Tone.DIM,
            divider = false,
            tag = "data_row_deletion_sla",
        )
    }
}

/**
 * How the last change of the capture switch ended, from the node's own answer: the
 * node took it, the node refused it (with its reason id, worded when the bundle has
 * it; the node's sentence is never shown), or nothing came back. What the switch IS
 * is drawn above from a fresh read, not from this.
 */
@Composable
private fun CaptureWriteLine(write: ai.ciris.mobile.shared.api.CaptureWrite) {
    // key, reason id (shown), and the literal the tag carries as its text
    val (key, id, word) = when (write) {
        is ai.ciris.mobile.shared.api.CaptureWrite.Done -> Triple("mobile.data_capture_write_done", null, "done")
        is ai.ciris.mobile.shared.api.CaptureWrite.Refused -> {
            // An AI assistant can say no in an answer of its own (a 200): there is no id to show then.
            val rid = write.reasonId ?: "http.${write.status}".takeIf { write.status >= 400 }
            Triple("mobile.data_capture_write_refused", rid, rid ?: "refused")
        }
        ai.ciris.mobile.shared.api.CaptureWrite.NotServed -> Triple("mobile.data_capture_write_not_served", null, "not_served")
        ai.ciris.mobile.shared.api.CaptureWrite.NoAnswer -> Triple("mobile.data_capture_write_no_answer", null, "no_answer")
    }
    Column(modifier = Modifier.fillMaxWidth().testable("txt_data_capture_write", text = word)) {
        Text(
            text = localizedString(key),
            style = MaterialTheme.typography.bodySmall,
            color = if (write is ai.ciris.mobile.shared.api.CaptureWrite.Done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        )
        if (id != null) {
            val worded = localizedString(id).takeIf { it != id && it.isNotBlank() }
            Text(
                text = listOfNotNull(worded, id).joinToString(" "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The directed CEG consent object, shown organically: which community the
 * traces go to (the canonical CIRIS community peer), its trust state, and the
 * live consent state. Renders a graceful "federation pending" line until the
 * lens registers as a federation peer (lenscore 1.0).
 */
@Composable
private fun CommunityTrustSection(
    communityPeer: CommunityPeerRead,
    capture: ai.ciris.mobile.shared.api.CaptureSetting,
    edition: ai.ciris.mobile.shared.models.capability.NodeEdition,
) {
    val trusted = ai.ciris.mobile.shared.models.federation.PeerTrustState.TRUSTED
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.testable("community_trust_section"),
    ) {
        // On edition 2 nothing names a canonical peer for these traces: only the consent line below stands (CSD-039 §6 O2).
        if (readsCommunityPeer(edition)) {
            Text(
                text = localizedString("mobile.data_community_trust_title"),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            // Community (the directed counterparty) — always known
            InfoRow(localizedString("mobile.data_community_label"), localizedString("mobile.data_community_canonical"))
        }

        val peer = (communityPeer as? CommunityPeerRead.Answered)?.peer
        if (peer != null) {
            // Live peer: show trust state organically
            val isTrusted = peer.trust == trusted
            Row(
                modifier = Modifier.fillMaxWidth().testable("community_peer_state"),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = localizedString("mobile.data_community_peer_label"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (isTrusted)
                        localizedString("mobile.data_community_trusted")
                    else
                        localizedString("mobile.data_community_untrusted"),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = if (isTrusted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
        } else if (communityPeer == CommunityPeerRead.Failed) {
            // Not read is not "pending": that is the device's answer that it names none.
            InfoRow(localizedString("mobile.data_community_peer_label"), localizedString("mobile.state_read_failed"), "txt_data_community_peer_unread")
        } else if (communityPeer is CommunityPeerRead.Answered) {
            // Pre-lenscore-1.0: graceful pending state
            Text(
                text = localizedString("mobile.data_community_pending"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testable("community_pending"),
            )
        }

        // The consent object's live state
        Text(
            // Capture is not sharing. On edition 2 sharing also needs the stance granted,
            // which this screen does not read (gap sharing-stance-not-read), so it says so
            // and never "your consent is active" from a capture row alone.
            text = if (edition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2) {
                localizedString("mobile.data_community_consent_not_known")
            } else when (capture) {
                ai.ciris.mobile.shared.api.CaptureSetting.ON -> localizedString("mobile.data_community_consent_active")
                ai.ciris.mobile.shared.api.CaptureSetting.OFF -> localizedString("mobile.data_community_consent_paused")
                ai.ciris.mobile.shared.api.CaptureSetting.NOT_KNOWN -> localizedString("mobile.data_community_consent_not_known")
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testable("community_consent_state"),
        )
    }
}

/**
 * Card summarizing privacy practices, data retention, user rights, and contact info.
 * Ensures compliance with GDPR Arts. 13-14, CCPA, and EU AI Act transparency requirements.
 */
@Composable
private fun PrivacyInfoCard() {
    val uriHandler = LocalUriHandler.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = localizedString("mobile.data_how_title"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            // LLM zero data retention
            Text(
                text = localizedString("mobile.data_llm_title"),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = localizedString("mobile.data_llm_desc_full"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

            // Local data
            Text(
                text = localizedString("mobile.data_local_title"),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = localizedString("mobile.data_local_desc_full"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

            // Billing records
            Text(
                text = localizedString("mobile.data_billing_title"),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = localizedString("mobile.data_billing_desc_full"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

            // Your rights
            Text(
                text = localizedString("mobile.data_your_rights"),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = localizedString("mobile.data_your_rights_desc_full"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

            // Contact & links
            Text(
                text = localizedString("mobile.data_contact"),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable {
                    uriHandler.openUri("mailto:privacy@ciris.ai")
                }
            )

            Text(
                text = localizedString("mobile.data_privacy_policy"),
                style = MaterialTheme.typography.bodySmall.copy(
                    textDecoration = TextDecoration.Underline
                ),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable {
                    uriHandler.openUri("https://ciris.ai/privacy")
                }
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, tag: String? = null) {
    Row(
        modifier = if (tag != null) Modifier.fillMaxWidth().testable(tag, value) else Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium
        )
    }
}
