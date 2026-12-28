package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.AgentRead
import ai.ciris.mobile.shared.models.ConfigFieldData
import ai.ciris.mobile.shared.models.ConfigSessionData
import ai.ciris.mobile.shared.models.ConfigStepData
import ai.ciris.mobile.shared.models.DiscoveredItemData
import ai.ciris.mobile.shared.models.LoadableAdapterData
import ai.ciris.mobile.shared.models.LoadableAdaptersData
import ai.ciris.mobile.shared.models.SelectOptionData
import ai.ciris.mobile.shared.models.asked
import ai.ciris.mobile.shared.models.collectedSummary
import ai.ciris.mobile.shared.models.formReady
import ai.ciris.mobile.shared.models.isSecret
import ai.ciris.mobile.shared.models.selectionOf
import ai.ciris.mobile.shared.models.shown
import ai.ciris.mobile.shared.models.takesOne
import ai.ciris.mobile.shared.platform.openUrlInBrowser
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.primitives.saysChosen
import ai.ciris.mobile.shared.ui.primitives.saysTicked
import ai.ciris.mobile.shared.ui.screens.NotDone
import ai.ciris.mobile.shared.ui.screens.NotDoneLine
import ai.ciris.mobile.shared.ui.screens.ReadFailureBlock
import ai.ciris.mobile.shared.ui.screens.stateWord
import ai.ciris.mobile.shared.ui.shell.GrowingTopBar
import ai.ciris.mobile.shared.viewmodels.AdaptersWizard
import ai.ciris.mobile.shared.viewmodels.SignInWait
import ai.ciris.mobile.shared.viewmodels.WizardAt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** What a person can press in the wizard, and the check that runs while they sign in somewhere else. */
class AdapterWizardActions(
    val onSelectType: (String) -> Unit = {},
    val onLoadDirectly: (String) -> Unit = {},
    val onSubmitFields: (Map<String, String>) -> Unit = {},
    val onSubmitSelection: (String) -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onApply: () -> Unit = {},
    val onSelectDiscoveredItem: (DiscoveredItemData) -> Unit = {},
    val onSubmitManualUrl: (String) -> Unit = {},
    val onRescan: () -> Unit = {},
    val onSignIn: () -> Unit = {},
    val onCheckSignIn: () -> kotlinx.coroutines.Job? = { null },
    val onBack: () -> Unit = {},
    val onDismiss: () -> Unit = {},
    /** Opens the provider's sign-in page. */
    val openPage: (String) -> Unit = { openUrlInBrowser(it) },
)

/**
 * Adapter configuration wizard dialog.
 *
 * Shows in two phases:
 * 1. Type selection - list of available adapter types. A row that opens the wizard on its own adapter skips it.
 * 2. Configuration steps - form fields for each step
 */
@Composable
fun AdapterWizardDialog(wizard: AdaptersWizard, actions: AdapterWizardActions) {
    Dialog(
        onDismissRequest = actions.onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        AdapterWizardCard(wizard, actions, Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.9f))
    }
}

/** The wizard without its window. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdapterWizardCard(wizard: AdaptersWizard, actions: AdapterWizardActions, modifier: Modifier = Modifier) {
    val session = wizard.session
    // What was typed and ticked belongs to the step: a step that is not taken keeps it, and the next one starts without it.
    val typed = remember(session?.sessionId, session?.currentStepIndex) { mutableStateMapOf<String, String>() }
    var address by remember(session?.sessionId, session?.currentStepIndex) { mutableStateOf("") }
    val ticked = remember(session?.sessionId, session?.currentStepIndex, wizard.options) {
        val on = wizard.options.filter { it.defaultEnabled }.map { it.id }
        (if (session?.currentStep?.takesOne == true) on.take(1) else on).toMutableStateList()
    }
    Surface(
        modifier = modifier.testable("card_adapters_wizard", wizard.stateWord),
        shape = MaterialTheme.shapes.large,
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // Top bar
            GrowingTopBar(
                title = {
                    val type = session?.adapterType ?: wizard.from
                    Text(
                        if (type != null) localizedString("mobile.adapter_configure", mapOf("type" to type))
                        else localizedString("mobile.adapter_add")
                    )
                },
                navigationIcon = {
                    // Without a session: X closes the wizard. In one: Back goes to what can be added. While a sign-in is
                    // out there is neither, only its Stop.
                    val inSession = session != null
                    if (wizard.signIn == null) IconButton(
                        onClick = if (inSession) actions.onBack else actions.onDismiss,
                        modifier = Modifier.testableClickable(
                            if (inSession) "btn_wizard_back" else "btn_wizard_close"
                        ) { if (inSession) actions.onBack() else actions.onDismiss() }
                    ) {
                        Icon(
                            imageVector = if (inSession) CIRISIcons.arrowBack else CIRISIcons.close,
                            contentDescription = localizedString(if (inSession) "mobile.common_back" else "mobile.common_close")
                        )
                    }
                },
                actions = {
                    if (session != null) {
                        IconButton(
                            onClick = actions.onDismiss,
                            // While a sign-in is out, this X is what stops it (CSD-020 `stop_sign_in`).
                            modifier = Modifier.testableClickable(
                                if (wizard.signIn != null) "btn_adapters_stop_sign_in" else "btn_wizard_dismiss"
                            ) { actions.onDismiss() }
                        ) {
                            Icon(CIRISIcons.close, contentDescription = localizedString("mobile.common_close"))
                        }
                    }
                }
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (wizard.at == WizardAt.CATALOG) Modifier.testable("state_adapters_types", typesState(wizard)) else Modifier)
                    .padding(16.dp)
            ) {
                when {
                    wizard.at == WizardAt.CATALOG -> TypesContent(wizard, actions)
                    wizard.busy -> WizardLoading()
                    // A row's wizard whose session did not start: that is said, and nothing else is offered here.
                    session == null -> wizard.note?.let { WizardNote(it) }
                    wizard.at == WizardAt.READY -> ReadyContent(wizard.note, onApply = actions.onApply)
                    else -> WizardStepContent(
                        wizard = wizard,
                        session = session,
                        typed = typed,
                        ticked = ticked,
                        address = address,
                        onAddressChange = { address = it },
                        actions = actions
                    )
                }
            }
        }
    }
}

@Composable
private fun WizardLoading(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CircularProgressIndicator()
            Text(localizedString("mobile.common_loading"))
        }
    }
}

/** What the last call came to when it was not done: a no with its reason, or that nobody knows. */
@Composable
private fun WizardNote(note: NotDone) = NotDoneLine(
    note,
    declined = localizedString("mobile.adapter_wizard_declined"),
    unknown = localizedString("mobile.data_act_no_answer"),
    declinedTag = "txt_adapters_wizard_declined",
    unknownTag = "txt_adapters_wizard_unknown",
)

/** Why the button under it is off: the whole sentence, on as many lines as it takes (CSD/5 L5). */
@Composable
private fun WhyOff(tag: String, why: String) = Text(
    text = why,
    modifier = Modifier.testable(tag, why),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant
)

/** The types that can be added now: one that lacks something on this device is not offered. */
private val LoadableAdaptersData.offered get() = adapters.filter { it.missingDependencies.isEmpty() }

/** What the catalog's own tag says: how the types stand, by CSD-020's names. */
private fun typesState(wizard: AdaptersWizard): String = when (val types = wizard.types) {
    null -> "loading"
    AgentRead.AdminOnly -> "refused"
    is AgentRead.Failed -> types.failure.stateWord()
    is AgentRead.Ok -> if (wizard.busy) "loading" else if (types.value.offered.isEmpty()) "empty" else "populated"
}

/** What can be added, or why that can't be said. */
@Composable
private fun TypesContent(wizard: AdaptersWizard, actions: AdapterWizardActions) {
    val types = wizard.types
    if (types == null || wizard.busy) return WizardLoading(Modifier.testable("state_adapters_types__loading"))
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        wizard.note?.let { WizardNote(it) }
        when (types) {
            AgentRead.AdminOnly ->
                StateBlock(ListState.Empty(localizedString(NotDone.ADMIN_ONLY), glyph = GlyphName.LOCK), tag = "state_adapters_types__refused")
            is AgentRead.Failed ->
                ReadFailureBlock(types.failure, tagPrefix = "state_adapters_types_", refusedTag = "state_adapters_types__refused")
            is AgentRead.Ok -> TypeSelectionContent(types.value.offered, actions)
        }
    }
}

@Composable
private fun ColumnScope.TypeSelectionContent(offered: List<LoadableAdapterData>, actions: AdapterWizardActions) {
    Text(
        text = localizedString("mobile.adapter_select_type"),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold
    )

    if (offered.isEmpty()) {
        val none = localizedString("mobile.adapter_no_loadable")
        Box(
            modifier = Modifier.fillMaxWidth().weight(1f).testable("state_adapters_types__empty", none),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = none,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().testable("state_adapters_types__populated"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(offered) { adapter ->
                AdapterTypeCard(
                    adapter = adapter,
                    onClick = {
                        if (adapter.requiresConfiguration) {
                            actions.onSelectType(adapter.adapterType)
                        } else {
                            actions.onLoadDirectly(adapter.adapterType)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun AdapterTypeCard(
    adapter: LoadableAdapterData,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)  // Minimum touch target height
            // Two presses: a type with a wizard starts a session, one without is loaded as it is.
            .testableClickable(
                if (adapter.requiresConfiguration) "item_adapter_type_${adapter.adapterType}" else "btn_adapters_pick_load.${adapter.adapterType}"
            ) { onClick() },
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),  // Larger padding for easier touch
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = adapter.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (adapter.requiresConfiguration) {
                    Text(
                        text = if (adapter.stepCount == 1) localizedString("mobile.adapter_steps_count_one")
                            else localizedString("mobile.adapter_steps_count", "count", adapter.stepCount.toString()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (!adapter.dependenciesAvailable) {
                    Text(
                        text = localizedString("mobile.adapter_missing_cli"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Text(
                        text = localizedString("mobile.adapter_ready"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Text(
                text = adapter.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Show workflow type / service types, OAuth requirement, and loaded instance count
            Row(
                modifier = Modifier.padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Show loaded instance count badge
                if (adapter.loadedInstances > 0) {
                    SuggestionChip(
                        onClick = {},
                        label = {
                            Text(
                                localizedString("mobile.adapter_loaded_count", "count", adapter.loadedInstances.toString()),
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        colors = SuggestionChipDefaults.suggestionChipColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            labelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
                if (adapter.requiresConfiguration && adapter.workflowType != null) {
                    SuggestionChip(
                        onClick = {},
                        label = { Text(adapter.workflowType, style = MaterialTheme.typography.labelSmall) }
                    )
                } else if (adapter.serviceTypes.isNotEmpty()) {
                    SuggestionChip(
                        onClick = {},
                        label = { Text(adapter.serviceTypes.first(), style = MaterialTheme.typography.labelSmall) }
                    )
                }
                if (adapter.requiresOauth) {
                    SuggestionChip(
                        onClick = {},
                        label = { Text(localizedString("mobile.adapter_oauth"), style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            // Show missing dependencies warning
            if (adapter.missingDependencies.isNotEmpty()) {
                Text(
                    text = localizedString("mobile.adapter_missing_deps", "deps", adapter.missingDependencies.joinToString(", ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun WizardStepContent(
    wizard: AdaptersWizard,
    session: ConfigSessionData,
    typed: MutableMap<String, String>,
    ticked: MutableList<String>,
    address: String,
    onAddressChange: (String) -> Unit,
    actions: AdapterWizardActions
) {
    val step = session.currentStep
    val isLastStep = session.currentStepIndex == session.totalSteps - 1

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Progress indicator
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = localizedString("mobile.adapter_step_count", mapOf("current" to (session.currentStepIndex + 1).toString(), "total" to session.totalSteps.toString())),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LinearProgressIndicator(
                progress = { (session.currentStepIndex + 1).toFloat() / session.totalSteps },
                modifier = Modifier.width(120.dp)
            )
        }

        if (step != null) {
            // Step title and description
            Text(
                text = step.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            step.description?.let { desc ->
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            wizard.note?.let { WizardNote(it) }

            // Log the step type being rendered
            LaunchedEffect(step.stepType, session.currentStepIndex) {
                ai.ciris.mobile.shared.platform.PlatformLogger.i(
                    "WizardStepContent",
                    "=== RENDERING STEP === type='${step.stepType}', index=${session.currentStepIndex}, " +
                    "fields=${step.fields.size}, required=${step.required}"
                )
            }

            // Handle different step types
            when (step.stepType) {
                "discovery" -> {
                    // Discovery step - show discovered items and manual entry
                    DiscoveryStepContent(
                        found = wizard.found,
                        address = address,
                        onAddressChange = onAddressChange,
                        actions = actions
                    )
                }
                "oauth", "device_auth" -> {
                    // A sign-in in the browser, or with a code that is typed at the provider
                    SignInStepContent(
                        wait = wizard.signIn,
                        onSignIn = actions.onSignIn,
                        onCheckSignIn = actions.onCheckSignIn,
                        openPage = actions.openPage
                    )
                }
                "select" -> {
                    // Select step - render options as checkboxes, or as radio buttons where one is meant
                    SelectStepContent(
                        step = step,
                        options = wizard.options,
                        ticked = ticked,
                        isLastStep = isLastStep,
                        onSubmit = actions.onSubmitSelection
                    )
                }
                "confirm" -> {
                    // Confirm step - show collected config summary
                    if (session.collectedConfig.isNotEmpty()) {
                        LazyColumn(
                            // No text on the tag: what was collected can hold a password or a token.
                            modifier = Modifier.weight(1f).testable("txt_adapters_collected"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(collectedSummary(session.collectedConfig, wizard.secretFields)) { (key, value) ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                ) {
                                    Text(
                                        text = key.replace("_", " ")
                                            .replaceFirstChar { it.uppercaseChar() },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = value,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    Button(
                        onClick = actions.onConfirm,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testableWithHandler("btn_wizard_confirm") { actions.onConfirm() }
                    ) {
                        Text(localizedString("mobile.adapter_confirm_apply"))
                    }
                }
                else -> {
                    // Standard input step - show fields
                    InputStepContent(
                        step = step,
                        typed = typed,
                        collected = session.collectedConfig,
                        isLastStep = isLastStep,
                        onSubmit = actions.onSubmitFields
                    )
                }
            }
        } else {
            // No current step (shouldn't happen normally)
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = localizedString("mobile.adapter_no_step_data"),
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

/**
 * Every step was taken and nothing is applied yet: the sign-in was the last one, and only the person's press applies it. Or
 * applying it was tried, and [note] says what that came to.
 */
@Composable
private fun ReadyContent(note: NotDone?, onApply: () -> Unit) {
    val apply = localizedString("mobile.adapter_confirm_apply")
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (note != null) {
            WizardNote(note)
        } else {
            val signedIn = localizedString("mobile.adapter_signed_in", mapOf("button" to apply))
            Text(
                text = signedIn,
                modifier = Modifier.testable("txt_adapters_signed_in", signedIn),
                style = MaterialTheme.typography.bodyLarge
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        Button(
            onClick = onApply,
            modifier = Modifier
                .fillMaxWidth()
                .testableWithHandler("btn_adapters_finish") { onApply() }
        ) {
            Text(apply)
        }
    }
}

/** What the scan found ([found] is null when it did not work), and the address the person can type in its place. */
@Composable
private fun DiscoveryStepContent(
    found: List<DiscoveredItemData>?,
    address: String,
    onAddressChange: (String) -> Unit,
    actions: AdapterWizardActions
) {
    // Single scrollable list: discovered items + manual URL entry
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Discovered items section
        if (!found.isNullOrEmpty()) {
            item {
                Text(
                    text = localizedString("mobile.adapter_found_network"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            items(found) { item ->
                DiscoveredItemCard(
                    item = item,
                    onClick = { actions.onSelectDiscoveredItem(item) }
                )
            }
        } else {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // A scan that did not work found no "nothing".
                        val (tag, line) =
                            if (found == null) "txt_adapters_scan_failed" to localizedString("mobile.adapter_scan_failed")
                            else "txt_adapters_nothing_found" to localizedString("mobile.adapter_no_devices")
                        Text(
                            text = line,
                            modifier = Modifier.testable(tag, line),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = actions.onRescan,
                            modifier = Modifier.testableWithHandler("btn_adapters_rescan") { actions.onRescan() }
                        ) {
                            Icon(
                                imageVector = CIRISIcons.refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(localizedString("mobile.adapter_retry_scan"))
                        }
                    }
                }
            }
        }

        // Manual URL entry section
        item {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = localizedString("mobile.adapter_enter_url"),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
        item {
            rememberTextInputDriver("input_manual_url", address, onValueChange = onAddressChange)
            OutlinedTextField(
                value = address,
                onValueChange = onAddressChange,
                label = { Text(localizedString("mobile.adapter_url_label")) },
                placeholder = { Text("http://homeassistant.local:8123") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testable("input_manual_url", address),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
            )
        }
        item {
            val typed = address.isNotBlank()
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!typed) WhyOff("btn_submit_manual_url__reason", localizedString("mobile.adapter_url_reason"))
                Button(
                    onClick = { actions.onSubmitManualUrl(address) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testableWithHandler("btn_submit_manual_url", enabled = typed) { actions.onSubmitManualUrl(address) },
                    enabled = typed
                ) {
                    Text(localizedString("mobile.adapter_connect"))
                }
            }
        }
    }
}

@Composable
private fun DiscoveredItemCard(
    item: DiscoveredItemData,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)  // Minimum touch target height
            .testableClickable("item_discovered_${item.id}") { onClick() },
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),  // Larger padding for easier touch
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = item.label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = item.value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            // Show metadata if available (e.g., IP address, version)
            item.metadata.entries.take(2).forEach { (key, value) ->
                Text(
                    text = "$key: $value",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Renders a configuration field based on its type.
 *
 * Supports:
 * - boolean: Switch component
 * - select: Radio buttons for options
 * - string, integer, password, etc: Text field
 */
@Composable
private fun ConfigField(
    field: ConfigFieldData,
    value: String,
    onValueChange: (String) -> Unit
) {
    // One that is not the person's to change is off for a finger, the keyboard and a test alike.
    val editable = !field.readOnly
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Label with required indicator
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = field.label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            if (field.required) {
                Text(" *", color = MaterialTheme.colorScheme.error)
            }
        }

        when (field.fieldType) {
            "boolean" -> {
                // Boolean field: Switch. A flow presses it, or writes one of the two values it has.
                rememberTextInputDriver("input_config_${field.name}", value, enabled = editable) { if (it == "true" || it == "false") onValueChange(it) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .saysTicked(value == "true", Role.Switch)
                        .clickable(enabled = editable) { onValueChange(if (value == "true") "false" else "true") }
                        .padding(vertical = 8.dp)
                        .testableWithHandler("input_config_${field.name}", enabled = editable) { onValueChange(if (value == "true") "false" else "true") },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    field.helpText?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Switch(
                        checked = value == "true",
                        onCheckedChange = null, // The row is the button.
                        enabled = editable,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }
            "select" -> {
                // Select field: Radio buttons for each option
                if (field.options.isNotEmpty()) {
                    // A flow writes the value of one of the options; no other text is taken.
                    rememberTextInputDriver("input_config_${field.name}", value, enabled = editable) { typed ->
                        if (field.options.any { it.value == typed }) onValueChange(typed)
                    }
                    Column(
                        modifier = Modifier.testable("input_config_${field.name}"),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        field.helpText?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        field.options.forEach { option ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .saysChosen(value == option.value)
                                    .clickable(enabled = editable) { onValueChange(option.value) }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                RadioButton(
                                    selected = value == option.value,
                                    onClick = null, // The row is the button.
                                    enabled = editable,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = option.label,
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    option.description?.let { desc ->
                                        Text(
                                            text = desc,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Fallback to text field if no options provided
                    rememberTextInputDriver("input_config_${field.name}", value, enabled = editable, onValueChange = onValueChange)
                    OutlinedTextField(
                        value = value,
                        onValueChange = onValueChange,
                        enabled = editable,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testable("input_config_${field.name}", value),
                        singleLine = true,
                        supportingText = field.helpText?.let { { Text(it) } }
                    )
                }
            }
            else -> {
                // Default: Text field for string, integer, password, etc.
                val isPassword = field.isSecret
                // A secret: typed into, never read back, so no text on the tag either.
                rememberTextInputDriver("input_config_${field.name}", value, enabled = editable, sensitive = isPassword, onValueChange = onValueChange)
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = editable,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testable("input_config_${field.name}", if (isPassword) null else value),
                    singleLine = field.fieldType != "textarea",
                    visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = when (field.fieldType) {
                        "number", "integer" -> KeyboardOptions(keyboardType = KeyboardType.Number)
                        "email" -> KeyboardOptions(keyboardType = KeyboardType.Email)
                        "url" -> KeyboardOptions(keyboardType = KeyboardType.Uri)
                        else -> KeyboardOptions.Default
                    },
                    supportingText = field.helpText?.let { { Text(it) } }
                )
            }
        }
    }
}

/**
 * Sign-in step content — shows "Sign In" button, then "Waiting for authentication..." with what the person does meanwhile:
 * the browser with the provider's page, or an address and the code to type there.
 */
@Composable
private fun SignInStepContent(
    wait: SignInWait?,
    onSignIn: () -> Unit,
    onCheckSignIn: () -> kotlinx.coroutines.Job?,
    openPage: (String) -> Unit
) {
    val page = (wait as? SignInWait.Browser)?.address
    // While the person signs in elsewhere, periodically re-check status.
    // This handles iOS app suspension (no debugger = coroutines frozen in background).
    if (wait != null) {
        LaunchedEffect(Unit) {
            val pace = ai.ciris.mobile.shared.platform.PollPace()
            while (true) {
                pace.pause(2000)
                onCheckSignIn()?.join()
            }
        }
    }

    // Open the provider's page automatically. Its address carries the sign-in's state: it is not logged.
    if (page != null) {
        LaunchedEffect(page) {
            ai.ciris.mobile.shared.platform.PlatformLogger.i("SignInStepContent", "=== OPENING BROWSER ===")
            openPage(page)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (wait != null) {
            CircularProgressIndicator()
            Spacer(modifier = Modifier.height(16.dp))
            val waiting = localizedString("mobile.adapter_waiting_auth")
            Text(
                text = waiting,
                modifier = Modifier.testable("txt_adapters_waiting", waiting),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (wait is SignInWait.Code) {
                val where = wait.code?.let { localizedString("mobile.adapter_device_code", mapOf("address" to wait.address, "code" to it)) } ?: wait.address
                // Both are typed or pasted on the page of the provider, which can be open on another device.
                SelectionContainer {
                    Text(
                        text = where,
                        modifier = Modifier.testable("txt_adapters_user_code", where),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
            if (page != null || (wait as? SignInWait.Code)?.code == null && wait != SignInWait.Asking) {
                Text(
                    text = localizedString("mobile.adapter_complete_signin"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (page != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = localizedString("mobile.adapter_browser_hint"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val openBrowser: () -> Unit = {
                    ai.ciris.mobile.shared.platform.PlatformLogger.i("SignInStepContent", "Manual browser open tapped")
                    openPage(page)
                }
                TextButton(
                    onClick = openBrowser,
                    modifier = Modifier.testableWithHandler("btn_adapters_open_browser") { openBrowser() },
                ) {
                    Text(localizedString("mobile.adapter_open_browser"), style = MaterialTheme.typography.labelSmall)
                }
            }
        } else {
            Text(
                text = localizedString("mobile.adapter_tap_signin"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onSignIn,
                modifier = Modifier
                    .fillMaxWidth()
                    .testableWithHandler("btn_oauth_sign_in") { onSignIn() }
            ) {
                Text(localizedString("mobile.adapter_sign_in"))
            }
        }
    }
}

/**
 * Select step content — the options the AI assistant offers, each with a checkbox, or with a radio button where the step
 * takes one ([takesOne]), and a Next button.
 */
@Composable
private fun SelectStepContent(
    step: ConfigStepData,
    options: List<SelectOptionData>,
    ticked: MutableList<String>,
    isLastStep: Boolean,
    onSubmit: (String) -> Unit
) {
    // Where one is meant, a press takes the place of the last; it is taken back only where the step can go without a choice.
    val one = step.takesOne
    fun toggle(id: String) {
        if (id !in ticked) {
            if (one) ticked.clear()
            ticked.add(id)
        } else if (!one || !step.required) {
            ticked.remove(id)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (options.isEmpty()) {
            val none = localizedString("mobile.adapter_no_options")
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = none,
                    modifier = Modifier.testable("txt_adapters_options", none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).testable("txt_adapters_options", options.joinToString(",") { it.label }),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(options) { option ->
                    val checked = option.id in ticked
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)  // Minimum touch target height
                            .let { if (one) it.saysChosen(checked) else it.saysTicked(checked) }
                            .testableClickable("opt_adapters_option.${option.id}", checked.toString()) { toggle(option.id) }
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (one) RadioButton(selected = checked, onClick = null, modifier = Modifier.minimumInteractiveComponentSize())
                        else Checkbox(
                            checked = checked,
                            onCheckedChange = null, // The row is the button.
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.bodyLarge
                            )
                            option.description?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // An optional step goes on without a choice; with nothing to choose, it is the only way on.
        val chosen = ticked.isNotEmpty() || !step.required
        val choose = { onSubmit(selectionOf(options, ticked.toSet(), step.required)) }
        if (!chosen) WhyOff("btn_adapters_choose_next__reason", localizedString("mobile.setup_missing_choose"))
        Button(
            onClick = choose,
            modifier = Modifier
                .fillMaxWidth()
                .testableWithHandler("btn_adapters_choose_next", enabled = chosen) { choose() },
            enabled = chosen
        ) {
            Text(if (isLastStep) localizedString("mobile.adapter_complete") else localizedString("mobile.common_next"))
        }
    }
}

/**
 * Input step content — standard text fields with a submit button.
 */
@Composable
private fun InputStepContent(
    step: ConfigStepData,
    typed: MutableMap<String, String>,
    collected: Map<String, String>,
    isLastStep: Boolean,
    onSubmit: (Map<String, String>) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(step.asked(typed, collected)) { field ->
                ConfigField(
                    field = field,
                    value = field.shown(typed),
                    onValueChange = { typed[field.name] = it }
                )
            }
        }

        val filled = formReady(step, typed, collected)
        if (!filled) WhyOff("btn_adapters_submit_form__reason", localizedString("mobile.adapter_step_required_reason"))
        Button(
            onClick = { onSubmit(typed.toMap()) },
            modifier = Modifier
                .fillMaxWidth()
                .testableWithHandler("btn_adapters_submit_form", enabled = filled) { onSubmit(typed.toMap()) },
            enabled = filled
        ) {
            Text(if (isLastStep) localizedString("mobile.adapter_complete") else localizedString("mobile.common_next"))
        }
    }
}
